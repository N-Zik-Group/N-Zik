package app.n_zik.android.feature.settings.components.appearance.preview

import java.io.File
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import timber.log.Timber
import app.n_zik.android.LocalIsShowingLyrics
import app.n_zik.android.LocalIsShowingVisualizer
import app.n_zik.android.LocalPendingMiniPlayerAction
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.glass.artwork.rememberGlassArtworkDisplayColors
import app.n_zik.android.design.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.menu.SharedGlassMenuSheet
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.GlassSceneContent
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.LocalGlassPlayerOverlayActive
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.LocalGlassArtworkColor
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.dock.FloatingDockDimensions
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.FloatingDockState
import app.n_zik.android.app.navigation.dock.classicDockGeometry
import app.n_zik.android.app.navigation.dock.dockHasAttachedMini
import app.n_zik.android.app.navigation.dock.floatingDockGeometry
import app.n_zik.android.app.navigation.graph.AppNavigation
import app.n_zik.android.app.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.app.navigation.nav.GlassNavigationPlayerGap
import app.n_zik.android.feature.player.components.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.feature.player.components.miniplayer.MINI_PLAYER_TOP_GAP
import app.n_zik.android.feature.player.components.miniplayer.TOP_NAV_BAR_HEIGHT
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerSideInset
import app.n_zik.android.feature.player.components.miniplayer.miniPlayerTopInset
import app.n_zik.android.feature.player.components.sheet.CustomBottomSheet
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.feature.settings.components.appearance.preview.capture.CaptureGallery
import app.n_zik.android.feature.settings.components.appearance.preview.capture.ThemePreviewProgressDialog
import app.n_zik.android.feature.settings.components.appearance.preview.capture.ThemePreviewProgressNotification
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.GalleryActions
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewAppearance
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewAssets
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewInsetFrame
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewViewport
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.rememberThemePreviewProgressAppearance
import app.n_zik.android.design.theme.ProvideAppearanceAnimationClock
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.feature.home.screen.header.HomeTopMiniPlayerAnchorState
import app.n_zik.android.feature.home.screen.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.design.state.persist.LocalPersistMap
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.player.screen.miniplayer.MiniPlayer
import app.n_zik.android.feature.player.screen.scene.Player
import app.n_zik.android.feature.player.components.sheet.collapsedAnchor
import app.n_zik.android.feature.player.components.sheet.expandedAnchor
import app.n_zik.android.feature.player.components.sheet.rememberPlayerSheetState
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.playback.controls.LocalPlaybackPositionClock
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.playback.controls.rememberPlaybackPositionClock

