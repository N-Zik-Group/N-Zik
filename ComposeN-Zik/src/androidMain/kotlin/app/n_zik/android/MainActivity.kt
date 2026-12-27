package app.n_zik.android

import android.Manifest
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import com.kieronquinn.monetcompat.core.MonetActivityAccessException
import com.kieronquinn.monetcompat.core.MonetCompat
import com.kieronquinn.monetcompat.interfaces.MonetColorsChangedListener
import dev.kdrag0n.monet.theme.ColorScheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.design.glass.material.surfaces.neutralForeground
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.feature.onboarding.components.persistNextOnboardingStep
import app.n_zik.android.feature.onboarding.components.readOnboardingStep
import app.n_zik.android.feature.settings.components.appearance.preview.ThemeStoreAlertWorker
import app.n_zik.android.design.theme.ActivitySystemBars
import app.n_zik.android.design.theme.SystemBarAppearance
import app.n_zik.android.design.theme.configuredApplicationAppearance
import app.n_zik.android.app.shell.MainActivityContent
import app.n_zik.android.design.layout.InterfaceLayoutDirection
import app.n_zik.android.feature.rescue.screen.LibraryStartupScreen
import app.n_zik.android.design.state.persist.PersistMap
import app.n_zik.android.design.state.persist.PersistMapOwner
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.backup.startup.LibraryStartupState
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.client.applyProfileProxy
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.useVolumeKeysToChangeSongKey
import app.n_zik.android.data.downloads.services.withProfileDownloadCommandOwner
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.app.navigation.options.OnboardingStep
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.app.intents.library.MainActivityLibraryIntentCoordinator
import app.n_zik.android.app.intents.reminders.RewindPlaylistNotificationTarget
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.playPreviousIfAvailable
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.app.startup.MainActivityPlayerBinding
import app.n_zik.android.app.startup.MainActivityStaleDownloadWarning
import app.n_zik.android.app.startup.SettingsPlayerRestart
import app.n_zik.android.app.startup.initializeLaunchPreferences
import app.n_zik.android.app.startup.initializeLibraryWindow
import app.n_zik.android.app.startup.observeWindowPreferences
import app.n_zik.android.app.startup.registerStartupCookieWarning
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.core.configuration.shouldRecreateActivity
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.styling.invokeOnReady
import app.n_zik.android.design.styling.setDefaultPalette
import app.n_zik.android.integration.widgets.appearance.saveWidgetPalette

