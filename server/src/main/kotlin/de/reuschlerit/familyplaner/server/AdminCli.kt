package de.reuschlerit.familyplaner.server

import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

/**
 * Verwaltung auf dem Server (Notfälle), z. B. im Docker-Container:
 *   familyplaner-admin members
 *   familyplaner-admin setup-code
 *   familyplaner-admin reset-password <email> <neues-passwort>
 *   familyplaner-admin logout-member <member-id>
 */
object AdminCli {
    fun run(args: List<String>) {
        val config = ServerConfig.fromEnv()
        val services = Services(config)
        try {
            when (args.firstOrNull()) {
                "members" -> services.db.tx {
                    Members.selectAll().forEach {
                        println("${it[Members.id]}  ${it[Members.name].padEnd(16)} ${it[Members.role].padEnd(7)} ${it[Members.status].padEnd(8)} ${it[Members.email] ?: ""}")
                    }
                }
                "setup-code" -> {
                    val code = services.family.createSetupCode()
                    println(code?.let { "Einrichtungs-Code: $it" } ?: "Der Server ist bereits eingerichtet.")
                }
                "reset-password" -> {
                    val email = args.getOrNull(1) ?: return usage()
                    val pw = args.getOrNull(2) ?: return usage()
                    require(pw.length >= 10) { "Passwort muss mindestens 10 Zeichen haben." }
                    val n = services.db.tx {
                        Members.update({ Members.email eq email.lowercase() }) { it[passwordHash] = Crypto.hashPassword(pw) }
                    }
                    println(if (n == 1) "Passwort geändert." else "Kein Mitglied mit dieser E-Mail.")
                }
                "logout-member" -> {
                    val id = args.getOrNull(1) ?: return usage()
                    val n = services.db.tx {
                        Devices.update({ Devices.memberId eq id }) { it[revoked] = true; it[refreshHash] = null }
                    }
                    println("$n Gerät(e) abgemeldet.")
                }
                else -> usage()
            }
        } finally {
            services.close()
        }
    }

    private fun usage() {
        println(
            """
            Familyplaner-Verwaltung
              members                               Mitglieder anzeigen
              setup-code                            neuen Einrichtungs-Code erzeugen (nur vor der Einrichtung)
              reset-password <email> <passwort>     Passwort eines Elternteils neu setzen
              logout-member <member-id>             alle Geräte eines Mitglieds abmelden
            """.trimIndent(),
        )
    }
}