open class ThemePreviewActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer
    private var progressNotification: ThemePreviewProgressNotification? = null

    /** Only the debug manifest exposes the automated catalog capture activity. */
    protected open val automation = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.createConfigurationContext(
            ThemePreviewViewport.configuration(newBase.resources.configuration),
        ))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }
        val submissionCapture = intent.getBooleanExtra(SubmissionCapture, false)
        progressNotification = ThemePreviewProgressNotification(this)
        val document = intent.getStringExtra(Document)
            ?: if (automation) {
                if (intent.getBooleanExtra("useDefaultTheme", false)) defaultThemeAppearanceDocument()
                else intent.getStringExtra(EncodedDocument)?.let { String(Base64.decode(it, Base64.DEFAULT), Charsets.UTF_8) }
            } else null
        val insetFrame = ThemePreviewInsetFrame(this)
        val composeView = ComposeView(this)
        insetFrame.addView(composeView, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        setContentView(insetFrame)
        composeView.setContent {
            val progressAppearance = rememberThemePreviewProgressAppearance()
            CompositionLocalProvider(LocalAppearance provides progressAppearance) {
                var ready by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                var failed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                var attempt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                var preparationCancelled by remember { mutableStateOf(false) }
                val preparationJob = remember { java.util.concurrent.atomic.AtomicReference<Job?>() }
                val cancelPreparation by rememberUpdatedState {
                    preparationJob.getAndSet(null)?.cancel()
                    progressNotification?.cancel()
                    if (submissionCapture) {
                        setResult(RESULT_CANCELED)
                        finish()
                    } else {
                        preparationCancelled = true
                    }
                }
                LaunchedEffect(attempt) {
                    failed = false
                    preparationCancelled = false
                    val job = currentCoroutineContext().job
                    preparationJob.set(job)
                    progressNotification?.start { cancelPreparation() }
                    try {
                        ThemePreviewAssets.prepare(applicationContext)
                        currentCoroutineContext().ensureActive()
                        ThemePreviewDemo.useAssets(applicationContext)
                        player = ExoPlayer.Builder(this@ThemePreviewActivity).build().apply {
                            volume = 0f
                            setMediaItems(ThemePreviewDemo.mediaItems, 0, ThemePreviewDemo.positionMs)
                            prepare()
                        }
                        ready = true
                        if (!automation && !submissionCapture) progressNotification?.cancel()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("ThemePreview").w(error, "Could not load demo assets")
                        progressNotification?.cancel()
                        failed = true
                    } finally {
                        preparationJob.compareAndSet(job, null)
                    }
                }
                if (ready) {
                    CaptureGallery(document, player, automation || submissionCapture, window, filesDir, insetFrame,
                        progressNotification = progressNotification,
                        onCancel = if (submissionCapture) ({ setResult(RESULT_CANCELED); finish() }) else null,
                        onCaptured = if (submissionCapture) { files ->
                            setResult(RESULT_OK, Intent().putStringArrayListExtra(CapturedFiles, ArrayList(files.map(File::getAbsolutePath))))
                            finish()
                        } else null)
                } else if (preparationCancelled) {
                    GalleryActions(emptyMap(), null, onGenerate = { attempt++ }, onReplace = { _, _ -> })
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (failed) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BasicText(stringResource(R.string.theme_store_catalog_unavailable))
                                ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_retry), { attempt++ })))
                            }
                        } else {
                            ThemePreviewProgressDialog(onCancel = cancelPreparation)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        progressNotification?.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    companion object {
        private const val Document = "themeDocument"
        private const val EncodedDocument = "themeDocumentBase64"
        private const val SubmissionCapture = "submissionCapture"
        internal const val CapturedFiles = "capturedFiles"

        fun submissionIntent(context: Context, document: String): Intent =
            intent(context, document).putExtra(SubmissionCapture, true)

        fun intent(context: Context, document: String? = null): Intent =
            Intent(context, ThemePreviewActivity::class.java).putExtra(Document, document)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PreviewPage(session: ThemePreviewSession, theme: ThemePreviewAppearance) {
    val nav = rememberNavController()
    val host = remember { GlassMenuHostState() }
    val lyrics = remember { mutableStateOf(session.scene == ThemePreviewScene.LYRICS) }
    val visualizer = remember { mutableStateOf(false) }
    val pending = remember { mutableStateOf(if (session.scene == ThemePreviewScene.QUEUE) PendingMiniPlayerAction.Queue else null) }
    val persistMap = remember { hashMapOf<String, Any?>() }
    val menu = remember { MenuState() }
    val fullPlayer = session.scene in setOf(
        ThemePreviewScene.PLAYER, ThemePreviewScene.PLAYER_PLAYING, ThemePreviewScene.QUEUE, ThemePreviewScene.LYRICS,
        ThemePreviewScene.MENU, ThemePreviewScene.DIALOG,
    )
    // Full-player scenes skip AppNavigation, which normally supplies this artwork tint.
    val artworkColor = if (fullPlayer) {
        rememberGlassArtworkDisplayColors(session.player, theme.glass.enabled, theme.appearance.colorPalette.isDark)?.dominant
    } else null
    val navPosition = (theme.preferences[navigationBarPositionKey] as? String)?.let { position ->
        NavigationBarPosition.entries.firstOrNull { it.name == position }
    } ?: NavigationBarPosition.BottomFloating

    val topPlayer = theme.preferences[playerPositionKey] == PlayerPosition.Top.name
    val dockState = remember { FloatingDockState() }
    val dockProgress = remember { mutableStateOf(0f) }
    val currentEntry by nav.currentBackStackEntryAsState()
    val hasTabs = !fullPlayer && dockState.hasDock(currentEntry?.id)
    val topDock = navPosition == NavigationBarPosition.Top
    val classicDock = navPosition == NavigationBarPosition.Bottom || topDock
    val dock = FloatingDockEnvironment(
        dockState, currentEntry?.id, navPosition.isHorizontal, dockProgress, !topPlayer,
        classic = classicDock,
        floating = navPosition.isFloating,
        attachedMini = dockHasAttachedMini(true, navPosition, if (topPlayer) PlayerPosition.Top else PlayerPosition.Bottom),
    )
    val glassNav = theme.glass.usesGlassMaterial(GlassArea.Nav)
    val navBottomPadding = Dimensions.navBarBottomPadding(navPosition.isFloating)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val miniHeight = Dimensions.collapsedPlayer
        val safeInsets = WindowInsets.safeDrawing
        val safePadding = safeInsets.asPaddingValues()
        val topNavHeight = if (glassNav) GlassNavigationBarHeight else TOP_NAV_BAR_HEIGHT
        val safeWidth = maxWidth - with(density) {
            (safeInsets.getLeft(this, androidx.compose.ui.unit.LayoutDirection.Ltr) +
                safeInsets.getRight(this, androidx.compose.ui.unit.LayoutDirection.Ltr)).toDp()
        }
        val dockGeometry = if (classicDock) {
            classicDockGeometry(
                safeWidth.value,
                (if (topDock) topNavHeight else if (glassNav) GlassNavigationBarHeight else Dimensions.navigationBarHeight - 10.dp).value,
                FloatingDockDimensions.expandedMiniHeight,
                dock.hasAttachedMini, 0f,
                expandedGap = if (glassNav) GlassNavigationPlayerGap.value else FloatingDockDimensions.componentGap,
            )
        } else {
            floatingDockGeometry(safeWidth.value, FloatingDockDimensions.expandedHeight,
                FloatingDockDimensions.expandedMiniHeight, dock.hasBottomMini, 0f, hasSearch = false)
        }
        val bottomPadding = when {
            topPlayer -> 5.dp
            navPosition.isBottomType -> navBottomPadding + if (hasTabs) dockGeometry.miniBottomOffset.dp else 0.dp
            else -> navBottomPadding + 5.dp
        }
        val sheet = rememberPlayerSheetState(0.dp, maxHeight, miniHeight + safePadding.calculateBottomPadding(),
            if (fullPlayer) expandedAnchor else collapsedAnchor)
        val windowInsets = safeInsets.add(WindowInsets(
            top = if (!fullPlayer && topPlayer) miniHeight else 0.dp,
            bottom = if (!fullPlayer && !topPlayer) miniHeight else 0.dp,
        ))
        val topInset = miniPlayerTopInset(
            statusBarTop = safePadding.calculateTopPadding(),
            barsHidden = false,
            hasTopNavBar = hasTabs && navPosition == NavigationBarPosition.Top,
            headerHeight = if (navPosition.isHorizontal) APP_HEADER_HEIGHT else 0.dp,
            topNavBarHeight = topNavHeight,
            gap = if (navPosition.isHorizontal) MINI_PLAYER_TOP_GAP else 0.dp,
        )
        val baseTopInset = rememberUpdatedState<(() -> Dp)?>(if (topPlayer) ({ topInset }) else null)
        val topGap = rememberUpdatedState(if (navPosition.isHorizontal) MINI_PLAYER_TOP_GAP else 0.dp)
        val retainTopMiniBelowNavigation = topDock && hasTabs
        val miniBeforeHeader = rememberUpdatedState<Dp?>(dockGeometry.miniHeight.dp.takeIf { retainTopMiniBelowNavigation })
        val homeAnchor = remember { HomeTopMiniPlayerAnchorState(baseTopInset, topGap, miniBeforeHeader) }
        val homePlacement by remember(homeAnchor) { derivedStateOf { homeAnchor.placementKey() } }
        val sideHomeGap = if (navPosition.isHorizontal) 0.dp else MINI_PLAYER_TOP_GAP
        val homeMiniTopInset = remember(homeAnchor, homePlacement, sideHomeGap) {
            homeAnchor.miniTopInsetProvider(sideHomeGap)
        }
        val isHome = currentEntry?.destination?.route?.startsWith(NavRoutes.home.name) == true
        val topPadding: (() -> Dp)? = if (topPlayer) ({
            if (isHome && !retainTopMiniBelowNavigation) homeMiniTopInset() ?: topInset else topInset
        }) else null

        CompositionLocalProvider(
            LocalAppearance provides theme.appearance,
            LocalThemePreview provides session,
            LocalGlassPreviewSettings provides theme.glass,
            LocalGlassMenuHost provides host,
            LocalGlassArtworkColor provides artworkColor,
            LocalHomeTopMiniPlayerAnchor provides homeAnchor,
            app.n_zik.android.app.navigation.dock.LocalFloatingDock provides dock,
            LocalGlassPlayerOverlayActive provides fullPlayer,
            LocalPlayerAwareWindowInsets provides windowInsets,
            LocalPlayerSheetState provides sheet,
            LocalIsShowingLyrics provides lyrics,
            LocalIsShowingVisualizer provides visualizer,
            LocalPendingMiniPlayerAction provides pending,
            LocalPersistMap provides persistMap,
            LocalMenuState provides menu,
        ) {
            GlassRippleProvider {
                GlassSceneContent(host, enabled = theme.glass.enabled, modifier = Modifier.appearanceBackground()) {
                    if (!fullPlayer) {
                            AppNavigation(
                                navController = nav,
                                openTabFromShortcut = when (session.scene) {
                                    ThemePreviewScene.HOME -> HomeScreenTabs.QuickPics.index
                                    ThemePreviewScene.NAVIGATION -> HomeScreenTabs.Songs.index
                                    else -> -1
                                },
                                hasTopNavBarVisible = navPosition == NavigationBarPosition.Top,
                                hasSideNavBarVisible = !navPosition.isHorizontal,
                                hasPageNavBar = hasTabs,
                            )
                            LaunchedEffect(session.scene) {
                                when {
                                    session.scene.searchTab != null -> nav.navigate("${NavRoutes.searchResults.name}/${Uri.encode(ThemePreviewDemo.searchQuery)}")
                                    session.scene == ThemePreviewScene.ALBUM -> nav.navigate("${NavRoutes.album.name}/${ThemePreviewDemo.firstAlbumId}")
                                    session.scene == ThemePreviewScene.ARTIST -> nav.navigate("${NavRoutes.artist.name}/${session.artistId}")
                                    session.scene == ThemePreviewScene.PLAYLIST -> nav.navigate("${NavRoutes.playlist.name}/${ThemePreviewDemo.firstAlbumId}-collection-4")
                                    session.scene == ThemePreviewScene.LOCAL_PLAYLIST -> nav.navigate("${NavRoutes.localPlaylist.name}/1")
                                }
                            }
                    }
                    val layoutDirection = LocalLayoutDirection.current
                    val leftRail = navPosition == NavigationBarPosition.Left
                    val rightRail = navPosition == NavigationBarPosition.Right
                    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                    val positionClock = session.player.rememberPlaybackPositionClock()
                    CompositionLocalProvider(LocalPlaybackPositionClock provides positionClock) {
                        ProvideAppearanceAnimationClock {
                            CustomBottomSheet(
                                state = sheet,
                                modifier = Modifier.fillMaxWidth(),
                                bottomPadding = { bottomPadding },
                                topPadding = topPadding,
                                placementKey = listOf(currentEntry?.id, topPlayer, navPosition, hasTabs, topInset,
                                    homePlacement.takeIf { isHome && topPlayer && !retainTopMiniBelowNavigation }),
                                collapsedStartInset = miniPlayerSideInset(
                                    railWidth = if (if (rtl) rightRail else leftRail) Dimensions.navigationRailWidth else 0.dp,
                                    safeInset = safePadding.calculateStartPadding(layoutDirection),
                                ),
                                collapsedEndInset = miniPlayerSideInset(
                                    railWidth = if (if (rtl) leftRail else rightRail) Dimensions.navigationRailWidth else 0.dp,
                                    safeInset = safePadding.calculateEndPadding(layoutDirection),
                                ),
                                collapsedContentHeight = miniHeight,
                                collapsedHeightProvider = { dockGeometry.miniHeight.dp },
                                disableDismiss = true,
                                collapsedContent = { MiniPlayer(showPlayer = {}, hidePlayer = {}, navController = nav) },
                            ) {
                                if (fullPlayer) Player(nav, onDismiss = {})
                            }
                        }
                    }
                    when (session.scene) {
                        ThemePreviewScene.MENU -> ThemePreviewSongMenu(nav)
                        ThemePreviewScene.DIALOG -> ConfirmationDialog(
                            title = stringResource(R.string.common_action_confirm),
                            text = stringResource(R.string.player_queue_clear_confirmation),
                            confirmText = stringResource(R.string.common_action_clear),
                            onDismiss = {},
                            onConfirm = {},
                        )
                        else -> Unit
                    }
                }
                GlassDialogOverlayHost(host)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ThemePreviewSongMenu(nav: NavController) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val menu = SongItemMenu(nav, ThemePreviewDemo.queue.first())
    SharedGlassMenuSheet(
        showSheet = true,
        onDismissRequest = {},
        sheetState = state,
        partiallyExpanded = true,
    ) {
        menu.MenuComponent()
    }
}