@UnstableApi
class MainActivity :
    AppCompatActivity(),
    MonetColorsChangedListener,
    PersistMapOwner
{
    var downloadHelper = MyDownloadHelper

    private val playerBinding = MainActivityPlayerBinding(this)

    internal var forceLoadingShimmer by mutableStateOf(false)
        private set

    internal val binder: PlayerServiceModern.Binder? get() = playerBinding.binder
    private val libraryIntents = MainActivityLibraryIntentCoordinator(this)
    private val staleDownloadWarning = MainActivityStaleDownloadWarning(this)

    internal var shortcutIntentAction: String?
        get() = libraryIntents.shortcutIntentAction
        set(value) { libraryIntents.shortcutIntentAction = value }

    internal var rewindDeckTarget: Pair<Int, Int>?
        get() = libraryIntents.rewindDeckTarget
        set(value) { libraryIntents.rewindDeckTarget = value }

    internal var rewindPlaylistTarget: RewindPlaylistNotificationTarget?
        get() = libraryIntents.rewindPlaylistTarget
        set(value) { libraryIntents.rewindPlaylistTarget = value }

    internal var openProfilesShortcut: Boolean
        get() = libraryIntents.openProfilesShortcut
        set(value) { libraryIntents.openProfilesShortcut = value }

    internal var openUpdaterShortcut: Boolean
        get() = libraryIntents.openUpdaterShortcut
        set(value) { libraryIntents.openUpdaterShortcut = value }

    internal var openPlayerColdToken: Long?
        get() = libraryIntents.openPlayerColdToken
        set(value) { libraryIntents.openPlayerColdToken = value }

    internal var openPlayerFromNotificationWarm: Boolean
        get() = libraryIntents.openPlayerFromNotificationWarm
        set(value) { libraryIntents.openPlayerFromNotificationWarm = value }

    internal var onboardingStep by mutableStateOf<OnboardingStep?>(null)
        private set

    internal fun advanceOnboarding() {
        val current = onboardingStep ?: return
        onboardingStep = persistNextOnboardingStep(current)
    }

    override val persistMap = PersistMap()

    private var _monet: MonetCompat? by mutableStateOf(null)
    internal val monet get() = _monet ?: throw MonetActivityAccessException()

    private val mutablePipState = mutableStateOf(false)
    internal val pipState: State<Boolean> get() = mutablePipState

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        PermissionUsageJournal.result(this, PermissionFeature.ONBOARDING, Manifest.permission.POST_NOTIFICATIONS, isGranted)
        if (!isGranted) {
            // If permission is denied, redirect to settings
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            startActivity(intent)
        }
    }

    private var screenCapturePolicy: app.n_zik.android.core.privacy.ScreenCapturePolicy? = null

    private var libraryUiStarted = false
    private val settingsPlayerRestart = SettingsPlayerRestart(
        this, { binder }, { playerBinding.isBound }, ::bindLibraryUi, ::unbindLibraryUi,
    )
    internal val settingsPlayerRestartInProgress: Boolean
        get() = settingsPlayerRestart.inProgress

    internal val libraryIntentDelivery: Long get() = libraryIntents.libraryIntentDelivery

    override fun onStart() {
        super.onStart()
        ThemeStoreAlertWorker.schedule(applicationContext)
        if (libraryUiStarted) bindLibraryUi()
    }

    private fun bindLibraryUi() {
        if (playerBinding.isBound || settingsPlayerRestart.destructionPending) return
        if (screenCapturePolicy == null) screenCapturePolicy = app.n_zik.android.core.privacy.ScreenCapturePolicy.bind(this)

        playerBinding.bind()
    }

    @UnstableApi
    internal fun restartSettingsPlayer(
        service: PlayerServiceModern.Binder,
        afterPlaybackStops: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?,
        afterServiceDestruction: (suspend () -> Unit)?,
        onComplete: (Boolean) -> Unit,
    ) {
        settingsPlayerRestart.restart(service, afterPlaybackStops, afterServiceDestruction, onComplete)
    }

    internal fun consumeRewindDeepLinks(intent: Intent?) = libraryIntents.consumeRewindDeepLinks(intent)

    internal fun consumeOpenPlayerDeepLink(intent: Intent?, cold: Boolean) =
        libraryIntents.consumeOpenPlayerDeepLink(intent, cold)

    override fun startService(service: Intent): ComponentName? =
        super.startService(withProfileDownloadCommandOwner(service))

    override fun startForegroundService(service: Intent): ComponentName? =
        super.startForegroundService(withProfileDownloadCommandOwner(service))

    /** Selects the tapped profile before storage binds, or runs the normal profile handoff. */
    internal fun consumeProfileShortcut(intent: Intent?, handoff: (String) -> Unit = libraryIntents::handoffProfileShortcut) =
        libraryIntents.consumeProfileShortcut(intent, handoff)

    internal fun consumeProfileShortcutWarm(intent: Intent?) = libraryIntents.consumeProfileShortcutWarm(intent)

    @ExperimentalTextApi
    @UnstableApi
    @ExperimentalComposeUiApi
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forceLoadingShimmer = BuildConfig.DEBUG && intent.getBooleanExtra("nzik_debug_force_shimmer", false)
        val startup = (application as? MainApplication)?.libraryStartup
        libraryIntents.restore(savedInstanceState)
        if (startup == null || startup.state.value == LibraryStartupState.Ready) {
            startLibraryUi(savedInstanceState)
            return
        }

        libraryIntents.awaitStartup(savedInstanceState)
        setInterfaceContent {
            val state by startup.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAppearance provides configuredAppearance(isSystemInDarkTheme())) {
                LibraryStartupScreen(state, startup::start, useAppAppearance = true)
            }
        }
        lifecycleScope.launch(NzikDispatchers.UI) {
            startup.state.first { it == LibraryStartupState.Ready }
            lifecycle.withStarted {
                startLibraryUi(savedInstanceState)
                bindLibraryUi()
                staleDownloadWarning.consume()
            }
        }
    }

    @OptIn(ExperimentalTextApi::class, UnstableApi::class, ExperimentalComposeUiApi::class)
    private fun startLibraryUi(savedInstanceState: Bundle?) {
        libraryUiStarted = true
        val isRestoredInstance = libraryIntents.isRestoredInstance(savedInstanceState)
        val restoredNavigation = libraryIntents.prepareColdNavigation(savedInstanceState, isRestoredInstance)
        _monet = initializeLibraryWindow()
        monet.setDefaultPalette()
        monet.addMonetColorsChangedListener(listener = this, notifySelf = false)
        monet.updateMonetColors()

        libraryIntents.restoreColdTargets(intent, restoredNavigation, isRestoredInstance)

        monet.invokeOnReady {
            if (!isDestroyed) startApp(isRestoredInstance)
        }

        libraryIntents.consumeColdDeepLinks(intent, restoredNavigation)

        checkIfAppIsRunningInBackground()
        // Verify the backup location once startup has recovered the library.
        lifecycleScope.launch(NzikDispatchers.DATA) {
            BackupManager.verifyBackupLocation(this@MainActivity)
        }

        // Ask for notification permission if necessary
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionUsageJournal.request(this, PermissionFeature.ONBOARDING, Manifest.permission.POST_NOTIFICATIONS)
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    internal fun checkIfAppIsRunningInBackground() {
        val runningAppProcessInfo = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(runningAppProcessInfo)
        appRunningInBackground =
            runningAppProcessInfo.importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        mutablePipState.value = isInPictureInPictureMode
        Timber.tag("MainActivity").d("onPictureInPictureModeChanged: $isInPictureInPictureMode")
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun startApp(isRestoredInstance: Boolean) {
        initializeLaunchPreferences()
        registerStartupCookieWarning()

        staleDownloadWarning.observe()

        observeWindowPreferences()

        val launchedFromNotification = intent?.extras?.getBoolean("fromWidget") ?: false

        Timber.tag("MainActivity").d("onCreate launchedFromNotification: $launchedFromNotification intent ${intent.action}")

        libraryIntents.prepareInitialShortcut(intent, isRestoredInstance)
        onboardingStep = readOnboardingStep()

        applyProfileProxy(this)

        setInterfaceContent { MainActivityContent(launchedFromNotification) }
    }

    @Composable
    internal fun DeliverPendingLibraryNavigation(navController: NavController, onRouteChanged: () -> Unit) {
        libraryIntents.DeliverPendingNavigation(navController, onRouteChanged)
    }

    override fun onResume() {
        super.onResume()
        val mainApplication = application as? MainApplication
        mainApplication?.createNotificationChannels(resources)
        if (mainApplication?.refreshShortcutLanguage(this) == true) {
            playerBinding.refreshWidgetLocale()
        }
        appRunningInBackground = false
    }

    override fun onPause() {
        super.onPause()
        appRunningInBackground = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        libraryIntents.save(outState, libraryUiStarted)
        super.onSaveInstanceState(outState)
    }

    @UnstableApi
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (BuildConfig.DEBUG && intent.hasExtra("nzik_debug_force_shimmer")) {
            forceLoadingShimmer = intent.getBooleanExtra("nzik_debug_force_shimmer", false)
            if (intent.action == null && intent.data == null &&
                intent.extras?.keySet() == setOf("nzik_debug_force_shimmer")
            ) return
        }
        libraryIntents.receiveWarmIntent(intent, libraryUiStarted)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        staleDownloadWarning.onWindowFocusChanged(hasFocus, libraryUiStarted)
    }

    private fun unbindLibraryUi() = playerBinding.unbind()

    @UnstableApi
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event)
        }
        val player = binder?.player
        if (player?.currentMediaItem == null || !preferences.getBoolean(useVolumeKeysToChangeSongKey, false)) {
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) player.playNextIfAvailable()
            else player.playPreviousIfAvailable()
        }
        return true
    }

    @UnstableApi
    override fun onStop() {
        // Keep the active player's artwork and controls mounted while this task is in the background.
        if (binder?.player?.currentMediaItem == null) unbindLibraryUi()
        super.onStop()
    }

    @UnstableApi
    override fun onDestroy() {
        unbindLibraryUi()
        screenCapturePolicy?.close()
        screenCapturePolicy = null
        super.onDestroy()

        runCatching {
            _monet?.removeMonetColorsChangedListener(this)
            _monet = null
            // NzikDispatchers is process-lifetime and shared with PlayerServiceModern's
            // StreamResolver, which can outlive this Activity — never close it here.
        }.onFailure {
            Timber.tag("MainActivity").e("onDestroy removeMonetColorsChangedListener ${it.stackTraceToString()}")
        }

    }

    internal fun savePaletteForWidget(palette: ColorPalette) = saveWidgetPalette(preferences, palette)

    private val systemBars = ActivitySystemBars(
        currentWindow = { window },
        readHideStatusBar = { preferences.getBoolean(hideStatusBarKey, false) },
    )

    private fun setInterfaceContent(content: @Composable () -> Unit) {
        setContent { InterfaceLayoutDirection(content) }
    }

    internal fun configuredAppearance(isSystemInDarkTheme: Boolean): Appearance =
        configuredApplicationAppearance(this, isSystemInDarkTheme) {
            Color(monet.getAccentColor(this))
        }

    @Composable
    internal fun PageSystemBarAppearance(glassMenuHost: GlassMenuHostState) {
        val background = LocalAppearance.current.colorPalette.background0
        val dark = neutralForeground(
            glassMenuHost.dialogs.systemBarSurface(background),
        ) == Color.White
        SideEffect { systemBars.setPageAppearance(dark) }
    }

    internal fun setPlayerSystemBarAppearance(appearance: SystemBarAppearance?) {
        systemBars.setPlayerAppearance(appearance)
    }

    companion object {
        const val action_search = "app.n_zik.android.action.search"
        const val action_songs = "app.n_zik.android.action.songs"
        const val action_albums = "app.n_zik.android.action.albums"
        const val actions_artists = "app.n_zik.android.action.artists"
        const val action_library = "app.n_zik.android.action.library"
        // Profile shortcuts (spec-profile-shortcuts): the generic one opens the profiles page;
        // the direct per-profile one carries the stable profile ID in [EXTRA_PROFILE_ID] and
        // launches in it (cold) or switches to it (warm).
        const val action_profiles = "app.n_zik.android.action.profiles"
        const val action_profile = "app.n_zik.android.action.profile"

        // Debug-only backdoor to the OTA updater screen (unreachable in debug builds, where
        // IS_AUTOUPDATE is false and the About card is not clickable):
        // adb shell am start -n <pkg>/<activity> -a app.n_zik.android.action.debug_open_updater
        const val action_debug_open_updater = "app.n_zik.android.action.debug_open_updater"
        const val EXTRA_PROFILE_ID = "profileId"
        // "Now playing" notification tap (spec-notification-click-opens-player): the
        // notification's content intent — PlayerServiceModern's global session activity
        // (the PendingIntent media3 uses as the notification content intent, option B) —
        // carries this one-shot token. The tap always deploys the full player, regardless
        // of the keepPlayerMinimized setting.
        const val EXTRA_OPEN_PLAYER_TOKEN = "openPlayerToken"
    }

    override fun onMonetColorsChanged(
        monet: MonetCompat,
        monetColors: ColorScheme,
        isInitialChange: Boolean
    ) {
        val colorPaletteName =
            preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
        if (!isInitialChange && colorPaletteName == ColorPaletteName.MaterialYou &&
            shouldRecreateActivity(Database.isClosed)
        ) {
            this@MainActivity.recreate()
        }
    }

}

