package de.reuschlerit.familyplaner.server

import java.io.File

/**
 * Einstellungen des Servers. Alles kommt aus Umgebungsvariablen (im Docker-Betrieb aus deploy/.env).
 * Ohne Angaben startet der Server im Entwicklungsmodus mit einer H2-Datenbank im Ordner ./data.
 */
data class ServerConfig(
    val port: Int,
    val publicUrl: String,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String,
    val jwtSecret: String,
    val dataDir: File,
    /** Hinter Caddy: echte Client-IP aus X-Forwarded-For lesen (für die Versuchsbegrenzung). */
    val trustProxy: Boolean = false,
    /** Push-Adressen umschreiben: „https://domain/push/=http://127.0.0.1:2586/“ – wenn HTTPS ein anderer Rechner macht. */
    val pushRewrite: Pair<String, String>? = null,
    val accessTokenMinutes: Long = 15,
    val refreshTokenDays: Long = 365,
    val joinAttemptsPerMinute: Int = 5,
    val loginAttemptsPerMinute: Int = 10,
    /** Standortverlauf in Tagen (Entscheidung: 90 Tage). */
    val locationRetentionDays: Int = 90,
    /** Kartenstil (OpenFreeMap, ohne Schlüssel). Kann auf selbst gehostete Kacheln umgestellt werden. */
    val mapStyleLight: String = "https://tiles.openfreemap.org/styles/liberty",
    val mapStyleDark: String = "https://tiles.openfreemap.org/styles/dark",
    val nominatimUrl: String = "https://nominatim.openstreetmap.org",
    /** Satellitenansicht (Rasterkacheln). Leer = ausgeschaltet. Nutzungsbedingungen des Anbieters beachten. */
    val mapSatellite: String? = DEFAULT_SATELLITE,
    val mapSatelliteAttribution: String = DEFAULT_SATELLITE_ATTRIBUTION,
    /** Einfache Straßenkarte als Rasterkacheln für alte Tablets ohne OpenGL ES 3 (Infoscreen). */
    val mapStreetTiles: String = DEFAULT_STREET_TILES,
    val mapStreetAttribution: String = DEFAULT_STREET_ATTRIBUTION,
    /** 32 Bytes für die Verschlüsselung sensibler Datensätze (FP_DATA_KEY, Base64). */
    val dataKey: ByteArray = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) },
    /** Quelle für Schulferien und Feiertage (kostenlos, ohne Schlüssel). */
    val holidaysUrl: String = "https://openholidaysapi.org",
    /** App-Anrufe: gemeinsames Geheimnis mit coturn (static-auth-secret) und TURN/STUN-Adressen. */
    val turnSecret: String? = null,
    val turnUrls: List<String> = emptyList(),
    val stunUrls: List<String> = emptyList(),
    /** Smart-Home über Home Assistant: Adresse (z. B. http://192.168.1.10:8123) und Langzeit-Zugangstoken. */
    val homeAssistantUrl: String? = null,
    val homeAssistantToken: String? = null,
    /** Produktsuche per Barcode (Open Food Facts); null = aus. */
    val productLookupUrl: String? = "https://world.openfoodfacts.org",
    /** info.json einer neueren Version; null = aus dem Git-Repository von familyplaner-update ableiten. */
    val updateCheckUrl: String? = null,
) {
    companion object {
        const val DEFAULT_SATELLITE = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
        const val DEFAULT_SATELLITE_ATTRIBUTION = "Bilder © Esri, Maxar, Earthstar Geographics"
        const val DEFAULT_STREET_TILES = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}"
        const val DEFAULT_STREET_ATTRIBUTION = "Karte © Esri, HERE, Garmin, © OpenStreetMap-Mitwirkende"

        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            val dataDir = File(env["FP_DATA_DIR"] ?: "./data").absoluteFile
            dataDir.mkdirs()
            val secret = env["FP_JWT_SECRET"]?.takeIf { it.length >= 32 } ?: loadOrCreateSecret(dataDir)
            return ServerConfig(
                port = env["FP_PORT"]?.toIntOrNull() ?: 8080,
                publicUrl = (env["FP_PUBLIC_URL"] ?: "http://localhost:8080").trimEnd('/'),
                dbUrl = env["FP_DB_URL"] ?: "jdbc:h2:file:${File(dataDir, "familyplaner").path};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
                dbUser = env["FP_DB_USER"] ?: "sa",
                dbPassword = env["FP_DB_PASSWORD"] ?: "",
                jwtSecret = secret,
                dataDir = dataDir,
                trustProxy = env["FP_TRUST_PROXY"] == "true",
                pushRewrite = env["FP_PUSH_REWRITE"]?.split('=', limit = 2)?.takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] },
                locationRetentionDays = env["FP_LOCATION_RETENTION_DAYS"]?.toIntOrNull()?.coerceIn(1, 3650) ?: 90,
                mapStyleLight = env["FP_MAP_STYLE_LIGHT"] ?: "https://tiles.openfreemap.org/styles/liberty",
                mapStyleDark = env["FP_MAP_STYLE_DARK"] ?: "https://tiles.openfreemap.org/styles/dark",
                // leer/„aus“/„off“ = keine Satellitenansicht, „standard“ oder nicht gesetzt = Esri
                mapSatellite = (env["FP_MAP_SATELLITE"]?.trim()?.takeUnless { it.equals("standard", true) } ?: DEFAULT_SATELLITE)
                    .takeIf { it.startsWith("https://") },
                mapSatelliteAttribution = env["FP_MAP_SATELLITE_ATTRIBUTION"] ?: DEFAULT_SATELLITE_ATTRIBUTION,
                mapStreetTiles = env["FP_MAP_STREET_TILES"]?.trim()?.takeIf { it.startsWith("https://") } ?: DEFAULT_STREET_TILES,
                mapStreetAttribution = env["FP_MAP_STREET_ATTRIBUTION"] ?: DEFAULT_STREET_ATTRIBUTION,
                nominatimUrl = (env["FP_NOMINATIM_URL"] ?: "https://nominatim.openstreetmap.org").trimEnd('/'),
                dataKey = env["FP_DATA_KEY"]?.takeIf { it.isNotBlank() }?.let { java.util.Base64.getDecoder().decode(it.trim()) } ?: loadOrCreateDataKey(dataDir),
                holidaysUrl = (env["FP_HOLIDAYS_URL"] ?: "https://openholidaysapi.org").trimEnd('/'),
                turnSecret = env["FP_TURN_SECRET"]?.takeIf { it.length >= 16 },
                turnUrls = env["FP_TURN_URLS"]?.split(',')?.map { it.trim() }?.filter { it.startsWith("turn") }.orEmpty(),
                stunUrls = env["FP_STUN_URLS"]?.split(',')?.map { it.trim() }?.filter { it.startsWith("stun") }.orEmpty(),
                homeAssistantUrl = env["FP_HA_URL"]?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                homeAssistantToken = env["FP_HA_TOKEN"]?.trim()?.takeIf { it.length >= 20 },
                productLookupUrl = env["FP_PRODUCT_LOOKUP_URL"]?.trim()?.let { if (it == "aus" || it.isEmpty()) null else it.trimEnd('/') } ?: "https://world.openfoodfacts.org",
                updateCheckUrl = env["FP_UPDATE_CHECK_URL"]?.trim(),
            )
        }

        /** Für Tests: frische In-Memory-Datenbank. */
        fun forTest(name: String = "test" + System.nanoTime()): ServerConfig {
            val dir = File(System.getProperty("java.io.tmpdir"), "fp-$name").apply { mkdirs() }
            return ServerConfig(
                port = 0,
                publicUrl = "http://localhost",
                dbUrl = "jdbc:h2:mem:$name;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                dbUser = "sa",
                dbPassword = "",
                jwtSecret = "test-secret-that-is-long-enough-for-hmac-256",
                dataDir = dir,
            )
        }

        /** Schlüssel für verschlüsselte Datensätze; ohne FP_DATA_KEY im Datenordner (muss mitgesichert werden!). */
        private fun loadOrCreateDataKey(dataDir: File): ByteArray {
            val file = File(dataDir, "data-key.txt")
            if (file.exists()) return java.util.Base64.getDecoder().decode(file.readText().trim())
            val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            file.writeText(java.util.Base64.getEncoder().encodeToString(key))
            return key
        }

        private fun loadOrCreateSecret(dataDir: File): String {
            val file = File(dataDir, "jwt-secret.txt")
            if (file.exists()) return file.readText().trim()
            val secret = Crypto.randomToken(48)
            file.writeText(secret)
            return secret
        }
    }
}

/** Uhr, die sich in Tests vorstellen lässt (z. B. um abgelaufene Einladungen zu prüfen). */
class AppClock {
    @Volatile
    var offsetMillis: Long = 0
    fun now(): Long = System.currentTimeMillis() + offsetMillis
}
