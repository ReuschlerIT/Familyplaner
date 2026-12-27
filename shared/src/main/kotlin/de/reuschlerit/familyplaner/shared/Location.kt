package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ====================== Standort (Abschnitt 3.7 und 10) ======================

/** Eine Standortmeldung eines Handys. [at] = Zeitpunkt der Messung. */
@Serializable
data class LocationPoint(
    val lat: Double,
    val lon: Double,
    val accuracy: Float? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val at: Long,
)

@Serializable
data class LocationReport(val points: List<LocationPoint>)

@Serializable
data class LocationReportResponse(val stored: Int, val sharing: Boolean)

/** Letzte bekannte Position eines Mitglieds, wie sie der Aufrufer sehen darf. */
@Serializable
data class MemberLocation(
    val memberId: String,
    val lat: Double,
    val lon: Double,
    val accuracy: Float? = null,
    val battery: Int? = null,
    val charging: Boolean = false,
    val at: Long,
    /** Zone, in der sich das Mitglied gerade befindet (z. B. „Schule“). */
    val zoneId: String? = null,
    val zoneName: String? = null,
)

/** Freigabe-Einstellungen pro Mitglied. Kinder: nur Eltern dürfen ändern. */
@Serializable
data class LocationSettingsDto(
    val memberId: String,
    val sharing: Boolean,
    /** Nur für Eltern: Dürfen die Kinder meinen Standort sehen? */
    val visibleToChildren: Boolean,
    val pausedUntil: Long? = null,
    /** Nur für Eltern: Standort auf Infoscreens (Tablets der Familie) zeigen? */
    val visibleOnInfoscreen: Boolean = true,
    /** 0.23.0: Wann der eigene Standort vor Kindern verborgen ist (sieht nur das Elternteil selbst). */
    val hide: LocationHide = LocationHide(),
    /** 0.23.0: Kinder, für die der eigene Standort durch [hide] gerade verborgen ist. */
    val hiddenFor: List<String> = emptyList(),
)

@Serializable
data class UpdateLocationSettings(
    val sharing: Boolean? = null,
    val visibleToChildren: Boolean? = null,
    val pausedUntil: Long? = null,
    val clearPause: Boolean = false,
    val visibleOnInfoscreen: Boolean? = null,
    val hide: LocationHide? = null,
)

enum class ZoneEventKind { ENTER, EXIT, NOT_ARRIVED, SILENT, BATTERY_LOW, SOS }

@Serializable
data class ZoneEventDto(
    val id: String,
    val memberId: String,
    val kind: ZoneEventKind,
    val at: Long,
    val zoneId: String? = null,
    val zoneName: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)

@Serializable
data class LocationHistory(val memberId: String, val points: List<LocationPoint>, val events: List<ZoneEventDto>)

@Serializable
data class SosRequest(
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    val battery: Int? = null,
)

@Serializable
data class SosResponse(val eventId: String, val notified: Int)

/** „Handy suchen“: wie viele Geräte geweckt wurden (0 = Mitglied hat die Meldung abgeschaltet oder kein Gerät). */
@Serializable
data class FindPhoneResponse(val notified: Int)

/** Adresse aus der Suche bzw. zu einem Punkt (OpenStreetMap über den eigenen Server). */
@Serializable
data class AddressResult(val label: String, val lat: Double, val lon: Double)

/** Kartenstil, vom Server vorgegeben (kann dort ohne App-Update umgestellt werden). */
@Serializable
data class MapConfig(
    val styleLight: String,
    val styleDark: String,
    /** Satellitenbilder als Rasterkacheln ({z}/{x}/{y}); null = keine Satellitenansicht. */
    val satelliteTiles: String? = null,
    val satelliteAttribution: String? = null,
    /** Einfache Straßenkarte als Rasterkacheln ({z}/{x}/{y} bzw. {z}/{y}/{x}) für alte Tablets ohne OpenGL ES 3. */
    val streetTiles: String? = null,
    val streetAttribution: String? = null,
)

// ====================== Sicherheitszonen ======================

/** Was bei einem Kind in dieser Zone gemeldet wird. */
@Serializable
data class ZoneRule(val enter: Boolean = false, val exit: Boolean = true)

/**
 * Sicherheitszone (Sync-Typ [RecordTypes.ZONE], Modul Karte, nur Eltern schreiben).
 * [days] = 1 (Montag) … 7 (Sonntag), leer = jeden Tag. Zeitfenster und Ankunftszeit in Minuten ab Mitternacht.
 */
@Serializable
data class ZoneData(
    val name: String,
    val lat: Double,
    val lon: Double,
    val radius: Int = 200,
    val rules: Map<String, ZoneRule> = emptyMap(),
    val days: List<Int> = emptyList(),
    val fromMinute: Int? = null,
    val toMinute: Int? = null,
    /** „Warnung bei Nicht-Ankunft“: bis zu dieser Uhrzeit soll das Kind in der Zone sein. */
    val arriveByMinute: Int? = null,
    /** 0.10.0: Diese Zone ist ein Laden (Name = Laden) – Erinnerung an die Einkaufsliste beim Vorbeikommen. */
    val store: Boolean = false,
) {
    fun contains(lat: Double, lon: Double): Boolean = Geo.distance(this.lat, this.lon, lat, lon) <= radius

    /** Wird die Zone zu diesem Zeitpunkt überwacht (Tage + Zeitfenster)? */
    fun activeAt(t: ZonedDateTime): Boolean {
        if (days.isNotEmpty() && t.dayOfWeek.value !in days) return false
        val m = t.hour * 60 + t.minute
        val from = fromMinute ?: return true
        val to = toMinute ?: return true
        return if (from <= to) m in from..to else (m >= from || m <= to)
    }

    fun activeOnDay(day: DayOfWeek): Boolean = days.isEmpty() || day.value in days
}

object Geo {
    /** Entfernung in Metern (Haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Kreis als Vieleck (für die Darstellung auf der Karte). Liefert [lon, lat]-Paare, geschlossen. */
    fun circle(lat: Double, lon: Double, radius: Double, steps: Int = 64): List<Pair<Double, Double>> =
        (0..steps).map { i ->
            val angle = 2 * Math.PI * i / steps
            val dLat = radius * cos(angle) / 111_320.0
            val dLon = radius * sin(angle) / (111_320.0 * cos(Math.toRadians(lat)))
            (lon + dLon) to (lat + dLat)
        }

    /**
     * Aufenthalte für die Zeitleiste („8:02–13:15 Schule“): aufeinanderfolgende Punkte, die
     * höchstens [radius] Meter vom ersten Punkt entfernt bleiben und mindestens [minMinutes] dauern.
     */
    fun stays(points: List<LocationPoint>, radius: Double = 150.0, minMinutes: Int = 10): List<Stay> {
        val sorted = points.sortedBy { it.at }
        val out = mutableListOf<Stay>()
        var i = 0
        while (i < sorted.size) {
            val first = sorted[i]
            var j = i
            var sumLat = 0.0
            var sumLon = 0.0
            while (j < sorted.size && distance(first.lat, first.lon, sorted[j].lat, sorted[j].lon) <= radius) {
                sumLat += sorted[j].lat; sumLon += sorted[j].lon; j++
            }
            val last = sorted[j - 1]
            if (last.at - first.at >= minMinutes * 60_000L) {
                val n = j - i
                out += Stay(sumLat / n, sumLon / n, first.at, last.at)
                i = j
            } else {
                i++
            }
        }
        return out
    }
}

data class Stay(val lat: Double, val lon: Double, val from: Long, val to: Long)