// Player rendering observes this flag to resume decorations when the activity returns.
var appRunningInBackground: Boolean by mutableStateOf(false)

val LocalPlayerServiceBinder = staticCompositionLocalOf<PlayerServiceModern.Binder?> { null }

val LocalPlayerAwareWindowInsets = compositionLocalOf<WindowInsets> { TODO() }

val LocalDownloadHelper = staticCompositionLocalOf<MyDownloadHelper> { error("No Downloader provided") }

val LocalPlayerSheetState =
    staticCompositionLocalOf<PlayerSheetState> { error("No player sheet state provided") }

val LocalPendingMiniPlayerAction = staticCompositionLocalOf<MutableState<PendingMiniPlayerAction?>> { error("No PendingMiniPlayerAction state provided") }
val LocalIsShowingLyrics = staticCompositionLocalOf<MutableState<Boolean>> { error("No LocalIsShowingLyrics provided") }
val LocalIsShowingVisualizer = staticCompositionLocalOf<MutableState<Boolean>> { error("No LocalIsShowingVisualizer provided") }
val LocalTopBarOffset = staticCompositionLocalOf<State<Float>> { mutableStateOf(0f) }
val LocalBottomBarOffset = staticCompositionLocalOf<State<Float>> { mutableStateOf(0f) }
val LocalDownloadStatesMap = staticCompositionLocalOf<Map<String, DownloadedStateMedia>> { emptyMap() }
