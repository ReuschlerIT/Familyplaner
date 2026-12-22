package de.reuschlerit.familyplaner.ui.screens

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Merkt sich auf diesem Handy, welche Bereiche zuletzt geöffnet und wonach zuletzt gesucht wurde (0.11.0).
 * Bleibt nur auf dem Gerät, geht nicht an den Server.
 */
object UsageStore {
    private const val PREFS = "usage"
    private var ctx: Context? = null
    private val _recentAreas = MutableStateFlow<List<String>>(emptyList())
    val recentAreas: StateFlow<List<String>> = _recentAreas.asStateFlow()
    private val _recentQueries = MutableStateFlow<List<String>>(emptyList())
    val recentQueries: StateFlow<List<String>> = _recentQueries.asStateFlow()

    fun init(context: Context) {
        if (ctx != null) return
        ctx = context.applicationContext
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _recentAreas.value = p.getString("areas", "").orEmpty().split('|').filter { it.isNotBlank() }
        _recentQueries.value = p.getString("queries", "").orEmpty().split('|').filter { it.isNotBlank() }
    }

    private fun save() {
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString("areas", _recentAreas.value.joinToString("|"))
            ?.putString("queries", _recentQueries.value.joinToString("|"))?.apply()
    }

    /** Bereich (Schlüssel aus dem ModuleCatalog) wurde geöffnet. */
    fun opened(key: String) {
        if (_recentAreas.value.firstOrNull() == key) return
        _recentAreas.value = (listOf(key) + _recentAreas.value.filter { it != key }).take(16)
        save()
    }

    fun searched(query: String) {
        val q = query.trim().replace("|", " ").take(40)
        if (q.length < 2) return
        _recentQueries.value = (listOf(q) + _recentQueries.value.filter { !it.equals(q, true) }).take(6)
        save()
    }

    fun clearQueries() { _recentQueries.value = emptyList(); save() }
}
