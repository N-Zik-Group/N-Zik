package app.n_zik.android.feature.settings.components.appearance.preview

import java.io.File
import java.util.concurrent.atomic.AtomicReference
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.NavController
import androidx.navigation.NavHostController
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
import app.n_zik.android.app.navigation.dock.LocalFloatingDock
import app.n_zik.android.app.navigation.graph.AppNavigation
import app.n_zik.android.app.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.components.settings.appearance.preview.archive.automatedStockPreviewDocument
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewAssets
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
import app.n_zik.android.design.glass.policy.LocalGlassArtworkColor
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.state.persist.LocalPersistMap
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.feature.home.screen.header.LocalHomeTopMiniPlayerAnchor
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.feature.player.components.miniplayer.TOP_NAV_BAR_HEIGHT
import app.n_zik.android.feature.player.components.sheet.collapsedAnchor
import app.n_zik.android.feature.player.components.sheet.expandedAnchor
import app.n_zik.android.feature.player.components.sheet.rememberPlayerSheetState
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.settings.components.appearance.preview.capture.CaptureGallery
import app.n_zik.android.feature.settings.components.appearance.preview.capture.ThemePreviewProgressDialog
import app.n_zik.android.feature.settings.components.appearance.preview.capture.ThemePreviewProgressNotification
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.GalleryActions
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewInsetFrame
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewViewport
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.rememberThemePreviewProgressAppearance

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
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }
        val submissionCapture = intent.getBooleanExtra(SubmissionCapture, false)
        progressNotification = ThemePreviewProgressNotification(this)
        val document = previewDocument()
        val insetFrame = ThemePreviewInsetFrame(this)
        val composeView = ComposeView(this)
        insetFrame.addView(composeView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        setContentView(insetFrame)
        composeView.setContent {
            val progressAppearance = rememberThemePreviewProgressAppearance()
            CompositionLocalProvider(LocalAppearance provides progressAppearance) {
                PreviewPreparation(document, submissionCapture, insetFrame)
            }
        }
    }

    private fun previewDocument(): String? {
        return intent.getStringExtra(Document)
            ?: if (automation) {
                if (intent.getBooleanExtra("useDefaultTheme", false)) automatedStockPreviewDocument()
                else intent.getStringExtra(EncodedDocument)?.let { String(Base64.decode(it, Base64.DEFAULT), Charsets.UTF_8) }
            } else null
    }

    private fun cancelSubmission() {
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun completeSubmission(files: List<File>) {
        setResult(RESULT_OK, Intent().putStringArrayListExtra(CapturedFiles, ArrayList(files.map(File::getAbsolutePath))))
        finish()
    }

    private suspend fun preparePlayer() {
        ThemePreviewAssets.prepare(applicationContext)
        currentCoroutineContext().ensureActive()
        ThemePreviewDemo.useAssets(applicationContext)
        player = ExoPlayer.Builder(this).build().apply {
            volume = 0f
            setMediaItems(ThemePreviewDemo.mediaItems, 0, ThemePreviewDemo.positionMs)
            prepare()
        }
    }

    @Composable
    private fun PreviewPreparationStatus(failed: Boolean, onRetry: () -> Unit, onCancel: () -> Unit) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (failed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(stringResource(R.string.theme_store_catalog_unavailable))
                    ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_retry), onRetry)))
                }
            } else {
                ThemePreviewProgressDialog(onCancel = onCancel)
            }
        }
    }

    @Composable
    private fun PreviewPreparation(document: String?, submissionCapture: Boolean, insetFrame: ThemePreviewInsetFrame) {
        var ready by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var preparationCancelled by remember { mutableStateOf(false) }
        val preparationJob = remember { AtomicReference<Job?>() }
        val cancelPreparation by rememberUpdatedState {
            preparationJob.getAndSet(null)?.cancel()
            progressNotification?.cancel()
            if (submissionCapture) {
                cancelSubmission()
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
                preparePlayer()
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
            CaptureGallery(
                document, player, automation || submissionCapture, window, filesDir, insetFrame,
                progressNotification = progressNotification,
                onCancel = if (submissionCapture) ::cancelSubmission else null,
                onCaptured = if (submissionCapture) ::completeSubmission else null,
            )
        } else if (preparationCancelled) {
            GalleryActions(emptyMap(), null, onGenerate = { attempt++ }, onReplace = { _, _ -> })
        } else {
            PreviewPreparationStatus(failed, onRetry = { attempt++ }, onCancel = cancelPreparation)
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
@AndroidOptIn(UnstableApi::class)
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
    val previewDock = rememberPreviewDock(theme, nav, fullPlayer)
    val (navPosition, topPlayer, hasTabs, dock) = previewDock
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val miniHeight = Dimensions.collapsedPlayer
        val safeInsets = WindowInsets.safeDrawing
        val safePadding = safeInsets.asPaddingValues()
        val topNavHeight = if (previewDock.glassNav) GlassNavigationBarHeight else TOP_NAV_BAR_HEIGHT
        val safeWidth = maxWidth - with(density) {
            (safeInsets.getLeft(this, LayoutDirection.Ltr) +
                safeInsets.getRight(this, LayoutDirection.Ltr)).toDp()
        }
        val dockGeometry = previewDockGeometry(previewDock, safeWidth, topNavHeight)
        val bottomPadding = previewDock.bottomPadding(dockGeometry)
        val sheet = rememberPlayerSheetState(0.dp, maxHeight, miniHeight + safePadding.calculateBottomPadding(),
            if (fullPlayer) expandedAnchor else collapsedAnchor)
        val windowInsets = safeInsets.withPreviewPlayer(fullPlayer, topPlayer, miniHeight)
        val anchor = rememberPreviewTopAnchor(previewDock, safePadding, topNavHeight, dockGeometry)

        CompositionLocalProvider(
            LocalAppearance provides theme.appearance,
            LocalThemePreview provides session,
            LocalGlassPreviewSettings provides theme.glass,
            LocalGlassMenuHost provides host,
            LocalGlassArtworkColor provides artworkColor,
            LocalHomeTopMiniPlayerAnchor provides anchor.homeAnchor,
            LocalFloatingDock provides dock,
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
                        PreviewNavigation(nav, session, navPosition, hasTabs)
                    }
                    PreviewPlayerSheet(
                        nav, session, navPosition, fullPlayer, sheet, bottomPadding,
                        anchor, safePadding, miniHeight, dockGeometry,
                    )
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
@AndroidOptIn(UnstableApi::class)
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@AndroidOptIn(UnstableApi::class)
@Composable
private fun PreviewNavigation(
    nav: NavHostController,
    session: ThemePreviewSession,
    navPosition: NavigationBarPosition,
    hasTabs: Boolean,
) {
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

private fun WindowInsets.withPreviewPlayer(fullPlayer: Boolean, topPlayer: Boolean, miniHeight: Dp): WindowInsets =
    add(WindowInsets(
        top = if (!fullPlayer && topPlayer) miniHeight else 0.dp,
        bottom = if (!fullPlayer && !topPlayer) miniHeight else 0.dp,
    ))
