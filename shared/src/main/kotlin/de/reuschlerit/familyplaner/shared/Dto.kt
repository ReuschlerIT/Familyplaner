package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ---------- Anmeldung & Kopplung ----------

@Serializable
data class SetupRequest(
    val setupCode: String,
    val familyName: String,
    val parentName: String,
    val email: String,
    val password: String,
    val deviceName: String,
    val color: String = "#2F6FD0",
)

@Serializable
data class LoginRequest(val email: String, val password: String, val deviceName: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val memberId: String,
    val familyId: String,
    val deviceId: String,
    /** 0.19.7: Spiele-Tablet – dieses Gerät darf nur die Familienspiele. */
    val gamesOnly: Boolean = false,
)

@Serializable
data class JoinRequest(
    val code: String,
    val name: String,
    val color: String,
    val deviceName: String,
)

@Serializable
enum class JoinStatus { APPROVED, PENDING, REJECTED }

@Serializable
data class JoinResponse(
    val status: JoinStatus,
    val tokens: TokenResponse? = null,
    val pollToken: String? = null,
)

@Serializable
data class JoinPollRequest(val pollToken: String)

@Serializable
data class ChangePasswordRequest(val memberId: String, val newPassword: String)

// ---------- Familie & Mitglieder ----------

@Serializable
data class FamilyDto(
    val id: String,
    val name: String,
    val timezone: String,
    val bundesland: String?,
    val requireApproval: Boolean,
    /** Wohnort für Wetter (Abschnitt 3.1 Nr. 11). */
    val placeName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
data class MemberDto(
    val id: String,
    val name: String,
    val role: Role,
    val color: String,
    val avatarMediaId: String? = null,
    val birthday: String? = null,
    val status: MemberStatus,
    val kidMode: Boolean = false,
    /** Telefonnummer für „Anrufen“ (z. B. bei SOS), optional. */
    val phone: String? = null,
)

@Serializable
data class MeResponse(
    val member: MemberDto,
    val family: FamilyDto,
    val permissions: Map<Module, PermissionLevel>,
    val deviceId: String,
    /** 0.19.7: Spiele-Tablet – dieses Gerät darf nur die Familienspiele. */
    val gamesOnly: Boolean = false,
)

@Serializable
data class UpdateMemberRequest(
    val name: String? = null,
    val color: String? = null,
    val birthday: String? = null,
    val kidMode: Boolean? = null,
    val role: Role? = null,
    /** Leerer Text löscht die Nummer. */
    val phone: String? = null,
)

@Serializable
data class UpdateFamilyRequest(
    val name: String? = null,
    val bundesland: String? = null,
    val requireApproval: Boolean? = null,
    val placeName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

// ---------- Medien, Profilbild, Wetter ----------

@Serializable
data class MediaDto(val id: String, val mime: String, val size: Long, val hasThumb: Boolean)

@Serializable
data class SetAvatarRequest(val mediaId: String?)

@Serializable
data class GeoPlace(val name: String, val region: String?, val country: String?, val latitude: Double, val longitude: Double)

@Serializable
data class WeatherDay(val date: String, val code: Int, val minTemp: Double, val maxTemp: Double, val rainProbability: Int)

@Serializable
data class WeatherResponse(
    val placeName: String,
    val currentTemp: Double,
    val currentCode: Int,
    val description: String,
    val tip: String,
    val days: List<WeatherDay>,
    val fetchedAt: Long,
)

/** Stündliche Vorhersage (Wetter-Seite). */
@Serializable
data class WeatherHour(val at: Long, val temp: Double, val code: Int, val rainProbability: Int, val isDay: Boolean = true)

/** Tag der ausführlichen Vorhersage; der erste Eintrag ist gestern. */
@Serializable
data class WeatherDayDetail(
    val date: String, val code: Int, val minTemp: Double, val maxTemp: Double, val rainProbability: Int,
    val rainSum: Double = 0.0, val sunrise: Long? = null, val sunset: Long? = null, val uvMax: Double? = null,
)

/** Ausführliches Wetter für die Wetter-Seite (Open-Meteo, über den eigenen Server). */
@Serializable
data class WeatherDetails(
    val placeName: String,
    val lat: Double,
    val lon: Double,
    val fetchedAt: Long,
    val temp: Double,
    val feelsLike: Double? = null,
    val code: Int,
    val isDay: Boolean = true,
    val description: String,
    val tip: String,
    val humidity: Int? = null,
    val dewPoint: Double? = null,
    /** Luftdruck auf Meereshöhe in hPa und Änderung in den letzten 3 Stunden. */
    val pressure: Double? = null,
    val pressureTrend: Double? = null,
    val windSpeed: Double? = null,
    val windDirection: Int? = null,
    val windGust: Double? = null,
    /** Sichtweite in Metern. */
    val visibility: Double? = null,
    val uvIndex: Double? = null,
    val cloudCover: Int? = null,
    val hours: List<WeatherHour> = emptyList(),
    val days: List<WeatherDayDetail> = emptyList(),
    /** Europäischer Luftqualitätsindex (0–20 sehr gut … über 100 extrem schlecht). */
    val airQuality: Int? = null,
    val pm10: Double? = null,
    val pm25: Double? = null,
    /** Pollen (Körner/m³), Schlüssel: birch, alder, grass, mugwort, ragweed, olive. Leer außerhalb Europas. */
    val pollen: Map<String, Double> = emptyMap(),
)

@Serializable
data class InviteCreateRequest(
    val role: Role,
    val validityMinutes: Int,
    val prefillName: String? = null,
    /**
     * „Weiteres Gerät“ bzw. „Erneut einladen“: meldet ein Gerät für dieses bestehende Mitglied an – mit derselben ID,
     * sodass alle Einträge erhalten bleiben. Ab 0.13.3 auch für entfernte Mitglieder (werden beim Beitritt wieder aktiv).
     */
    val forMemberId: String? = null,
    /** 0.13.3: Beim Beitritt alle bisherigen Geräte des Mitglieds abmelden (z. B. neues Handy). */
    val replaceDevices: Boolean = false,
    /** 0.19.7: Spiele-Tablet für [forMemberId]: das Gerät spielt als dieses Mitglied, sieht und darf aber nur die Familienspiele. */
    val gamesOnly: Boolean = false,
)

@Serializable
data class InviteDto(
    val id: String,
    val role: Role,
    val prefillName: String?,
    val expiresAt: Long,
    val createdBy: String,
    /** Nur direkt nach dem Erzeugen gesetzt – der Server speichert lediglich einen Hash. */
    val code: String? = null,
    val joinUri: String? = null,
    val forMemberId: String? = null,
    /** Bestätigt, dass der Server die Begrenzung kennt (Server vor 0.19.7 würden einen Code mit vollen Rechten ausstellen). */
    val gamesOnly: Boolean = false,
)

@Serializable
data class JoinRequestDto(
    val memberId: String,
    val name: String,
    val color: String,
    val role: Role,
    val deviceName: String,
    val requestedAt: Long,
)

@Serializable
data class DeviceDto(
    val id: String,
    val memberId: String,
    val name: String,
    val lastSeen: Long,
    val current: Boolean,
    val gamesOnly: Boolean = false,
)

/** 0.20.0: Ein Infoscreen meldet seine Adresse im Heimnetz und seine App-Version. */
@Serializable
data class DeviceStatusReport(val ip: String? = null, val version: String? = null)

/** 0.20.0: Status eines Infoscreens für die Eltern. [ip] ist die zuletzt gemeldete Adresse im Heimnetz. */
@Serializable
data class InfoscreenStatus(
    val memberId: String,
    val connected: Boolean,
    val lastSeen: Long,
    val ip: String? = null,
    val version: String? = null,
    val device: String? = null,
)

@Serializable
data class PermissionsDto(val memberId: String, val levels: Map<Module, PermissionLevel>)

/** Für Eltern: Hat das Mitglied mindestens ein Gerät, das per Push geweckt werden kann (ntfy eingerichtet)? */
@Serializable
data class PushStatusDto(val ready: Map<String, Boolean>)

@Serializable
data class ApplyTemplateRequest(val template: PermissionTemplate)

@Serializable
data class PushEndpointRequest(val endpoint: String?)

// ---------- Synchronisierung ----------

@Serializable
data class RecordDto(
    val id: String,
    val type: String,
    val ownerId: String,
    val data: JsonElement?,
    val deleted: Boolean,
    val seq: Long,
    val updatedAt: Long,
    val updatedBy: String,
)

@Serializable
data class PushChange(
    val id: String,
    val type: String,
    val data: JsonElement? = null,
    val deleted: Boolean = false,
)

@Serializable
data class PushRequest(val changes: List<PushChange>)

@Serializable
data class PushResult(val id: String, val accepted: Boolean, val seq: Long? = null, val error: String? = null)

@Serializable
data class PushResponse(val results: List<PushResult>, val latestSeq: Long)

@Serializable
data class PullResponse(val records: List<RecordDto>, val latestSeq: Long, val hasMore: Boolean)

/** Nachricht über den WebSocket: „Es gibt Änderungen bis seq – bitte /sync/pull aufrufen.“ */
@Serializable
data class WsEvent(val type: String, val seq: Long = 0,
    /** 0.21.0: bei type = "rummy" der Zwischenstand beim Auslegen. */
    val rummy: RummyLive? = null,
    /** 0.25.0: bei type = "draw" das entstehende Bild (Malen & Raten). */
    val draw: DrawLive? = null)

// ---------- Etappe 5a: Rezept-Import, Bildsuche, Wetter für Orte ----------

@Serializable
data class RecipeImportRequest(val url: String)

@Serializable
data class RecipeImportResponse(val recipe: RecipeData, val warning: String? = null)

/** Rezeptvorschlag von einer bekannten Rezeptseite. Das Bild lädt die App über den eigenen Server (`/images/preview/{imageId}`). */
@Serializable
data class RecipeSuggestion(val source: String, val title: String, val url: String, val imageId: String? = null)

@Serializable
data class RecipeSuggestions(val items: List<RecipeSuggestion>, val failed: List<String> = emptyList())

object RecipeSources {
    /** Schlüssel → Anzeigename. */
    val all = linkedMapOf("gaumenfreundin" to "Gaumenfreundin", "familienkost" to "Familienkost", "chefkoch" to "Chefkoch")
}

/** Treffer der Bildsuche (Openverse). Vorschau und Übernahme laufen über den eigenen Server. */
@Serializable
data class ImageResult(val id: String, val title: String, val creator: String?, val license: String, val source: String?)

@Serializable
data class ImageImportRequest(val id: String)

@Serializable
data class ImageImportResponse(val media: MediaDto, val credit: String)

/** App-Update, das der eigene Server anbietet (siehe `familyplaner-apk`). */
@Serializable
data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val notes: String = "",
    val size: Long = 0,
)
