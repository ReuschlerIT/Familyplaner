package de.reuschlerit.familyplaner.server

import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

/**
 * Verwaltung auf dem Server (Notfälle), z. B. im Docker-Container:
 *   familyplaner-admin members
 *   familyplaner-admin setup-code
 *   familyplaner-admin reset-password <email> <neues-passwort>
 *   familyplaner-admin logout-member <member-id>
 *   familyplaner-admin remove-member <member-id> [--daten-loeschen [--ja]]
 */
object AdminCli {
    fun run(args: List<String>) {
        val config = ServerConfig.fromEnv()
        val services = Services(config, admin = true)
        try {
            when (args.firstOrNull()?.lowercase()) {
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
                "remove-member" -> {
                    val id = args.getOrNull(1) ?: return usage()
                    val name = services.db.tx { Members.selectAll().where { Members.id eq id }.singleOrNull()?.get(Members.name) }
                    if (name == null) { println("Kein Mitglied mit dieser ID. Liste: familyplaner-admin members"); return }
                    if ("--daten-loeschen" !in args) {
                        services.purge.deactivate(id)?.let { println(it); return }
                        println("„$name“ ist entfernt und auf allen Geräten abgemeldet.")
                        println("Alle Einträge (Stundenplan, Taschengeld, Termine …) bleiben erhalten. Zuweisen an ein anderes Mitglied:")
                        println("Eltern-App → Mehr → Familie → Daten ehemaliger Mitglieder.")
                        println("Endgültig mit allen Daten löschen: familyplaner-admin remove-member $id --daten-loeschen")
                        return
                    }
                    println("„$name“ ($id) wird endgültig gelöscht: Konto, Geräte, Rechte, Standorte, Benachrichtigungen")
                    println("und alle eigenen Daten (Aufgaben-XP, Periodenkalender, Taschengeld …). Chats und Medien bleiben.")
                    println("Das lässt sich nicht rückgängig machen.")
                    if ("--ja" !in args) {
                        print("Zum Bestätigen „ja“ eingeben: ")
                        if (readlnOrNull()?.trim()?.lowercase() != "ja") { println("Abgebrochen."); return }
                    }
                    services.purge.request(id)?.let { println(it); return }
                    println("Gesperrt und abgemeldet. Der Server löscht jetzt die Daten …")
                    // Der laufende Server erledigt den Auftrag innerhalb einer Minute.
                    val until = System.currentTimeMillis() + 90_000
                    while (services.purge.exists(id) && System.currentTimeMillis() < until) Thread.sleep(2_000)
                    println(
                        if (!services.purge.exists(id)) "Fertig: „$name“ und die zugehörigen Daten sind gelöscht."
                        else "Der Server hat den Auftrag noch nicht erledigt (läuft er?). Er löscht beim nächsten Start automatisch.",
                    )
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
              remove-member <member-id>             Mitglied entfernen und abmelden; seine Daten bleiben
                                                    erhalten und lassen sich in der App neu zuweisen
              remove-member <member-id> --daten-loeschen [--ja]
                                                    Mitglied und seine Daten endgültig löschen
                                                    (Chats und Medien bleiben erhalten)
            """.trimIndent(),
        )
    }
}
