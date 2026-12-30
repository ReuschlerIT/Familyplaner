package de.reuschlerit.familyplaner.baby

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.shared.BabyPairing
import de.reuschlerit.familyplaner.shared.Babyfon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** 0.33.0: Alle Babygeräte, die dieses Elterngerät überwacht – für jeden Raum ein [BabyListener]. */
@Singleton
class BabyRooms @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val session: SessionStore,
) {
    private val main = BabyStore(context)
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<BabyListener>> = _all.asStateFlow()
    private var visible = false

    data class Signal(val vibrate: Boolean, val beep: Boolean)
    private val _signal = MutableStateFlow(Signal(main.vibrate, main.beep))
    val signal: StateFlow<Signal> = _signal.asStateFlow()

    /** Umschalten; beim Einschalten gleich vormachen. */
    fun vibrate(on: Boolean) { main.vibrate = on; _signal.value = _signal.value.copy(vibrate = on); if (on) BabyAlert.vibrate(context) }
    fun beep(on: Boolean) { main.beep = on; _signal.value = _signal.value.copy(beep = on); if (on) BabyAlert.beep() }

    private fun alert() { if (main.vibrate) BabyAlert.vibrate(context); if (main.beep) BabyAlert.beep() }

    val active: Boolean get() = _all.value.any { it.active }

    private fun load(): List<BabyListener> {
        if (main.role != BabyRole.PARENT) return emptyList()
        // Bis 0.32.1 gab es genau ein Babygerät: Kopplung und Einstellungen übernehmen
        if (main.rooms.isEmpty() && main.pairing != null) {
            main.copyTo(BabyStore(context, "babyfon_room_1"))
            main.forget()
            main.role = BabyRole.PARENT; main.rooms = listOf(1)
        }
        return main.rooms.map(::room)
    }

    private fun room(id: Int) = BabyListener(context, api, session, id, onNoise = ::alert) { if (active) BabyService.start(context) else BabyService.stop(context) }

    fun find(p: BabyPairing) = _all.value.firstOrNull { p.same(it.store.pairing) }

    /** QR-Code gescannt: neuer Raum oder der schon bekannte. null = zu viele. */
    @Synchronized fun pair(p: BabyPairing): BabyListener? {
        main.role = BabyRole.PARENT
        val known = find(p)
        if (known == null && _all.value.size >= Babyfon.MAX_ROOMS) return null
        val r = known ?: room((1..Babyfon.MAX_ROOMS).first { n -> _all.value.none { it.id == n } }).also { r ->
            _all.value += r
            main.rooms = _all.value.map { it.id }
        }
        r.pair(p)
        r.visible(visible)
        return r
    }

    @Synchronized fun forget(r: BabyListener) {
        r.forget()
        r.store.clear()
        _all.value -= r
        main.rooms = _all.value.map { it.id }
        if (_all.value.isEmpty() && main.role == BabyRole.PARENT) main.role = BabyRole.NONE
    }

    fun forgetAll() = _all.value.forEach(::forget)

    fun visible(on: Boolean) { visible = on; _all.value.forEach { it.visible(on) } }

    /** Von Android neu gestartet: Räume, denen zugehört wurde, wieder verbinden. */
    fun resume() = _all.value.filter { it.store.listening && !it.active }.forEach { it.start() }
}
