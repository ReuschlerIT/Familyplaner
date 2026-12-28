package de.reuschlerit.familyplaner.server

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import de.reuschlerit.familyplaner.shared.ApiInfo
import de.reuschlerit.familyplaner.shared.Role
import io.ktor.http.HttpStatusCode
import java.util.Date

/** Angemeldetes Gerät eines Mitglieds (aus dem Zugriffs-Token). */
data class Caller(
    val memberId: String,
    val familyId: String,
    val deviceId: String,
    val role: Role,
    /** 0.19.7: Spiele-Tablet. Hat nie Eltern-Rechte, auch wenn es mit dem Konto eines Elternteils verknüpft ist. */
    val gamesOnly: Boolean = false,
) {
    val isParent: Boolean get() = role == Role.PARENT && !gamesOnly

    /** Spiele-Tablets erreichen nur, was die Spiele brauchen; alles andere ist gesperrt (auch künftige Adressen). */
    fun mayCall(method: String, path: String): Boolean {
        if (!gamesOnly) return true
        val p = path.removePrefix(ApiInfo.BASE_PATH)
        return when (method) {
            "GET" -> p == "/me" || p == "/members" || p == "/sync/pull" || Regex("/media/[0-9a-f-]{36}").matches(p) || GAME_LIVE.matches(p)
            "POST" -> p == "/sync/push" || GAME_LIVE.matches(p) || GAME_DRAW.matches(p)
            "DELETE" -> p == "/devices/$deviceId" // sich selbst abmelden
            else -> false
        }
    }

    private companion object {
        val GAME_LIVE = Regex("/games/[0-9a-f-]{36}/(live|sketch)")
        val GAME_DRAW = Regex("/games/[0-9a-f-]{36}/(draw|party)")
    }
}

class ApiException(val status: HttpStatusCode, val code: String, override val message: String) : RuntimeException(message)

fun forbidden(message: String = "Keine Berechtigung") = ApiException(HttpStatusCode.Forbidden, "forbidden", message)
fun notFound(message: String = "Nicht gefunden") = ApiException(HttpStatusCode.NotFound, "not_found", message)
fun badRequest(code: String, message: String) = ApiException(HttpStatusCode.BadRequest, code, message)

class Tokens(private val config: ServerConfig, @Suppress("unused") private val clock: AppClock) {
    private val algorithm = Algorithm.HMAC256(config.jwtSecret)
    private val issuer = "familyplaner"

    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(issuer).build()

    fun accessToken(caller: Caller): Pair<String, Long> {
        // JWT-Zeiten immer nach echter Uhr (die Bibliothek prüft gegen die Systemzeit).
        val now = System.currentTimeMillis()
        val expires = now + config.accessTokenMinutes * 60_000
        val token = JWT.create()
            .withIssuer(issuer)
            .withSubject(caller.memberId)
            .withClaim("fam", caller.familyId)
            .withClaim("dev", caller.deviceId)
            .withClaim("role", caller.role.name)
            .withClaim("games", caller.gamesOnly)
            .withIssuedAt(Date(now))
            .withExpiresAt(Date(expires))
            .sign(algorithm)
        return token to expires
    }

    /** Prüft ein Token (z. B. für den WebSocket) und liefert den Aufrufer. */
    fun parse(token: String): Caller? = runCatching {
        val jwt = verifier.verify(token)
        Caller(
            memberId = jwt.subject,
            familyId = jwt.getClaim("fam").asString(),
            deviceId = jwt.getClaim("dev").asString(),
            role = Role.valueOf(jwt.getClaim("role").asString()),
            gamesOnly = jwt.getClaim("games").asBoolean() ?: false,
        )
    }.getOrNull()
}
