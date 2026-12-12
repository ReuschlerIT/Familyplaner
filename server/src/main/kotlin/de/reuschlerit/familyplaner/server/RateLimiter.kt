package de.reuschlerit.familyplaner.server

import io.ktor.http.HttpStatusCode
import java.util.concurrent.ConcurrentHashMap

/** Einfacher Zähler pro Schlüssel (z. B. IP-Adresse) und Minute – Schutz gegen Durchprobieren. */
class RateLimiter(private val clock: AppClock) {
    private val hits = ConcurrentHashMap<String, MutableList<Long>>()

    fun check(key: String, maxPerMinute: Int) {
        val now = clock.now()
        val list = hits.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > 60_000 }
            if (list.size >= maxPerMinute) {
                throw ApiException(HttpStatusCode.TooManyRequests, "rate_limited", "Zu viele Versuche. Bitte eine Minute warten.")
            }
            list.add(now)
        }
    }
}
