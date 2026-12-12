package de.reuschlerit.familyplaner.server

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import org.slf4j.LoggerFactory

/**
 * Start:  bin/server   (Docker: automatisch)
 * Verwaltung (Admin-CLI):  bin/server admin <befehl>  bzw. im Container: familyplaner-admin <befehl>
 */
fun main(args: Array<String>) {
    if (args.firstOrNull() == "admin") {
        AdminCli.run(args.drop(1))
        return
    }
    val log = LoggerFactory.getLogger("Familyplaner")
    val config = ServerConfig.fromEnv()
    val services = Services(config)

    services.family.createSetupCode()?.let { code ->
        log.warn("")
        log.warn("==========================================================")
        log.warn("  Server noch nicht eingerichtet.")
        log.warn("  Einrichtungs-Code: {}", code)
        log.warn("  In der App: \"Neue Familie einrichten\" -> Server {} -> Code eingeben", config.publicUrl)
        log.warn("==========================================================")
        log.warn("")
    }

    services.startBackgroundJobs(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO))
    Runtime.getRuntime().addShutdownHook(Thread { services.close() })
    log.info("Familyplaner-Server startet auf {}:{} ({})", System.getenv("FP_HOST") ?: "0.0.0.0", config.port, config.publicUrl)
    // Ohne Docker lauscht der Server nur lokal (FP_HOST=127.0.0.1); Caddy davor übernimmt HTTPS.
    val host = System.getenv("FP_HOST")?.takeIf { it.isNotBlank() } ?: "0.0.0.0"
    embeddedServer(Netty, port = config.port, host = host) {
        familyplanerModule(services)
    }.start(wait = true)
}
