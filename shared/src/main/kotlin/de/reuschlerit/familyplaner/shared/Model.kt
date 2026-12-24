package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

/** Version der Schnittstelle. App und Server müssen dieselbe Hauptversion sprechen. */
object ApiInfo {
    const val API_VERSION = 1
    const val VERSION_NAME = "0.19.10"
    const val BASE_PATH = "/api/v1"
}

@Serializable
/** [DEVICE] = eigenständiges Gerät (Infoscreen an der Wand), kein Familienmitglied: nur lesen, taucht in Listen nicht auf. */
enum class Role { PARENT, CHILD, GUEST, DEVICE }

@Serializable
enum class MemberStatus { ACTIVE, PENDING, REMOVED }

@Serializable
enum class PermissionLevel { NONE, READ, WRITE }

@Serializable
enum class ChildVisibility { FULL, BUSY_ONLY, HIDDEN }

/** Alle Module der App (Abschnitt 3.1 der Worklist). Kinder sehen nur freigegebene Module. */
@Serializable
enum class Module {
    HOME, CALENDAR, TASKS, MAP, CHAT, PINBOARD, SHOPPING, MEALS, TIMETABLE, ALLOWANCE,
    WISHLIST, WEATHER, HOUSEHOLD_BOOK, CARDS, HOLIDAYS, TRIPS, EMERGENCY, RIDES,
    BIRTHDAYS, GALLERY, MEDICATION, COUNTDOWNS,
    /** Periodenkalender – jede sieht nur ihre eigenen Daten (außer bei Freigabe). */
    CYCLE,
    /** Familienspiele (Quiz, Strichmännchen, Familieninsel). */
    GAMES,
    /** App-Anrufe (0.8.0): Eltern immer, Kinder und Gäste nur nach Freigabe. */
    CALLS,
    // 0.9.0
    /** Abos & Verträge mit Kündigungs-Wecker. */
    SUBSCRIPTIONS,
    /** Kleider- und Schuhgrößen der Kinder. */
    SIZES,
    /** Zeitkapsel & Kindermund. */
    MEMORIES,
    /** Familienrat: Abstimmungen. */
    POLLS,
    /** Müllabfuhr-Kalender. */
    WASTE,
    /** Smart-Home über Home Assistant. */
    SMART_HOME,
    // 0.10.0
    /** Vorrat (Kühlschrank, Keller …) mit Barcode und Haltbarkeit. */
    PANTRY,
    /** Abfahrten Bus & Bahn an der Haltestelle. */
    DEPARTURES,
    // 0.13.0
    /** Kindergeräte: Bildschirmzeit, App-Freigaben, Sperren, Gerät steuern. Kinder sehen nur ihre eigenen Regeln. */
    GUARD,
    // 0.15.0: eigene Rechte statt mitgeregelt (Tagesablauf/Routinen bisher über Aufgaben, Scanner über Kalender, Level über Startseite)
    /** Tagesablauf (Bildplan zum Abhaken). */
    DAY_PLANS,
    /** Routinen (wiederkehrende Abläufe). */
    ROUTINES,
    /** Zettel-Scanner (Termine aus Fotos). */
    SCANNER,
    /** Level, XP & Sticker. */
    LEVEL,
}

/** Vorlagen für Kinder-Rechte (Abschnitt 2.2). */
@Serializable
enum class PermissionTemplate { CHILD_UNDER_10, CHILD_10_PLUS, TEEN }

object Permissions {
    /**
     * 0.15.0: Neue Bereiche, die bisher über einen anderen Bereich mitgeregelt wurden. Ohne eigene Einstellung
     * übernehmen sie dessen Stufe – so verliert niemand Rechte, und ältere Apps (ohne diese Einträge) ändern nichts.
     */
    val DERIVED: Map<Module, Module> = mapOf(
        Module.DAY_PLANS to Module.TASKS, Module.ROUTINES to Module.TASKS, Module.SCANNER to Module.CALENDAR, Module.LEVEL to Module.HOME,
    )

    /** Erste App-Version (versionCode), die die Bereiche aus [DERIVED] kennt; ältere bekommen sie nicht geschickt. */
    const val DERIVED_SINCE_APP = 46

    /** Fehlende abgeleitete Bereiche mit der Stufe ihres Ursprungs füllen. */
    fun withDerived(levels: Map<Module, PermissionLevel>): Map<Module, PermissionLevel> =
        levels + DERIVED.filterKeys { it !in levels }.mapNotNull { (m, src) -> levels[src]?.let { m to it } }

