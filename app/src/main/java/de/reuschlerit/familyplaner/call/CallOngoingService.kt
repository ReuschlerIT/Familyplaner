package de.reuschlerit.familyplaner.call

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.R
import javax.inject.Inject

/** Hält Mikrofon und Gespräch am Leben, wenn die App in den Hintergrund geht. */
@AndroidEntryPoint
class CallOngoingService : Service() {
    @Inject lateinit var calls: CallManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CallNotifier.channels(this)
        val st = calls.state.value
        val name = st.peer?.name ?: "Familie"
        val open = PendingIntent.getActivity(this, 5, CallActivity.showIntent(this, st.callId ?: ""), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hang = PendingIntent.getBroadcast(this, 6, Intent(this, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_HANGUP), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CallNotifier.CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (st.phase == CallManager.Phase.ACTIVE) "Gespräch mit $name" else "Anruf mit $name wird aufgebaut …")
            .setContentText("App-Anruf")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setUsesChronometer(st.phase == CallManager.Phase.ACTIVE)
            .setWhen(if (st.since > 0) st.since else System.currentTimeMillis())
            .setContentIntent(open)
            .addAction(0, "Auflegen", hang)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(CallNotifier.ID_ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(CallNotifier.ID_ONGOING, n)
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, CallOngoingService::class.java)) }
        }
        fun update(context: Context) = start(context)
        fun stop(context: Context) {
            context.stopService(Intent(context, CallOngoingService::class.java))
        }
    }
}

/** Ablehnen (aus der Klingel-Benachrichtigung) und Auflegen (aus der Gesprächs-Benachrichtigung). */
@AndroidEntryPoint
class CallActionReceiver : android.content.BroadcastReceiver() {
    @Inject lateinit var calls: CallManager

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DECLINE -> intent.getStringExtra("callId")?.let { calls.decline(it) }
            ACTION_HANGUP -> calls.hangup()
        }
    }

    companion object {
        const val ACTION_DECLINE = "de.reuschlerit.familyplaner.call.DECLINE"
        const val ACTION_HANGUP = "de.reuschlerit.familyplaner.call.HANGUP"
    }
}
