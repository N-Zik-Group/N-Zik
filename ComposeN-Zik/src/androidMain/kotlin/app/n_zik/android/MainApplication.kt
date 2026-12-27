package app.n_zik.android

import java.io.File

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Process
import android.os.StrictMode
import androidx.core.content.ContextCompat
import coil3.ImageLoader
import coil3.SingletonImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.betterlyrics.BetterLyrics
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.discordrpc.DiscordRpc
import app.n_zik.android.discordrpc.gateway.GatewayWebSocket
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.notifications.installAppNotificationChannels
import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.feature.settings.components.accounts.youtube.applyUseLoginForSearch
import app.n_zik.android.feature.settings.components.accounts.youtube.searchPolicyListener
import app.n_zik.android.data.backup.database.DatabaseBackup
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.startup.LibraryStartup
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.cache.materializeImageCacheCustomMb
import app.n_zik.android.core.maintenance.startMaintenanceBootChain
import app.n_zik.android.data.migration.MonthlyPlaylistCleanup
import app.n_zik.android.data.migration.RemovedSettingsMigration
import app.n_zik.android.data.migration.migrateCredentialsToEncrypted
import app.n_zik.android.core.network.client.applyProfileProxy
import app.n_zik.android.core.network.client.NetworkGate
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.data.ondevice.SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.core.rescue.process.RescueProcess
import app.n_zik.android.feature.rewind.data.scheduleRewindWork
import app.n_zik.android.data.settings.ensureDefaultColorPaletteMode
import app.n_zik.android.data.settings.ensurePlayerBehaviorDefaults
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.downloads.services.withProfileDownloadCommandOwner
import app.n_zik.android.integration.audiobar.VisualizerCaptureCoordinator
import app.n_zik.android.integration.musicbrainz.workers.MbBackfillWorker
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.integration.downloadable.native.FfmpegModule
import app.n_zik.android.integration.downloadable.download.ModuleDownloadCancelReceiver
import app.n_zik.android.integration.downloadable.catalog.ModuleUpdateStatus
import app.n_zik.android.musicbrainz.MBCircuitBreakerPersistence
import app.n_zik.android.musicbrainz.logging.MBLogger
import app.n_zik.android.musicbrainz.MusicBrainz
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.debug.installStartupDiagnostics
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.integration.youtubelogin.expireYouTubeLogin
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.mbCircuitFailuresKey
import app.n_zik.android.data.settings.mbCircuitOpenUntilKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.readProfileIds
import app.n_zik.android.data.settings.regionOverrideKey
import app.n_zik.android.app.shortcuts.launcherShortcutsNeedRetry
import app.n_zik.android.app.shortcuts.registerAppShortcuts
import app.n_zik.android.app.shortcuts.supportsLauncherShortcuts
import app.n_zik.android.data.profiles.preferences.saveProfileLastUsed
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.observeWidgetPlaylists
import app.n_zik.android.integration.widgets.refreshHomeWidgets
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.session.YouTubeSession
import app.n_zik.innertube.session.hasYouTubeAuthCookie
import app.n_zik.innertube.models.common.ArtistConjunctions
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.kugou.KuGou
import app.n_zik.lastfm.LastFm
import app.n_zik.lrclib.LrcLib
import app.n_zik.android.nextvisualizer.audio.VisualizerHelper

class MainApplication : Application(), SingletonImageLoader.Factory {
    private val searchPolicyObserver = searchPolicyListener { cookieStatus == CookieStatus.VALID }

    override fun startService(service: Intent): ComponentName? =
        super.startService(withProfileDownloadCommandOwner(service))

    override fun startForegroundService(service: Intent): ComponentName? =
        super.startForegroundService(withProfileDownloadCommandOwner(service))


    internal val libraryStartup = LibraryStartup(
        recover = { DatabaseRestoreJournal.onProcessStart(this, mainProcess = isMainProcess()) },
        initialize = {
            if (isMainProcess()) initializeMainProcess()
            cleanRetiredLibraryFiles()
        },
    )

    internal suspend fun awaitLibraryReady() = libraryStartup.awaitReady()