    /** Für ältere Apps: unbekannte Bereiche entfernen (sonst scheitert das Einlesen). */
    fun forApp(levels: Map<Module, PermissionLevel>, appVersion: Int): Map<Module, PermissionLevel> =
        if (appVersion >= DERIVED_SINCE_APP) levels else levels - DERIVED.keys

    /** Haushaltsbuch ist für Kinder und Gäste niemals freigebbar. */
    val PARENT_ONLY: Set<Module> = setOf(Module.HOUSEHOLD_BOOK, Module.SUBSCRIPTIONS)

    fun template(template: PermissionTemplate): Map<Module, PermissionLevel> {
        val read = PermissionLevel.READ
        val write = PermissionLevel.WRITE
        val young = mapOf(
            Module.HOME to read,
            Module.CALENDAR to read,
            Module.TASKS to read,
            Module.SHOPPING to read,
            Module.MEALS to read,
            Module.TIMETABLE to read,
            Module.ALLOWANCE to read,
            Module.WISHLIST to write,
            Module.PINBOARD to write,
            Module.CHAT to write,
            Module.MAP to read,
            Module.CARDS to read,
            Module.WEATHER to read,
            Module.HOLIDAYS to read,
            Module.TRIPS to read,
            Module.EMERGENCY to read,
            Module.RIDES to read,
            Module.BIRTHDAYS to read,
            Module.GALLERY to write,
            Module.MEDICATION to read,
            Module.COUNTDOWNS to read,
            Module.GAMES to write,
            Module.SIZES to read,
            Module.MEMORIES to read,
            Module.POLLS to read,
            Module.WASTE to read,
            Module.PANTRY to read,
            Module.DEPARTURES to read,
            Module.GUARD to read,
        )
        val older = young + mapOf(
            Module.CALENDAR to write,
            Module.SHOPPING to write,
            Module.TIMETABLE to write,
            Module.BIRTHDAYS to write,
            Module.COUNTDOWNS to write,
            Module.POLLS to write,
            Module.PANTRY to write,
        )
        val base = when (template) {
            PermissionTemplate.CHILD_UNDER_10 -> young
            PermissionTemplate.CHILD_10_PLUS -> older
            // Jugendliche: eigener (privater) Periodenkalender
            PermissionTemplate.TEEN -> older + (Module.CYCLE to write)
        }
        val full = withDerived(base)
        return Module.entries.associateWith { module ->
            if (module in PARENT_ONLY) PermissionLevel.NONE else full[module] ?: PermissionLevel.NONE
        }
    }

    fun parent(): Map<Module, PermissionLevel> = Module.entries.associateWith { PermissionLevel.WRITE }

    /** Infoscreen: sieht nur, was er anzeigen kann, und darf nichts ändern. */
    fun device(): Map<Module, PermissionLevel> = Module.entries.associateWith { module ->
        when (module) {
            Module.HOME, Module.CALENDAR, Module.TASKS, Module.SHOPPING, Module.MEALS, Module.PINBOARD,
            Module.WEATHER, Module.HOLIDAYS, Module.MAP, Module.DAY_PLANS -> PermissionLevel.READ
            else -> PermissionLevel.NONE
        }
    }

    fun guest(): Map<Module, PermissionLevel> = Module.entries.associateWith { module ->
        when (module) {
            Module.CALENDAR, Module.EMERGENCY, Module.HOME, Module.LEVEL -> PermissionLevel.READ
            Module.CHAT -> PermissionLevel.WRITE
            else -> PermissionLevel.NONE
        }
    }
}

/** Einladungs-ID: 8 Zeichen ohne verwechselbare Zeichen (kein 0/O, 1/I/L), angezeigt als XXXX-XXXX. */
object InviteCodes {
    const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 8

    fun normalize(input: String): String =
        input.uppercase().filter { it in ALPHABET }

    fun format(code: String): String {
        val c = normalize(code)
        return if (c.length == LENGTH) c.substring(0, 4) + "-" + c.substring(4) else c
    }

    fun isWellFormed(input: String): Boolean = normalize(input).length == LENGTH

    /** Inhalt des QR-Codes / Deep Links. */
    fun joinUri(serverUrl: String, code: String): String =
        "familyplaner://join?server=" + java.net.URLEncoder.encode(serverUrl, "UTF-8") + "&code=" + normalize(code)
}

@Serializable
data class ErrorResponse(val code: String, val message: String)

@Serializable
data class HealthResponse(val status: String, val version: String, val apiVersion: Int, val setupDone: Boolean)
