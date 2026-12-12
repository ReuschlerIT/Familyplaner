package de.reuschlerit.familyplaner.push

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.*
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * UnifiedPush (Abschnitt 11.1): Die ntfy-App (oder ein anderer „Verteiler“) hält eine Verbindung zum
 * Push-Server und weckt den Familyplaner, sobald der eigene Server etwas meldet. Der Weckruf enthält
 * keine Inhalte; die App holt sich die Benachrichtigungen danach selbst vom Familien-Server.
 *
 * Umgesetzt direkt nach der UnifiedPush-Spezifikation für Android (Broadcasts), ohne Zusatzbibliothek.
 */
object UnifiedPush {
    private const val ACTION_REGISTER = "org.unifiedpush.android.distributor.REGISTER"
    private const val ACTION_UNREGISTER = "org.unifiedpush.android.distributor.UNREGISTER"
    const val ACTION_MESSAGE_ACK = "org.unifiedpush.android.distributor.MESSAGE_ACK"

    const val ACTION_NEW_ENDPOINT = "org.unifiedpush.android.connector.NEW_ENDPOINT"
    const val ACTION_MESSAGE = "org.unifiedpush.android.connector.MESSAGE"
    const val ACTION_REGISTRATION_FAILED = "org.unifiedpush.android.connector.REGISTRATION_FAILED"
    const val ACTION_UNREGISTERED = "org.unifiedpush.android.connector.UNREGISTERED"

    /** Paketname der ntfy-App (empfohlener Verteiler). */
    const val NTFY_PACKAGE = "io.heckel.ntfy"

    private fun prefs(context: Context) = context.getSharedPreferences("unifiedpush", Context.MODE_PRIVATE)

    fun token(context: Context): String = prefs(context).getString("token", null)
        ?: UUID.randomUUID().toString().also { prefs(context).edit().putString("token", it).apply() }

    fun endpoint(context: Context): String? = prefs(context).getString("endpoint", null)
    fun distributor(context: Context): String? = prefs(context).getString("distributor", null)

    internal fun saveEndpoint(context: Context, endpoint: String?) = prefs(context).edit().putString("endpoint", endpoint).apply()

    /** Installierte Verteiler (z. B. ntfy). */
    fun distributors(context: Context): List<String> {
        val pm = context.packageManager
        val intent = Intent(ACTION_REGISTER)
        val receivers = if (Build.VERSION.SDK_INT >= 33) pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.queryBroadcastReceivers(intent, 0)
        return receivers.mapNotNull { it.activityInfo?.packageName }.filter { it != context.packageName }.distinct()
    }

    /** Beim Verteiler anmelden. Liefert false, wenn keiner installiert ist (dann: ntfy-App installieren). */
    fun register(context: Context): Boolean {
        val available = distributors(context)
        val chosen = distributor(context)?.takeIf { it in available }
            ?: available.firstOrNull { it == NTFY_PACKAGE }
            ?: available.firstOrNull()
            ?: return false
        prefs(context).edit().putString("distributor", chosen).apply()
        val identity = PendingIntent.getBroadcast(context, 0, Intent("de.reuschlerit.familyplaner.UP_IDENTITY").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
        context.sendBroadcast(
            Intent(ACTION_REGISTER).setPackage(chosen)
                .putExtra("token", token(context))
                .putExtra("application", context.packageName)
                .putExtra("pi", identity)
                .putExtra("message", "Familyplaner"),
        )
        return true
    }

    fun unregister(context: Context) {
        val d = distributor(context) ?: return
        context.sendBroadcast(Intent(ACTION_UNREGISTER).setPackage(d).putExtra("token", token(context)).putExtra("application", context.packageName))
        prefs(context).edit().remove("endpoint").apply()
    }
}

/** Empfängt Nachrichten des Verteilers (Weckruf, neue Push-Adresse, Abmeldung). */
@AndroidEntryPoint
class PushReceiver : BroadcastReceiver() {
    @Inject lateinit var api: ApiClient
    @Inject lateinit var sync: SyncRepository

    override fun onReceive(context: Context, intent: Intent) {
        // Nur Nachrichten mit unserem eigenen, geheimen Token annehmen.
        if (intent.getStringExtra("token") != UnifiedPush.token(context)) return
        when (intent.action) {
            UnifiedPush.ACTION_NEW_ENDPOINT -> {
                val endpoint = intent.getStringExtra("endpoint") ?: return
                UnifiedPush.saveEndpoint(context, endpoint)
                val pending = goAsync()
                scope.launch {
                    runCatching { api.setPushEndpoint(endpoint) }
                    pending.finish()
                }
            }
            UnifiedPush.ACTION_MESSAGE -> {
                // Sofort selbst nachsehen (z. B. „Handy suchen“ muss ohne Verzögerung klingeln);
                // der Worker gleicht danach zusätzlich alles ab.
                val pending = goAsync()
                scope.launch {
                    runCatching { kotlinx.coroutines.withTimeout(8_000) { sync.fetchNotifications() } }
                    pending.finish()
                }
                PushWakeWorker.enqueue(context)
                intent.getStringExtra("id")?.let { id ->
                    UnifiedPush.distributor(context)?.let { d ->
                        context.sendBroadcast(Intent(UnifiedPush.ACTION_MESSAGE_ACK).setPackage(d).putExtra("token", UnifiedPush.token(context)).putExtra("id", id))
                    }
                }
            }
            UnifiedPush.ACTION_UNREGISTERED, UnifiedPush.ACTION_REGISTRATION_FAILED -> {
                UnifiedPush.saveEndpoint(context, null)
                val pending = goAsync()
                scope.launch {
                    runCatching { api.setPushEndpoint(null) }
                    pending.finish()
                }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/** Nach einem Weckruf sofort abgleichen und neue Benachrichtigungen anzeigen. */
@androidx.hilt.work.HiltWorker
class PushWakeWorker @dagger.assisted.AssistedInject constructor(
    @dagger.assisted.Assisted context: Context,
    @dagger.assisted.Assisted params: WorkerParameters,
    private val sync: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        sync.sync()
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = de.reuschlerit.familyplaner.Notifications.syncForegroundInfo(applicationContext)

    companion object {
        fun enqueue(context: Context) {
            val req = OneTimeWorkRequestBuilder<PushWakeWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("push-wake", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
