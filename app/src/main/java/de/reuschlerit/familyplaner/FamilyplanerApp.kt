package de.reuschlerit.familyplaner

import android.app.Application
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import de.reuschlerit.familyplaner.data.ApiClient
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import okhttp3.OkHttpClient
import androidx.hilt.work.HiltWorker
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.HiltAndroidApp
import de.reuschlerit.familyplaner.data.SyncRepository
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class FamilyplanerApp : Application(), Configuration.Provider, ImageLoaderFactory {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var sync: SyncRepository
    @Inject lateinit var api: ApiClient
    @Inject lateinit var store: de.reuschlerit.familyplaner.data.SessionStore
    @Inject lateinit var locationSharing: de.reuschlerit.familyplaner.location.LocationSharing
    @Inject lateinit var appScope: kotlinx.coroutines.CoroutineScope
    @Inject lateinit var account: de.reuschlerit.familyplaner.data.AccountRepository
    @Inject lateinit var updater: de.reuschlerit.familyplaner.update.AppUpdater
    @Inject lateinit var babyStation: dagger.Lazy<de.reuschlerit.familyplaner.baby.BabyStation>
    @Inject lateinit var babyListener: dagger.Lazy<de.reuschlerit.familyplaner.baby.BabyListener>

    /** Bilder vom eigenen Server laden: mit Anmelde-Token, dauerhaft zwischengespeichert (auch offline sichtbar). */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder().addInterceptor { chain ->
                // Token nur an den eigenen Server – nie an fremde Bildquellen (Kartenkacheln, Rezeptbilder …)
                val own = store.session.value?.serverUrl?.let { runCatching { java.net.URI(it).host }.getOrNull() }
                val sameHost = own != null && chain.request().url.host.equals(own, ignoreCase = true)
                val token = if (sameHost) runBlocking { runCatching { api.freshAccessToken() }.getOrNull() } else null
                val req = chain.request().newBuilder().apply { if (token != null) header("Authorization", "Bearer $token") }.build()
                chain.proceed(req)
            }.build()
        }
        .respectCacheHeaders(false)
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("media")).maxSizeBytes(300L * 1024 * 1024).build() }
        .components { if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory()) }
        .crossfade(true)
        .build()

    /**
     * 0.16.4: Bilder aus Chats dauerhaft auf dem Gerät (eigener Speicher, den Android nicht leert und den die Galerie
     * nicht verdrängt) – einmal geladen, kommen sie nie wieder vom Server.
     */
    val chatImageLoader: ImageLoader by lazy {
        coil.Coil.imageLoader(this).newBuilder()
            .diskCache { DiskCache.Builder().directory(filesDir.resolve("chat/images")).maxSizeBytes(1024L * 1024 * 1024).build() }
            .build()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Echtzeit-Verbindung nur im Vordergrund; im Hintergrund übernimmt der periodische Abgleich (und später Push).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                sync.startLive()
                // Dauerverbindung für Anrufe (im Vordergrund darf Android den Dienst immer starten)
                if (store.session.value != null && store.session.value?.gamesOnly != true) de.reuschlerit.familyplaner.push.LiveService.ensure(this@FamilyplanerApp, foreground = true)
            }
            override fun onStop(owner: LifecycleOwner) {
                sync.stopLive()
                updater.installWhenIdle() // 0.19.8: fertig geladenes Update einspielen, sobald niemand die App benutzt
            }
        })
        de.reuschlerit.familyplaner.kiosk.Kiosk.protectFrame(this)
        // 0.32.0: Babyfon wurde unsanft beendet (Akku leer, Neustart): Klingelton und „Nicht stören“ zurückstellen
        runCatching { de.reuschlerit.familyplaner.baby.BabyQuiet.exit(this) }
        SyncWorker.schedulePeriodic(this)
        de.reuschlerit.familyplaner.data.FolderShare.schedule(this)
        de.reuschlerit.familyplaner.data.VideoCompat.schedule(this)
        Notifications.createChannels(this)
        // Kinderschutz: wirkt nur, wenn Eltern für dieses Mitglied Regeln angelegt haben
        de.reuschlerit.familyplaner.guard.GuardEngine.start(this, sync, api, store, account, appScope)
        // Nach dem Anmelden: Push einrichten, Standort-Freigabe und Benachrichtigungs-Einstellungen laden.
        appScope.launch {
            var previous: String? = store.session.value?.deviceId
            store.session.map { it?.deviceId }.distinctUntilChanged().collect { device ->
                if (device == null) {
                    // 0.32.1: Wirklich abgemeldet (nicht: als Babyfon ohne Konto gestartet) – dann auch die Kopplung vergessen
                    if (previous != null) { babyStation.get().forget(); babyListener.get().forget() }
                    previous = null
                    locationSharing.stop()
                    de.reuschlerit.familyplaner.push.LiveService.stop(this@FamilyplanerApp)
                    return@collect
                }
                if (previous != device) sync.restartLive()
                previous = device
                // 0.19.7: Spiele-Tablet – keine Meldungen, Anrufe und kein Standort
                if (store.session.value?.gamesOnly == true) {
                    locationSharing.stop()
                    de.reuschlerit.familyplaner.push.LiveService.stop(this@FamilyplanerApp)
                    return@collect
                }
                // Gleich nach dem Beitritt auch die Dauerverbindung starten (sonst erst beim nächsten Öffnen der App)
                if (sync.foreground) de.reuschlerit.familyplaner.push.LiveService.ensure(this@FamilyplanerApp, foreground = true)
                val endpoint = de.reuschlerit.familyplaner.push.UnifiedPush.endpoint(this@FamilyplanerApp)
                if (endpoint != null) runCatching { api.setPushEndpoint(endpoint) }
                de.reuschlerit.familyplaner.push.UnifiedPush.register(this@FamilyplanerApp)
                locationSharing.refresh()
                sync.refreshNotificationPrefs()
            }
        }
    }
}

/** Abgleich im Hintergrund alle 15 Minuten (kleinster Abstand, den Android erlaubt). */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncRepository,
    private val importer: de.reuschlerit.familyplaner.data.CalendarImporter,
    private val location: de.reuschlerit.familyplaner.location.LocationSharing,
    private val updater: de.reuschlerit.familyplaner.update.AppUpdater,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Laufender Abgleich mit dem Samsung-/Gerätekalender (Abschnitt 3.8)
        if (importer.ongoing) runCatching { importer.importSelected() }
        sync.sync()
        // Sicherheitsnetz: Standort-Dienst läuft noch? Gepufferte Punkte senden.
        if (!sync.gamesOnly) runCatching { location.refresh(); location.submit(null) }
        // Neue App-Version auf dem Server? Laden und installieren (0.19.8: auf allen Geräten, soweit Android es
        // erlaubt) – auch ohne Push und ohne die App zu öffnen.
        runCatching { updater.checkInBackground() }
        return if (sync.status.value == null) Result.success() else Result.retry()
    }

    companion object {
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
