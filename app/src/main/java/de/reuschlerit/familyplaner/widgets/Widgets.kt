package de.reuschlerit.familyplaner.widgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.data.namesByItem
import de.reuschlerit.familyplaner.data.observeShopLists
import de.reuschlerit.familyplaner.data.db.AppDatabase
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.screens.onDay
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun sync(): SyncRepository
    fun db(): AppDatabase
    fun store(): SessionStore
    fun api(): ApiClient
}

private fun Context.deps() = EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

private val DE = Locale.GERMANY
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", DE)
private fun Long.time() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFmt)

private val bg = ColorProvider(Color(0xFFFFFBF5))
private val ink = ColorProvider(Color(0xFF263238))
private val muted = ColorProvider(Color(0xFF607D8B))
private val accent = ColorProvider(Color(0xFF2E7D6B))

/** Tippen öffnet die App an der passenden Stelle (familyplaner://open/…). */
private fun open(context: Context, path: String?) = actionStartActivity(
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        if (path != null) data = Uri.parse("familyplaner://open/$path")
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    },
)

@Composable
private fun WidgetFrame(title: String, onClick: androidx.glance.action.Action, content: @Composable ColumnScope.() -> Unit) {
    Column(GlanceModifier.fillMaxSize().background(bg).cornerRadius(20.dp).padding(12.dp).clickable(onClick)) {
        Text(title, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = accent))
        Spacer(GlanceModifier.height(4.dp))
        content()
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = TextStyle(color = muted, fontSize = 13.sp))

/** Für wen der Stundenplan gezeigt wird: eigenes Kind-Profil, sonst das erste Kind. */
private suspend fun timetableOwner(context: Context): String? {
    val d = context.deps()
    val me = d.store().session.value?.memberId ?: return null
    val members = d.db().members().all()
    return if (members.firstOrNull { it.id == me }?.role == Role.CHILD.name) me else members.firstOrNull { it.role == Role.CHILD.name }?.id ?: me
}

// ====================== Heute ======================

