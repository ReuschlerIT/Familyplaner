package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Abläufe der Version 0.10.0:
 *  - Smart-Home: eigene Szenen starten, Automatik beim Kommen und Gehen
 *  - Einkauf: Erinnerung beim Vorbeikommen an einem Laden
 *  - Vorrat: leer → Einkaufsliste, gekauft → Vorrat, Haltbarkeits-Erinnerung, Barcode-Suche
 *  - Infoscreen: Bewegungsmelder
 *  - Server-Zustand für Eltern
 */
class LivingService(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val extras: ExtrasService,
    private val updates: UpdateService,
    private val config: ServerConfig,
    private val clock: AppClock,
    /** Für Tests austauschbar: Produktsuche per Barcode. */
    var productLookup: (suspend (String) -> ProductInfo?)? = null,
    /** Aktuelle Versionsangabe aus dem Repository (info.json), für Tests austauschbar; null = Prüfung abgeschaltet oder kein Repository bekannt. */
    var latestInfo: (suspend () -> AppUpdateInfo?)? = null,
    /** 0.19.0: Auslastung und Update aus der App (für Tests austauschbar). */
    var monitor: SystemMonitor = SystemMonitor(),
    var updater: ServerUpdater = ServerUpdater(
        File(config.dataDir, "update-request"),
        File(System.getenv("FP_UPDATE_DIR") ?: "/var/lib/familyplaner-update"),
    ),
) {
    private val log = org.slf4j.LoggerFactory.getLogger("Living")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startedAt = clock.now()

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    private fun setFlag(key: String): Boolean = db.tx {
        if (MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0) false
        else { MonitorFlags.insert { it[MonitorFlags.key] = key; it[createdAt] = clock.now() }; true }
    }

    // ====================== Szenen ======================

    suspend fun runScene(caller: Caller, id: String): Int {
        val sc = sync.record(caller.familyId, id, SmartSceneData.serializer()) ?: throw notFound("Szene nicht gefunden.")
        val level = family.permissionsOf(caller.memberId, caller.role)[Module.SMART_HOME] ?: PermissionLevel.NONE
        if (!caller.isParent && !(sc.kidsMayRun && level == PermissionLevel.WRITE)) throw forbidden("Du darfst diese Szene nicht starten.")
        val failed = extras.runActions(sc.actions)
        if (failed == sc.actions.size) throw ApiException(io.ktor.http.HttpStatusCode.BadGateway, "ha_error", "Home Assistant hat nichts geschaltet.")
        return failed
    }

    // ====================== Kommen und Gehen ======================

    /** Wird von [LocationService] bei jedem Zonenwechsel aufgerufen. */
    fun onZoneChange(familyId: String, memberId: String, role: Role, zoneId: String, z: ZoneData, inside: Boolean, at: Long, othersInside: Int) {
        if (inside && z.store) runCatching { shopNearby(familyId, memberId, role, zoneId, z, at) }.onFailure { log.warn("Laden-Erinnerung", it) }
        runCatching { automations(familyId, memberId, zoneId, inside, at, othersInside) }.onFailure { log.warn("Automatik", it) }
    }

    private fun automations(familyId: String, memberId: String, zoneId: String, inside: Boolean, at: Long, othersInside: Int) {
        if (!extras.smartHomeConfigured) return
        val local = Instant.ofEpochMilli(at).atZone(zone(familyId)).toLocalDateTime()
        sync.recordsOfType(familyId, RecordTypes.SMART_AUTOMATION, SmartAutomationData.serializer())
            .filter { (_, a) -> a.zoneId == zoneId && SmartScenes.fires(a, memberId, inside, othersInside, local) }
            .forEach { (id, a) ->
                // nicht doppelt innerhalb von 5 Minuten (Springen am Zonenrand)
                if (a.lastRunAt != null && at - a.lastRunAt!! < 5 * 60_000) return@forEach
                sync.systemUpsert(familyId, RecordTypes.SMART_AUTOMATION, id, "", FamilyJson.encodeToString(SmartAutomationData.serializer(), a.copy(lastRunAt = at)), notify = false)
                scope.launch {
                    val actions = a.actions + (a.sceneId?.let { sync.record(familyId, it, SmartSceneData.serializer())?.actions }.orEmpty())
                    val failed = runCatching { extras.runActions(actions) }.getOrElse { actions.size }
                    if (a.notify) {
                        val who = family.memberNames(familyId)[memberId] ?: "Jemand"
                        val why = when (a.trigger) {
                            SmartTrigger.FIRST_ARRIVES, SmartTrigger.MEMBER_ARRIVES -> "$who ist angekommen"
                            SmartTrigger.LAST_LEAVES, SmartTrigger.MEMBER_LEAVES -> "$who ist gegangen"
                        }
                        notifications.emit(familyId, notifications.parentsOf(familyId), NotificationKind.SMART_AUTOMATION,
                            (if (failed == 0) "✨ " else "⚠ ") + a.name,
                            "$why – " + (if (failed == 0) "geschaltet." else "$failed von ${actions.size} Geräten nicht geschaltet."),
                            "familyplaner://open/smarthome")
                    }
                }
            }
    }

    private fun shopNearby(familyId: String, memberId: String, role: Role, zoneId: String, z: ZoneData, at: Long) {
        if (role == Role.DEVICE) return
        if ((family.permissionsOf(memberId, role)[Module.SHOPPING] ?: PermissionLevel.NONE) == PermissionLevel.NONE) return
        val items = sync.recordsOfType(familyId, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).map { it.second }
        val open = Shops.openFor(items, z.name.trim())
        if (open.isEmpty()) return
        val local = Instant.ofEpochMilli(at).atZone(zone(familyId))
        // höchstens einmal je Besuch (Zeitfenster 3 Stunden)
        if (!setFlag("shop:$memberId:$zoneId:${local.toLocalDate()}:${local.hour / 3}")) return
        val all = items.count { !it.checked }
        notifications.emit(familyId, listOf(NotificationService.Recipient(memberId, role)), NotificationKind.SHOP_NEARBY,
            "🛒 Du bist bei ${z.name}: ${open.size} ${if (open.size == 1) "Sache" else "Sachen"} auf der Liste",
            open.take(6).joinToString(", ") { it.name } + (if (open.size > 6) " …" else "") + if (all > open.size) " (insgesamt $all offen)" else "",
            "familyplaner://open/shopping")
    }

    // ====================== Vorrat ↔ Einkaufsliste ======================

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        runCatching {
            when (type) {
                RecordTypes.PANTRY_ITEM -> if (!deleted && new != null) pantryChanged(caller.familyId, id, FamilyJson.decodeFromString(PantryItemData.serializer(), new))
                RecordTypes.SHOPPING_LIST -> if (deleted) dropTerms(caller.familyId, id)
                RecordTypes.SHOPPING_ITEM -> {
                    if (!deleted && old == null && new != null) countTerm(caller.familyId, FamilyJson.decodeFromString(ShoppingItemData.serializer(), new))
                    shoppingChanged(caller.familyId, old, new, deleted)
                }
            }
        }.onFailure { log.warn("Vorrat", it) }
    }

    // ---------- Vorschläge je Einkaufsliste (0.28.1) ----------

    /** Ein Artikel wurde eingegeben: für seine Liste mitzählen. Der Zähler bleibt, auch wenn der Eintrag gelöscht wird. */
    private fun countTerm(familyId: String, item: ShoppingItemData) {
        // Beim ersten Mal werden alle bisherigen Einträge gezählt, dieser ist dann schon dabei
        if (seedTerms(familyId)) return
        changeTerm(familyId, item.listId ?: ShoppingListData.defaultId(familyId), item.name) { it.copy(count = it.count + 1) }
    }

    private fun changeTerm(familyId: String, listId: String, name: String, change: (ShoppingTermData) -> ShoppingTermData) {
        val clean = ShoppingTerms.clean(name)
        if (clean.isEmpty()) return
        val id = ShoppingTermData.idFor(familyId, listId, clean)
        val term = change(sync.record(familyId, id, ShoppingTermData.serializer()) ?: ShoppingTermData(clean, listId = listId))
        sync.systemUpsert(familyId, RecordTypes.SHOPPING_SUGGESTION, id, "", FamilyJson.encodeToString(ShoppingTermData.serializer(), term), notify = false)
    }

    /**
     * Einmal je Familie: aus allen bisherigen Einträgen zählen, auch aus schon gelöschten, jeweils für ihre Liste.
     * Gemeinsame Vorschläge aus 0.28.0 werden übernommen: eigene für die Hauptliste, entfernte für alle Listen.
     */
    private fun seedTerms(familyId: String): Boolean {
        if (!setFlag("shopsuggest:$familyId")) return false
        val main = ShoppingListData.defaultId(familyId)
        val lists = sync.recordsOfType(familyId, RecordTypes.SHOPPING_LIST, ShoppingListData.serializer()).mapTo(HashSet()) { it.first } + main
        val shared = sync.recordsOfType(familyId, RecordTypes.SHOPPING_TERM, ShoppingTermData.serializer())
        val hidden = shared.filter { it.second.hidden }.mapTo(HashSet()) { ShoppingTerms.key(it.second.name) }
        val items = db.tx {
            Records.selectAll().where { (Records.familyId eq familyId) and (Records.type eq RecordTypes.SHOPPING_ITEM) }
                .mapNotNull { row -> row.recordData()?.let { d -> runCatching { FamilyJson.decodeFromString(ShoppingItemData.serializer(), d) }.getOrNull() } }
        }.filter { it.pantryId == null && ShoppingTerms.clean(it.name).isNotEmpty() }
        items.groupBy { it.listId ?: main }.filterKeys { it in lists }.forEach { (listId, onList) ->
            onList.groupBy { ShoppingTerms.key(it.name) }.forEach { (key, same) ->
                val name = same.groupingBy { ShoppingTerms.clean(it.name) }.eachCount().maxBy { it.value }.key
                changeTerm(familyId, listId, name) { it.copy(count = it.count + same.size, hidden = it.hidden || key in hidden) }
            }
        }
        shared.filter { it.second.own && !it.second.hidden }.forEach { (_, t) -> changeTerm(familyId, main, t.name) { it.copy(own = true) } }
        shared.forEach { (id, _) -> sync.systemUpsert(familyId, RecordTypes.SHOPPING_TERM, id, "", null, deleted = true, notify = false) }
        if (items.isNotEmpty() || shared.isNotEmpty()) sync.onChanged(familyId, sync.latestSeq(), "")
        return true
    }

    /** Liste gelöscht: ihre Vorschläge braucht niemand mehr. */
    private fun dropTerms(familyId: String, listId: String) {
        if (listId == ShoppingListData.defaultId(familyId)) return
        sync.recordsOfType(familyId, RecordTypes.SHOPPING_SUGGESTION, ShoppingTermData.serializer()).filter { it.second.listId == listId }
            .forEach { (id, _) -> sync.systemUpsert(familyId, RecordTypes.SHOPPING_SUGGESTION, id, "", null, deleted = true, notify = false) }
    }

    private fun pantryChanged(familyId: String, id: String, p: PantryItemData) {
        if (!p.autoShopping || !Pantry.isLow(p)) return
        val shopping = sync.recordsOfType(familyId, RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer())
        if (shopping.none { (_, s) -> (s.pantryId == id && !s.checked) || Pantry.matches(s, p) }) {
            val item = ShoppingItemData(p.name, category = p.category, store = p.store, pantryId = id)
            sync.systemUpsert(familyId, RecordTypes.SHOPPING_ITEM, UUID.randomUUID().toString(), "", FamilyJson.encodeToString(ShoppingItemData.serializer(), item))
        }
        if (!p.onShoppingList) sync.systemUpsert(familyId, RecordTypes.PANTRY_ITEM, id, "", FamilyJson.encodeToString(PantryItemData.serializer(), p.copy(onShoppingList = true)))
    }

    private fun shoppingChanged(familyId: String, old: String?, new: String?, deleted: Boolean) {
        val before = old?.let { runCatching { FamilyJson.decodeFromString(ShoppingItemData.serializer(), it) }.getOrNull() }
        val after = new?.let { runCatching { FamilyJson.decodeFromString(ShoppingItemData.serializer(), it) }.getOrNull() }
        val pantryId = (after ?: before)?.pantryId ?: return
        val p = sync.record(familyId, pantryId, PantryItemData.serializer()) ?: return
        val bought = after != null && after.checked && before?.checked != true
        val removed = deleted || after == null
        when {
            // Gekauft: Vorrat auffüllen (mindestens über den Mindestbestand)
            bought -> sync.systemUpsert(familyId, RecordTypes.PANTRY_ITEM, pantryId, "", FamilyJson.encodeToString(PantryItemData.serializer(),
                p.copy(quantity = maxOf(p.quantity + 1, p.minQuantity + 1), onShoppingList = false)))
            removed && p.onShoppingList -> sync.systemUpsert(familyId, RecordTypes.PANTRY_ITEM, pantryId, "", FamilyJson.encodeToString(PantryItemData.serializer(),
                p.copy(onShoppingList = false)))
        }
    }

    // ====================== Hintergrund (jede Minute) ======================

    fun monitor() {
        val now = clock.now()
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            runCatching { seedTerms(familyId) }.onFailure { log.warn("Einkaufs-Vorschläge", it) }
            runCatching { pantryExpiry(familyId, Instant.ofEpochMilli(now).atZone(zone(familyId))) }.onFailure { log.warn("Haltbarkeit", it) }
            runCatching { ticketExpiry(familyId, Instant.ofEpochMilli(now).atZone(zone(familyId))) }.onFailure { log.warn("Tickets", it) }
        }
    }

    private fun pantryExpiry(familyId: String, local: java.time.ZonedDateTime) {
        if (local.hour < 9) return
        val today = local.toLocalDate()
        val soon = Pantry.expiring(sync.recordsOfType(familyId, RecordTypes.PANTRY_ITEM, PantryItemData.serializer()).map { it.second }, today, 2)
        if (soon.isEmpty() || !setFlag("pantry:$familyId:$today")) return
        val readers = notifications.readersOf(familyId, Module.PANTRY)
        notifications.emit(familyId, readers, NotificationKind.PANTRY, "🥫 Bald aufbrauchen: ${soon.size} ${if (soon.size == 1) "Sache" else "Sachen"}",
            soon.take(6).joinToString(", ") { p ->
                val d = Pantry.daysLeft(p, today) ?: 0
                p.name + " (" + when { d < 0 -> "abgelaufen"; d == 0L -> "heute"; d == 1L -> "morgen"; else -> "in $d Tagen" } + ")"
            }, "familyplaner://open/pantry")
    }

    /**
     * Tickets: 2 Tage vor Ablauf um 18 Uhr eine Erinnerung an alle, die das Ticket sehen dürfen
     * (wer es angelegt hat, Inhaber, Freigegebene) – je Ticket und Ablaufdatum nur einmal.
     */
    private fun ticketExpiry(familyId: String, local: java.time.ZonedDateTime) {
        if (local.hour < 18) return
        val today = local.toLocalDate()
        sync.recordsWithOwner(familyId, RecordTypes.CODE, CodeData.serializer()).forEach { (id, owner, c) ->
            if (c.kind != CodeKind.TICKET || !c.remind) return@forEach
            val to = c.validTo?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@forEach
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, to)
            if (days !in 0..2 || !setFlag("ticket:$id:${c.validTo}")) return@forEach
            val viewers = Tickets.viewers(c, owner)
            val to2 = notifications.readersOf(familyId, Module.CARDS).filter { it.memberId in viewers }
            if (to2.isEmpty()) return@forEach
            val holder = c.holderId?.let { family.memberNames(familyId)[it] }
            notifications.emit(familyId, to2, NotificationKind.TICKET,
                "🎫 ${c.title} läuft ${when (days) { 0L -> "heute"; 1L -> "morgen"; else -> "übermorgen" }} ab",
                listOfNotNull(holder?.let { "Ticket von $it" }, "Neues Ticket in der App hinterlegen oder den Zeitraum verlängern.").joinToString(". "),
                "familyplaner://open/tickets")
        }
    }

    // ====================== Barcode ======================

    private val productCache = ConcurrentHashMap<String, ProductInfo>()

    suspend fun lookup(caller: Caller, barcode: String): ProductInfo {
        if ((family.permissionsOf(caller.memberId, caller.role)[Module.PANTRY] ?: PermissionLevel.NONE) == PermissionLevel.NONE) throw forbidden()
        if (!Pantry.validBarcode(barcode)) throw badRequest("bad_barcode", "Ungültiger Barcode.")
        // Zuerst im eigenen Vorrat nachsehen (schon einmal erfasst)
        sync.recordsOfType(caller.familyId, RecordTypes.PANTRY_ITEM, PantryItemData.serializer()).map { it.second }.firstOrNull { it.barcode == barcode }?.let {
            return ProductInfo(barcode, it.name, it.brand, it.unit, it.category, true)
        }
        productCache[barcode]?.let { return it }
        if (config.productLookupUrl == null) return ProductInfo(barcode)
        val custom = productLookup
        val info = runCatching { if (custom != null) custom(barcode) else openFoodFacts(barcode) }.getOrNull() ?: ProductInfo(barcode)
        productCache[barcode] = info
        return info
    }

    private suspend fun openFoodFacts(code: String): ProductInfo? {
        val base = config.productLookupUrl ?: return null
        val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 8_000 } }
        return client.use { c ->
            val r = c.get("$base/api/v2/product/$code.json?fields=product_name,product_name_de,brands,quantity,categories") {
                header("User-Agent", "Familyplaner/${ApiInfo.VERSION_NAME} (selbst gehostet)")
            }
            if (!r.status.isSuccess()) return@use ProductInfo(code)
            val o = FamilyJson.parseToJsonElement(r.bodyAsText()) as? JsonObject ?: return@use ProductInfo(code)
            if (o["status"]?.jsonPrimitive?.intOrNull != 1) return@use ProductInfo(code)
            val p = o["product"] as? JsonObject ?: return@use ProductInfo(code)
            fun f(k: String) = p[k]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ProductInfo(code, (f("product_name_de") ?: f("product_name"))?.take(80), f("brands")?.substringBefore(',')?.take(60), f("quantity")?.take(20),
                f("categories")?.split(',')?.lastOrNull()?.trim()?.take(40), true)
        }
    }

    // ====================== Bewegungsmelder (Infoscreen) ======================

    suspend fun motion(caller: Caller): MotionState {
        if (caller.role != Role.DEVICE && !caller.isParent) throw forbidden()
        val layout = sync.recordsOfType(caller.familyId, RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer()).map { it.second }
            .firstOrNull { it.memberId == caller.memberId }
        val entity = layout?.info?.motionEntity ?: return MotionState(false, false)
        return extras.motion(entity)
    }

    // ====================== Server-Zustand ======================

    /** [info] stammt von der letzten gelungenen Suche ([okAt]) und bleibt bei einem Fehlschlag erhalten. */
    private data class LatestCheck(val triedAt: Long, val okAt: Long?, val info: AppUpdateInfo?) { val ok get() = okAt == triedAt }

    @Volatile private var latestCache: LatestCheck? = null

    /** Von selbst höchstens stündlich, nach einem Fehlschlag nach 5 Minuten; mit [force] sofort. null = Prüfung abgeschaltet. */
    private suspend fun latest(force: Boolean, now: Long): LatestCheck? {
        val fetch = latestInfo ?: return null
        val cached = latestCache
        if (!force && cached != null && now - cached.triedAt < (if (cached.ok) 3_600_000 else 300_000)) return cached
        val info = runCatching { fetch() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
        return (if (info != null) LatestCheck(now, now, info) else LatestCheck(now, cached?.okAt, cached?.info)).also { latestCache = it }
    }

    /** [check]: jetzt nach einer neuen Version suchen statt den gemerkten Stand zu nehmen (0.30.2). */
    suspend fun health(caller: Caller, check: Boolean = false): ServerHealth {
        if (!caller.isParent) throw forbidden("Nur Eltern.")
        val now = clock.now()
        val dir = config.dataDir
        val free = runCatching { dir.usableSpace }.getOrNull()?.takeIf { it > 0 }
        val total = runCatching { dir.totalSpace }.getOrNull()?.takeIf { it > 0 }
        val backupFile = File(dir, "last-backup.txt")
        val backup = runCatching { backupFile.readLines() }.getOrNull()
        val backupAt = backup?.firstOrNull()?.trim()?.toLongOrNull()?.let { it * 1000 }
        val ha = extras.haHealth()
        val checked = latest(check, now)
        val latest = checked?.info
        val app = updates.info()
        val newer = latest != null && Versions.compare(latest.versionName, ApiInfo.VERSION_NAME) > 0
        val warnings = buildList {
            if (backupAt == null) add("Keine Sicherung gefunden. Sicherung per Cron einrichten (siehe Serverbefehle.md).")
            else if (now - backupAt > 2 * 86_400_000L) add("Letzte Sicherung ist älter als 2 Tage.")
            if (free != null && total != null && free < total / 10) add("Weniger als 10 % Speicher frei.")
            if (ha != "ok" && ha != "nicht eingerichtet") add("Home Assistant: $ha")
            if (newer) add("Neue Version ${latest!!.versionName} verfügbar." + if (updater.available) " Unten „Server aktualisieren“ antippen." else " Am Server: sudo familyplaner-update")
        }
        val sys = runCatching { monitor.snapshot(now) }.getOrNull()
        return ServerHealth(
            version = ApiInfo.VERSION_NAME, startedAt = startedAt,
            database = if (config.dbUrl.startsWith("jdbc:postgresql")) "PostgreSQL" else "H2 (Test/Einzelplatz)",
            diskFreeBytes = free, diskTotalBytes = total, lastBackupAt = backupAt, backupDir = backup?.getOrNull(1)?.take(200),
            homeAssistant = ha, latestVersion = latest?.versionName, latestVersionCode = latest?.versionCode, updateAvailable = newer,
            appVersionOnServer = app?.versionName, warnings = warnings,
            cpuPercent = sys?.cpuPercent, cpuCores = sys?.cores, load1 = sys?.load1,
            memUsedBytes = sys?.memUsed, memTotalBytes = sys?.memTotal, processMemBytes = sys?.processMem,
            update = updater.state(), latestCheckedAt = checked?.okAt,
            versionCheck = when { checked == null -> VersionCheck.OFF; checked.ok -> VersionCheck.OK; else -> VersionCheck.FAILED },
        )
    }

    fun updateState(caller: Caller): ServerUpdateState? {
        if (!caller.isParent) throw forbidden("Nur Eltern.")
        return updater.state()
    }

    /** 0.19.0: Server-Update aus der App anstoßen (läuft als root über systemd, siehe ServerAdmin.kt). */
    fun requestUpdate(caller: Caller, req: ServerUpdateRequest): ServerUpdateState? {
        if (!caller.isParent) throw forbidden("Nur Eltern.")
        updater.request(req.media)?.let { throw ApiException(io.ktor.http.HttpStatusCode.Conflict, "update_busy", it) }
        return updater.state()
    }

    companion object {
        /** info.json aus dem Repository, aus dem der Server aktualisiert wird (GitHub). */
        fun repoInfoUrl(override: String?, gitConf: File = File("/etc/familyplaner/git")): String? {
            if (override != null) return override.takeIf { it.isNotBlank() && it != "aus" }
            val repo = runCatching { gitConf.readLines() }.getOrNull()?.firstOrNull { it.startsWith("REPO=") }?.removePrefix("REPO=")?.trim('\'', '"', ' ') ?: return null
            val branch = runCatching { gitConf.readLines() }.getOrNull()?.firstOrNull { it.startsWith("BRANCH=") }?.removePrefix("BRANCH=")?.trim('\'', '"', ' ')?.ifEmpty { null } ?: "main"
            val m = Regex("""github\.com[/:]([^/]+)/([^/.]+?)(\.git)?/?$""").find(repo) ?: return null
            return "https://raw.githubusercontent.com/${m.groupValues[1]}/${m.groupValues[2]}/$branch/deploy/apk/info.json"
        }

        suspend fun fetchInfo(url: String): AppUpdateInfo? {
            val client = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 8_000 } }
            return client.use { c ->
                val r = c.get(url) { header("User-Agent", "Familyplaner/${ApiInfo.VERSION_NAME}") }
                if (!r.status.isSuccess()) null else FamilyJson.decodeFromString(AppUpdateInfo.serializer(), r.bodyAsText())
            }
        }
    }
}

object Versions {
    /** „0.10.0“ > „0.9.5“. */
    fun compare(a: String, b: String): Int {
        val x = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}
