package de.reuschlerit.familyplaner.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.Transaction
import org.jetbrains.exposed.sql.transactions.transaction

object Settings : Table("settings") {
    val key = varchar("setting_key", 100)
    val value = varchar("setting_value", 2000)
    override val primaryKey = PrimaryKey(key)
}

object Families : Table("families") {
    val id = varchar("id", 36)
    val name = varchar("name", 200)
    val timezone = varchar("timezone", 64)
    val bundesland = varchar("bundesland", 64).nullable()
    val requireApproval = bool("require_approval")
    val createdAt = long("created_at")
    val placeName = varchar("place_name", 200).nullable()
    val latitude = double("latitude").nullable()
    val longitude = double("longitude").nullable()
    override val primaryKey = PrimaryKey(id)
}

object MediaTable : Table("media") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val ownerId = varchar("owner_id", 36)
    val mime = varchar("mime", 100)
    val size = long("size_bytes")
    val hasThumb = bool("has_thumb")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Members : Table("members") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val name = varchar("name", 100)
    val role = varchar("member_role", 16)
    val color = varchar("color", 16)
    val avatarMediaId = varchar("avatar_media_id", 36).nullable()
    val birthday = varchar("birthday", 10).nullable()
    val email = varchar("email", 254).nullable()
    val passwordHash = varchar("password_hash", 400).nullable()
    val status = varchar("status", 16)
    val kidMode = bool("kid_mode")
    val createdAt = long("created_at")
    val phone = varchar("phone", 40).nullable()
    override val primaryKey = PrimaryKey(id)
}

object Devices : Table("devices") {
    val id = varchar("id", 36)
    val memberId = varchar("member_id", 36)
    val name = varchar("name", 100)
    val refreshHash = varchar("refresh_hash", 64).nullable()
    val prevRefreshHash = varchar("prev_refresh_hash", 64).nullable()
    val refreshExpires = long("refresh_expires").nullable()
    val pollHash = varchar("poll_hash", 64).nullable()
    val pushEndpoint = varchar("push_endpoint", 1000).nullable()
    val lastSeen = long("last_seen")
    /** 0.20.0: von Infoscreens gemeldet. */
    val localIp = varchar("local_ip", 45).nullable()
    val appVersion = varchar("app_version", 20).nullable()
    /** 0.19.7: Spiele-Tablet – darf nur die Familienspiele. */
    val gamesOnly = bool("games_only").default(false)
    val revoked = bool("revoked")
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Invites : Table("invites") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val codeHash = varchar("code_hash", 64)
    val role = varchar("member_role", 16)
    val prefillName = varchar("prefill_name", 100).nullable()
    val forMember = varchar("for_member", 36).nullable()
    val expiresAt = long("expires_at")
    val usedAt = long("used_at").nullable()
    val usedBy = varchar("used_by", 36).nullable()
    val createdBy = varchar("created_by", 36)
    val revoked = bool("revoked")
    val createdAt = long("created_at")
    /** 0.13.3: Beim Beitritt alle anderen Geräte des Mitglieds abmelden (neues Handy statt zusätzliches). */
    val replaceDevices = bool("replace_devices").default(false)
    val gamesOnly = bool("games_only").default(false)
    override val primaryKey = PrimaryKey(id)
}

object PermissionsTable : Table("permissions") {
    val memberId = varchar("member_id", 36)
    val module = varchar("module_name", 32)
    val level = varchar("perm_level", 8)
    override val primaryKey = PrimaryKey(memberId, module)
}

object Records : Table("records") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val type = varchar("record_type", 40)
    val module = varchar("module_name", 32)
    val ownerId = varchar("owner_id", 36)
    val data = text("data").nullable()
    val deleted = bool("deleted")
    val seq = long("seq")
    val updatedAt = long("updated_at")
    val updatedBy = varchar("updated_by", 36)
    override val primaryKey = PrimaryKey(id)
}

object LocationSettingsTable : Table("location_settings") {
    val memberId = varchar("member_id", 36)
    val sharing = bool("sharing")
    val visibleToChildren = bool("visible_to_children")
    val visibleOnInfoscreen = bool("visible_on_infoscreen").default(true)
    val pausedUntil = long("paused_until").nullable()
    val hideRules = text("hide_rules").nullable()
    override val primaryKey = PrimaryKey(memberId)
}

object Locations : Table("locations") {
    val id = long("id").autoIncrement()
    val familyId = varchar("family_id", 36)
    val memberId = varchar("member_id", 36)
    val lat = double("lat")
    val lon = double("lon")
    val accuracy = float("accuracy").nullable()
    val battery = integer("battery").nullable()
    val charging = bool("charging")
    val recordedAt = long("recorded_at")
    val receivedAt = long("received_at")
    override val primaryKey = PrimaryKey(id)
}

object ZoneState : Table("zone_state") {
    val zoneId = varchar("zone_id", 36)
    val memberId = varchar("member_id", 36)
    val inside = bool("inside")
    val since = long("since")
    override val primaryKey = PrimaryKey(zoneId, memberId)
}

object ZoneEvents : Table("zone_events") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val memberId = varchar("member_id", 36)
    val zoneId = varchar("zone_id", 36).nullable()
    val zoneName = varchar("zone_name", 100).nullable()
    val kind = varchar("kind", 20)
    val at = long("at")
    val lat = double("lat").nullable()
    val lon = double("lon").nullable()
    override val primaryKey = PrimaryKey(id)
}

object NotificationsTable : Table("notifications") {
    val id = varchar("id", 36)
    val familyId = varchar("family_id", 36)
    val recipientId = varchar("recipient_id", 36)
    val kind = varchar("kind", 32)
    val title = varchar("title", 200)
    val body = varchar("body", 1000)
    val deepLink = varchar("deep_link", 300)
    val actorId = varchar("actor_id", 36).nullable()
    val groupKey = varchar("group_key", 100).nullable()
    val silent = bool("silent")
    val createdAt = long("created_at")
    val readAt = long("read_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object NotificationPrefsTable : Table("notification_prefs") {
    val memberId = varchar("member_id", 36)
    val data = text("data")
    override val primaryKey = PrimaryKey(memberId)
}

object MonitorFlags : Table("monitor_flags") {
    val key = varchar("flag_key", 150)
    val createdAt = long("created_at")
    override val primaryKey = PrimaryKey(key)
}

class Db(config: ServerConfig) {
    val dataSource = HikariDataSource(HikariConfig().apply {
        jdbcUrl = config.dbUrl
        username = config.dbUser
        password = config.dbPassword
        maximumPoolSize = 8
    })

    val database: Database

    init {
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate()
        database = Database.connect(dataSource)
    }

    fun <T> tx(block: Transaction.() -> T): T = transaction(database) { block() }

    suspend fun <T> io(block: Transaction.() -> T): T = withContext(Dispatchers.IO) { tx(block) }

    fun close() = dataSource.close()
}