    private fun cleanRetiredLibraryFiles() {
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            DatabaseRestoreJournal.cleanRetiredFiles(filesDir, includeRescueBackups = true)
            runCatching { DatabaseRestoreJournal.cleanAbandonedImports(this@MainApplication) }
                .onFailure { Timber.tag("MainApplication").w(it, "Could not clean abandoned database imports") }
            runCatching { DatabaseBackup.cleanAbandonedExports(this@MainApplication) }
                .onFailure { Timber.tag("MainApplication").w(it, "Could not clean abandoned database exports") }
        }
    }

    override fun onCreate() {
        super.onCreate()

        // RescueActivity runs in the :rescue process. Starting the full app there can make
        // that process claim WebView's data directory and crash the next main-process WebView.
        if (!isMainProcess()) {
            libraryStartup.start()
            return
        }

        Dependencies.init(this)
        MediaVisibility.bind(this)

        // Consume fresh Rescue kill requests before library startup.
        // Clearing the request before exit prevents a restart loop.
        val staleKillRequest = runCatching { RescueProcess.discardStaleKillRequest(this) }.getOrDefault(false)
        if (!staleKillRequest && runCatching { RescueProcess.consumeKillRequest(this) }.getOrDefault(false)) {
            // killProcess is the public API for ending a process from inside (the framework's
            // exitProcess is @hide and not part of the SDK).
            Process.killProcess(Process.myPid())
            return
        }

        // Register the kill receiver before initialization so Rescue can stop a failed startup.
        RescueProcess.registerKillMainReceiver(this)

        // Register app shortcuts before library initialization so that the Rescue
        // shortcut exists even if initialization crashes below.
        refreshShortcutLanguage(ContextCompat.getContextForLanguage(this), refreshWidgets = false)

        libraryStartup.start()
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            awaitLibraryReady()
            refreshHomeWidgets(applicationContext)
            observeWidgetPlaylists(applicationContext)
        }
    }

    private fun initializeMainProcess() {
        (readProfileIds() + DEFAULT_PROFILE_ID).forEach { id ->
            runCatching { materializeImageCacheCustomMb(profileDataPrefs(this, id)) }
                .onFailure { Timber.tag("MainApplication").w(it, "Could not normalize profile cache limits") }
        }
        // Publish library ownership after the lease is acquired, while the early kill
        // receiver stays available even when startup is still waiting.
        RescueProcess.startAliveMarkerUpdater(this)

        // Register cancellation early so a download can be stopped during startup.
        val moduleCancelReceiver = ModuleDownloadCancelReceiver()
        val moduleCancelFilter = IntentFilter(ModuleDownloadCancelReceiver.CANCEL_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(moduleCancelReceiver, moduleCancelFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(moduleCancelReceiver, moduleCancelFilter)
        }

        if (isDeviceLibraryEnabled() && preferences.getBoolean(SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY, true)) {
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                scanDeviceLibrary()
            }
        }
        WidgetAppearance.observeIdlePreferences(this)
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            PickedImageEditor.cleanupOrphans(applicationContext)
            runCatching { ScopedTemporaryFiles.cleanAbandonedSabrStages(applicationContext) }
                .onFailure { Timber.tag("MainApplication").w("Temporary SABR cleanup failed (%s)", it.javaClass.simpleName) }
        }

        // Seed System before composition because older preference reads default to Dark.
        ensureDefaultColorPaletteMode(preferences)
        ensurePlayerBehaviorDefaults(preferences)

        // The Profiles page uses this timestamp for its relative last-used label.
        runCatching {
            saveProfileLastUsed(getActiveProfile(this), System.currentTimeMillis())
        }.onFailure { t ->
            Timber.tag("MainApplication").w(t, "Could not record the active profile last use")
        }

        // Restore a fresh saved session without making it a startup dependency.
        runCatching {
            val listenTogetherClient = ListenTogetherClient(this)
            val listenTogetherManager = ListenTogetherManager(listenTogetherClient, this)
            listenTogetherManager.initialize()
        }.onFailure { t ->
            Timber.tag("MainApplication").e(t, "Listen Together init failed")
        }

        // Route InnertubeLogger (JVM module) to Timber (Android debug log)
        InnertubeLogger.addListener { tag, level, message, throwable ->
            when (level) {
                InnertubeLogger.Level.DEBUG -> Timber.tag(tag).d(throwable, "%s", message)
                InnertubeLogger.Level.INFO -> Timber.tag(tag).i(throwable, "%s", message)
                InnertubeLogger.Level.WARN -> Timber.tag(tag).w(throwable, "%s", message)
                InnertubeLogger.Level.ERROR -> Timber.tag(tag).e(throwable, "%s", message)
            }
        }

        // Route MBLogger (JVM module) to Timber (Android debug log)
        MusicBrainz.appVersion = BuildConfig.VERSION_NAME
        // Persist the circuit breaker's cooldown across app restarts — otherwise
        // force-quitting the app during a MusicBrainz outage would silently reset it.
        MBCircuitBreakerPersistence.load = { preferences.getLong(mbCircuitOpenUntilKey, 0L) }
        MBCircuitBreakerPersistence.save = { value -> preferences.edit().putLong(mbCircuitOpenUntilKey, value).apply() }
        MBCircuitBreakerPersistence.loadFailures = { preferences.getInt(mbCircuitFailuresKey, 0) }
        MBCircuitBreakerPersistence.saveFailures = { value -> preferences.edit().putInt(mbCircuitFailuresKey, value).apply() }
        MBLogger.addListener { tag, level, message, throwable ->
            when (level) {
                MBLogger.Level.DEBUG -> Timber.tag(tag).d(throwable, "%s", message)
                MBLogger.Level.INFO -> Timber.tag(tag).i(throwable, "%s", message)
                MBLogger.Level.WARN -> Timber.tag(tag).w(throwable, "%s", message)
                MBLogger.Level.ERROR -> Timber.tag(tag).e(throwable, "%s", message)
            }
        }

        ArtistConjunctions.conjunctions = listOf(R.string.common_artist_conjunction_and).mapNotNull { id ->
            runCatching { getString(id) }.getOrNull()
        }

        // The mini-player can request a snapshot before the full visualizer mounts.
        VisualizerHelper.snapshotProvider = VisualizerCaptureCoordinator::currentSnapshot

        // Same seam pattern (issue #606, Goal G5): modules/discordrpc is a forked submodule
        // and can't depend on NzikDispatchers either.
        DiscordRpc.backgroundDispatcher = NzikDispatchers.DATA

        migrateCredentialsToEncrypted()
        YouTubeArtistProvenance.observe(this)
        runCatching { RemovedSettingsMigration.run(preferences) }
            .onFailure { Timber.tag("MainApplication").w(it, "Removed settings migration failed") }
        // One-shot cleanup of the legacy `monthly:YYYYMM` playlists, abandoned with the
        // on-the-fly generation mechanism (flag-guarded, idempotent, background)
        runCatching { MonthlyPlaylistCleanup.run(this) }
            .onFailure { Timber.tag("MainApplication").w(it, "Monthly playlists cleanup failed") }
        startMaintenanceBootChain(this)
        InnerTubeXPlayer.initialize(this)

        // Setup session BEFORE prewarm — ensures session is stable when IO thread starts
        val oldPolicy = StrictMode.allowThreadDiskReads()
        try {
            applyProfileProxy(this)
            val regionOverride = preferences.getString(regionOverrideKey, "")
            if (!regionOverride.isNullOrBlank()) {
                Innertube.regionOverrideActive = true
                Innertube.regionOverride = regionOverride
            }
            val sessionProfile = getActiveProfile(this)
            val profilePreferences = preferences
            profilePreferences.registerOnSharedPreferenceChangeListener(searchPolicyObserver)
            Innertube.onYouTubeSessionExpired = { rejected ->
                if (sessionProfile == getActiveProfile(this)) {
                    profilePreferences.expireYouTubeLogin(encryptedPreferences, rejected)
                }
            }
            val useLoginForBrowse = preferences.getBoolean(useLoginForBrowseKey, true)
            val youtubeLoginEnabled = encryptedPreferences.getBoolean(enableYouTubeLoginKey, false)
            Innertube.useLoginForBrowse = false
            applyUseLoginForSearch(this, isLoginEnabled = false)
            
            // The JVM modules use this app-provided connectivity gate because they have no Android context.
            Innertube.offlineGate = NetworkGate::isOnline
            LrcLib.offlineGate = NetworkGate::isOnline
            MusicBrainz.offlineGate = NetworkGate::isOnline
            LastFm.offlineGate = NetworkGate::isOnline
            KuGou.offlineGate = NetworkGate::isOnline
            BetterLyrics.offlineGate = NetworkGate::isOnline
            GatewayWebSocket.offlineGate = NetworkGate::isOnline

            val savedCookie = if (youtubeLoginEnabled) encryptedPreferences.getString(ytCookieKey, null) else null
            cookieStatus = when {
                savedCookie.isNullOrBlank() -> CookieStatus.NOT_LOGGED_IN
                preferences.getBoolean(ytCookieExpiredKey, false) -> CookieStatus.EXPIRED
                !hasYouTubeAuthCookie(savedCookie) -> CookieStatus.INVALID
                else -> CookieStatus.VALID
            }
            if (cookieStatus == CookieStatus.VALID) {
                Store.initSession(this@MainApplication)
                Innertube.useLoginForBrowse = useLoginForBrowse
                applyUseLoginForSearch(this, isLoginEnabled = true)
            } else {
                Store.setSession(YouTubeSession(null, null, null, null))
            }

            Store.prefetchCookie()

        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }

        // Prewarm InnerTubeX in background — wait for visitorData like Metrolist
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            try {
                // Wait up to 12s for visitorData (like Metrolist)
                var waitedMs = 0
                while (Innertube.visitorData.isNullOrBlank() && waitedMs < 12_000) {
                    delay(500)
                    waitedMs += 500
                }
                InnerTubeXPlayer.prewarm()
                Timber.tag("MainApplication").d("InnerTubeX prewarm completed")
            } catch (e: CancellationException) {
                Timber.tag("MainApplication").w("InnerTubeX prewarm cancelled (session changed)")
            } catch (e: Exception) {
                Timber.tag("MainApplication").w(e, "InnerTubeX prewarm failed")
            }
        }

        createNotificationChannels()

        // Only detect updates at launch. Downloads start on first use or from Extensions.
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val moduleUpdate = withContext(NzikDispatchers.DATA) { FfmpegModule.checkForUpdate() }
            if (moduleUpdate is ModuleUpdateStatus.UpdateAvailable) {
                Toaster.i(R.string.modules_update_available)
            }
        }

        // Enrich artist/album MusicBrainz metadata in background (first run after 1h)
        MbBackfillWorker.schedule(this)

        scheduleRewindWork(this)

        installStartupDiagnostics()
    }

    private var shortcutLocaleTags: String? = null
    private var launcherLocaleTags: String? = null

    internal fun refreshShortcutLanguage(context: Context, refreshWidgets: Boolean = true): Boolean {
        val localeTags = context.resources.configuration.locales.toLanguageTags()
        val widgetsNeedRefresh = refreshWidgets && launcherLocaleTags != localeTags
        if (widgetsNeedRefresh) launcherLocaleTags = localeTags
        if (supportsLauncherShortcuts && (shortcutLocaleTags != localeTags || launcherShortcutsNeedRetry) &&
            registerAppShortcuts(context)
        ) {
            shortcutLocaleTags = localeTags
        }
        return widgetsNeedRefresh
    }

    private var notificationChannelLocaleTags: String? = null

    internal fun createNotificationChannels(strings: Resources = appTextResources()) {
        val localeTags = strings.configuration.locales.toLanguageTags()
        if (notificationChannelLocaleTags == localeTags) return
        installAppNotificationChannels(this, strings)
        notificationChannelLocaleTags = localeTags
        sendBroadcast(Intent(app.n_zik.android.integration.bridge.BridgeServerService.ACTION_REFRESH_LOCALE).setPackage(packageName))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isMainProcess()) {
            createNotificationChannels()
            refreshShortcutLanguage(ContextCompat.getContextForLanguage(this), refreshWidgets = false)
        }
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return if (Dependencies.isInitialized) {
            ImageCacheFactory.LOADER
        } else {
            ImageCacheFactory.bootstrapLoader(context)
        }
    }

    enum class CookieStatus { NOT_LOGGED_IN, VALID, INVALID, EXPIRED }

    companion object {
        var cookieStatus: CookieStatus = CookieStatus.NOT_LOGGED_IN
            internal set
    }

    private fun isMainProcess(): Boolean {
        val processName =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                runCatching {
                    File("/proc/self/cmdline").readText().substringBefore('\u0000')
                }.getOrNull()?.takeIf(String::isNotBlank)
                    ?: run {
                        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                        activityManager.runningAppProcesses
                            ?.firstOrNull { it.pid == Process.myPid() }
                            ?.processName
                    }
            }
        return processName == packageName
    }
}

internal suspend fun Context.awaitLibraryReady() {
    (applicationContext as? MainApplication)?.awaitLibraryReady()
}

internal fun Context.requireLibraryAccess() {
    (applicationContext as? MainApplication)?.libraryStartup?.requireRecovered()
}

object Dependencies {
    lateinit var application: MainApplication
        private set

    val isInitialized: Boolean
        get() = ::application.isInitialized

    internal fun init(application: MainApplication) {

        this.application = application
    }
}
