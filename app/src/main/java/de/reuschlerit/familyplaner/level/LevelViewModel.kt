package de.reuschlerit.familyplaner.level

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/** Level, Rangliste und Stickeralbum. Die XP-Einträge kommen vom Server; hier wird nur gezählt. */
@HiltViewModel
class LevelViewModel @Inject constructor(
    sync: SyncRepository,
    account: AccountRepository,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val prefs = context.getSharedPreferences("stickers_seen", Context.MODE_PRIVATE)

    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val entries: StateFlow<List<XpEntryData>> = sync.observe(RecordTypes.XP_ENTRY, XpEntryData.serializer())
        .map { list -> list.map { it.data }.sortedByDescending { it.at } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Wie viele Sticker das Mitglied schon gesehen hat (für „Neue Sticker!“). */
    private val seenFlow = MutableStateFlow(0)
    val seenVersion: StateFlow<Int> = seenFlow

    fun seen(member: String): Int = prefs.getInt(member, -1)

    fun markSeen(member: String, count: Int) {
        prefs.edit().putInt(member, count).apply()
        seenFlow.value++
    }

    companion object {
        enum class Period(val label: String) { ALL("Gesamt"), WEEK("Diese Woche"), WINS("Siege") }

        fun weekStart(): Long = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** Wert für die Rangliste je Mitglied. */
        fun score(entries: List<XpEntryData>, member: String, period: Period): Int = when (period) {
            Period.ALL -> Levels.total(entries, member)
            Period.WEEK -> { val from = weekStart(); entries.filter { it.memberId == member && it.at >= from }.sumOf { it.xp } }
            Period.WINS -> entries.count { it.memberId == member && it.kind == XpKind.GAME_WIN }
        }

        fun dayText(at: Long): String {
            val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
            val today = LocalDate.now()
            return when (d) {
                today -> "heute"
                today.minusDays(1) -> "gestern"
                else -> "${d.dayOfMonth}.${d.monthValue}."
            }
        }
    }
}