class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val sync = context.deps().sync()
        val today = LocalDate.now()
        val events = sync.items(RecordTypes.EVENT, EventData.serializer()).onDay(today).sortedBy { it.data.start }
        val meal = sync.items(RecordTypes.MEAL, MealData.serializer()).filter { it.data.date == today.toString() }
            .sortedBy { if (it.data.slot == MealSlot.LUNCH) 0 else it.data.slot.ordinal + 1 }.firstOrNull()
        val weather = WeatherCache.get(context)
        provideContent {
            WidgetFrame(today.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", DE)), open(context, null)) {
                weather?.let { Text(it, style = TextStyle(color = ink, fontSize = 14.sp)) }
                meal?.let { Text("🍽️ ${it.data.title}", style = TextStyle(color = ink, fontSize = 14.sp)) }
                if (events.isEmpty()) Hint("Keine Termine")
                LazyColumn {
                    items(events.take(8), itemId = { it.id.hashCode().toLong() }) { e ->
                        Text((if (e.data.allDay) "ganztägig" else e.data.start.time()) + "  " + e.data.title, style = TextStyle(color = ink, fontSize = 14.sp), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Zuletzt bekanntes Wetter (wird beim Aktualisieren des Widgets vom eigenen Server geholt). */
object WeatherCache {
    private const val PREFS = "widget_weather"
    fun get(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("text", null)
    suspend fun refresh(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("at", 0) < 30 * 60_000L) return // höchstens alle 30 Minuten
        val w = withTimeoutOrNull(8_000) { runCatching { context.deps().api().weather() }.getOrNull() } ?: return
        val text = "%s %.0f° · %s".format(emoji(w.currentCode), w.currentTemp, w.description)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("text", text).putLong("at", System.currentTimeMillis()).apply()
    }
    private fun emoji(code: Int) = when (code) {
        0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"; in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌡️"
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }

// ====================== Einkaufsliste mit Abhaken ======================

private val itemKey = ActionParameters.Key<String>("item")

class ShoppingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val listName = context.deps().sync().observeShopLists().first().namesByItem()
        val items = context.deps().sync().items(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer())
            .filter { !it.data.checked }.sortedWith(compareBy({ listName[it.id].orEmpty() }, { it.data.category ?: "zzz" }, { it.data.name.lowercase() }))
        provideContent {
            WidgetFrame("🛒 Einkaufsliste (${items.size})", open(context, "shopping")) {
                if (items.isEmpty()) Hint("Alles eingekauft 🎉")
                LazyColumn {
                    items(items, itemId = { it.id.hashCode().toLong() }) { i ->
                        Row(
                            GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(actionRunCallback<CheckItemAction>(actionParametersOf(itemKey to i.id))),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("☐  ", style = TextStyle(color = accent, fontSize = 16.sp))
                            Text(i.data.name + (i.data.quantity?.let { " · $it" } ?: "") + (listName[i.id]?.let { " ($it)" } ?: ""), style = TextStyle(color = ink, fontSize = 14.sp), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Haken im Widget: Eintrag lokal abhaken (wird wie in der App synchronisiert). */
class CheckItemAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[itemKey] ?: return
        val sync = context.deps().sync()
        val item = sync.items(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).firstOrNull { it.id == id } ?: return
        sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), item.data.copy(checked = true), id)
        ShoppingWidget().update(context, glanceId)
    }
}

class ShoppingWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ShoppingWidget() }

// ====================== Stundenplan heute ======================

class TimetableWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val sync = context.deps().sync()
        val owner = timetableOwner(context)
        var day = LocalDate.now()
        // Nach Schulschluss bzw. am Wochenende den nächsten Schultag zeigen
        if (java.time.LocalTime.now().hour >= 15) day = day.plusDays(1)
        while (day.dayOfWeek.value > 5) day = day.plusDays(1)
        val t = sync.items(RecordTypes.TIMETABLE, TimetableData.serializer()).firstOrNull { it.data.memberId == owner }?.data
        val changes = sync.items(RecordTypes.TIMETABLE_CHANGE, TimetableChangeData.serializer()).map { it.data }
        val lessons = t?.let { Timetables.lessonsOn(it, changes, day) }.orEmpty()
        val name = owner?.let { o -> context.deps().db().members().all().firstOrNull { it.id == o }?.name }
        provideContent {
            WidgetFrame("📚 " + (if (day == LocalDate.now()) "Heute" else day.format(DateTimeFormatter.ofPattern("EEEE", DE))) + (name?.let { " · $it" } ?: ""), open(context, "timetable")) {
                if (t == null) Hint("Noch kein Stundenplan")
                else if (lessons.isEmpty()) Hint("Kein Unterricht 🎉")
                LazyColumn {
                    items(lessons, itemId = { it.period.toLong() }) { l ->
                        val cancelled = l.change?.cancelled == true
                        Text(
                            "${l.period + 1}. " + (l.change?.substitute?.takeIf { !cancelled } ?: l.lesson.subject) + if (cancelled) " – fällt aus" else "",
                            style = TextStyle(color = if (cancelled) ColorProvider(Color(0xFFC62828)) else ink, fontSize = 14.sp,
                                textDecoration = if (cancelled) TextDecoration.LineThrough else null),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

class TimetableWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TimetableWidget() }

// ====================== Essen heute (mit Bild) ======================

class MealWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val d = context.deps()
        val today = LocalDate.now().toString()
        val meal = d.sync().items(RecordTypes.MEAL, MealData.serializer()).filter { it.data.date == today }
            .sortedBy { if (it.data.slot == MealSlot.LUNCH) 0 else it.data.slot.ordinal + 1 }.firstOrNull()
        val bitmap: Bitmap? = meal?.data?.imageMediaId?.let { mediaId ->
            val url = d.api().mediaUrl(mediaId, thumb = true) ?: return@let null
            withTimeoutOrNull(10_000) {
                (context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(400).allowHardware(false).build()) as? SuccessResult)
                    ?.drawable?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap }
            }
        }
        provideContent {
            WidgetFrame("Heute gibt es …", open(context, "meals")) {
                if (meal == null) Hint("Noch nichts geplant")
                else {
                    if (bitmap != null) Image(ImageProvider(bitmap), meal.data.title, GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(12.dp), contentScale = androidx.glance.layout.ContentScale.Crop)
                    else Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
                        Text(meal.data.emoji ?: Meals.emojiFor(meal.data.title), style = TextStyle(fontSize = 48.sp))
                    }
                    Text(meal.data.title, style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ink), maxLines = 2)
                }
            }
        }
    }
}

class MealWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MealWidget() }

/** Countdown-Widget: eigene Countdowns, Ferien (aus dem Zwischenspeicher), Reisen und Geburtstage. */
class CountdownWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val d = context.deps()
        val today = LocalDate.now()
        val holidays = context.getSharedPreferences("holidays", Context.MODE_PRIVATE).getString("list", null)
            ?.let { runCatching { FamilyJson.decodeFromString(HolidayList.serializer(), it) }.getOrNull() }?.holidays.orEmpty()
        val own = d.sync().items(RecordTypes.COUNTDOWN, CountdownData.serializer()).filter { it.data.showOnHome }.mapNotNull { c ->
            runCatching { LocalDate.parse(c.data.date) }.getOrNull()?.takeIf { !it.isBefore(today) }?.let { CountdownItem(c.data.title, it, c.data.emoji, false, c.id) }
        }
        val trips = d.sync().items(RecordTypes.TRIP, TripData.serializer()).map { it.data }
        val people = d.sync().items(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer()).mapNotNull { p -> Birthdays.parse(p.data.date)?.let { p.data.name to it } }
        val next = (own + Countdowns.auto(today, holidays, trips, people)).sortedBy { it.date }.take(3)
        provideContent {
            WidgetFrame("Countdowns", open(context, "countdowns")) {
                if (next.isEmpty()) Hint("Nichts geplant")
                next.forEach { c ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, style = TextStyle(fontSize = 22.sp))
                        Column(GlanceModifier.defaultWeight().padding(start = 6.dp)) {
                            Text(c.title, style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, color = ink), maxLines = 1)
                            Text(Countdowns.label(c.date, today, false), style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ink))
                        }
                    }
                }
            }
        }
    }
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CountdownWidget() }

/** Alle Widgets neu zeichnen (nach dem Abgleich oder einer lokalen Änderung). */
object FamilyWidgets {
    private var job: Job? = null

    fun refreshSoon(context: Context, scope: CoroutineScope) {
        job?.cancel()
        job = scope.launch {
            delay(1_500) // mehrere Änderungen zusammenfassen
            refresh(context.applicationContext)
        }
    }

    suspend fun refresh(context: Context) {
        val mgr = GlanceAppWidgetManager(context)
        if (mgr.getGlanceIds(TodayWidget::class.java).isNotEmpty()) WeatherCache.refresh(context)
        runCatching { TodayWidget().updateAll(context) }
        runCatching { ShoppingWidget().updateAll(context) }
        runCatching { TimetableWidget().updateAll(context) }
        runCatching { MealWidget().updateAll(context) }
        runCatching { CountdownWidget().updateAll(context) }
    }
}
