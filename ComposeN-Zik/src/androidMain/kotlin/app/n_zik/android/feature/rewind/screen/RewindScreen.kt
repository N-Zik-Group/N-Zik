package app.n_zik.android.feature.rewind.screen

import java.io.File
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.LocalGlassImageDecorationsEnabled
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.feature.rewind.screen.slides.RewindActionFeedback
import app.n_zik.android.feature.rewind.screen.slides.RewindColors
import app.n_zik.android.feature.rewind.screen.slides.rewindActionShape
import app.n_zik.android.feature.rewind.screen.slides.rewindColors
import app.n_zik.android.feature.rewind.data.GenerateMode
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.generateRewindPlaylist
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.feature.rewind.screen.audio.RewindBgmVolumeSlider
import app.n_zik.android.feature.rewind.screen.audio.rememberRewindDeckAudio
import app.n_zik.android.feature.rewind.screen.data.RewindPeriod
import app.n_zik.android.feature.rewind.screen.data.emptyRewindData
import app.n_zik.android.feature.rewind.screen.deck.MinimumOpeningRevealMs
import app.n_zik.android.feature.rewind.screen.deck.RewindDeckPager
import app.n_zik.android.feature.rewind.screen.deck.RewindDeckViewModel
import app.n_zik.android.feature.rewind.screen.deck.RewindLoadingScreen
import app.n_zik.android.feature.rewind.screen.share.captureRewindDeckPages
import app.n_zik.android.feature.rewind.screen.share.captureRewindScreenshot
import app.n_zik.android.feature.rewind.screen.share.exportRewindPagesToFolder
import app.n_zik.android.feature.rewind.screen.share.shareRewindSlide
import app.n_zik.android.feature.rewind.screen.share.withRewindCaptures

internal const val RewindDeckPageCount = 16

/**
 * Screenshot capture mode, flipped by the share flow around the bitmap capture. While true the
 * slide shells render their solid-color fallback instead of the animated HypnoticCanvas
 * RuntimeShader background: view.draw() replays the tree on a software canvas, where a
 * RuntimeShader cannot be drawn at all (IllegalArgumentException: Software rendering doesn't
 * support RuntimeShader). Snapshot state (like rewindColors) so the capture coroutine can set
 * it without a composable context.
 */
internal val rewindCaptureMode = mutableStateOf(false)

/**
 * Bar-padding hold for the 16-image export capture. The capture flow hides the system bars so
 * the frames stay clean (no clock, battery icons or nav buttons), which would normally collapse
 * the deck's `statusBarsPadding()` / `navigationBarsPadding()` to zero; while this is true the
 * slide shells pin the ignoring-visibility bar insets instead, so each captured image keeps
 * exactly the same top/bottom padding as the live deck. Must be false outside a capture: a
 * stuck-true state would make the live deck pad with hidden-bar insets.
 */
internal val rewindShareCaptureActive = mutableStateOf(false)

/** One policy covers ordinary Coil artwork and directly framed playlist mosaics in every deck page. */
@Composable
internal fun rewindImageDecorationPolicy(): androidx.compose.runtime.ProvidedValue<Boolean> =
    LocalGlassImageDecorationsEnabled provides
        !(rewindCaptureMode.value || rewindShareCaptureActive.value)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RewindScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit = {},
    rewindYear: Int? = null,
    rewindMonth: Int? = null,
    rewindScope: String? = null
) {
    // Period resolution from the route parameters: the explicit scope wins, then the
    // year+month pair, then the year alone; nothing (or an unknown scope) opens the
//
    // all-time deck. Smart casts only - no !! anywhere (spec GH-275, patch "global period").
    val period: RewindPeriod = remember(rewindScope, rewindYear, rewindMonth) {
        when {
            rewindScope == "global" -> RewindPeriod.Global
            rewindYear != null && rewindMonth != null -> RewindPeriod.Month(rewindYear, rewindMonth)
            rewindYear != null -> RewindPeriod.Year(rewindYear)
            else -> RewindPeriod.Global
        }
    }
    // Regeneration callbacks of the finale (spec 2): a Month/Year deck regenerates its
    // own playlist (delete-then-recreate - the click means "recompute now", and it also
//
    // covers the current month, which no auto playlist exists for before the next 1st);
    // the Global deck regenerates the unique all-time snapshot. Each returns the number
//
    // of songs written so the pill can show its 2 s confirmation only on a real write.
//
    val (regeneratePlaylist, regenerateAlltime) = remember(period) {
        val forName: (String) -> (suspend () -> Int)? = { name ->
            val window = RewindPlaylists.windowFor(name)
            if (window != null) {
                { generateRewindPlaylist(name, window.first, window.second, GenerateMode.Regenerate) }
            } else {
                null
            }
        }
        when (period) {
            is RewindPeriod.Month -> forName(RewindPlaylists.monthlyName(period.year, period.month)) to null
            is RewindPeriod.Year -> forName(RewindPlaylists.yearlyName(period.year)) to null
            else -> null to forName(RewindPlaylists.ALLTIME_NAME)
        }
    }
    val viewModel: RewindDeckViewModel = viewModel(factory = RewindDeckViewModel)
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    var openingDone by remember(period) { mutableStateOf(false) }
    var shareMode by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val rootView = LocalView.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { RewindDeckPageCount })
    val palette = colorPalette()

    // The deck is a full-screen pager that swallows the system edge-swipe, and the app-wide
    // "back goes home" preference would pop past the rewind home: any back event while the
//
    // deck is on screen pops exactly one level, landing on the rewind home.
    BackHandler { navController.popBackStack() }

    // SAF folder picker for the deck export (same flow as the cached-song export): the user
    // chooses where the 16 images land, then the deck plays itself and each settled page is
//
    // written into the folder. The system share sheet cannot carry a full deck of images
    // through third-party apps, so the deck is exported to a folder instead.
    val exportFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { folderUri ->
        folderUri ?: return@rememberLauncherForActivityResult
        val data = uiState.data ?: emptyRewindData(period)
        scope.launch {
            shareMode = true
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    folderUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure { error ->
                // A failed persist used to be swallowed silently; the folder may still be
                // writable for this run, so only the persistence is lost (patch "folder
//
                // export has no partial-failure handling")
                Timber.tag("RewindShare").e(error, "Failed to persist the export folder permission")
            }
            // Two frames so the shareMode recomposition lands before the deck plays itself.
            withFrameNanos { }
            withFrameNanos { }
            // The deck plays itself: one PixelCopy per page, each after its settle. The
            // display framebuffer carries the GPU-rendered shader backgrounds, which a
//
            // software canvas could never replay.
            val written = withRewindCaptures {
                val deckPages = captureRewindDeckPages(
                    view = rootView,
                    pagerState = pagerState,
                    period = period,
                    pageCount = RewindDeckPageCount
                )
                if (deckPages != null) {
                    exportRewindPagesToFolder(context, folderUri, deckPages)
                } else {
                    // Last resort: software-replay only the final slide, exported to the same
                    // folder. The Bitmap canvas cannot draw a RuntimeShader, so the deck
//
                    // switches to its solid fallback backgrounds for the capture, then restores.
                    val fallbackFile = captureFinaleSlide(context, rootView, pagerState, period)
                    if (fallbackFile != null) {
                        exportRewindPagesToFolder(context, folderUri, listOf(fallbackFile))
                    } else {
                        0
                    }
                }
            }
            shareMode = false
            if (written == RewindDeckPageCount) {
                // N-Zik toaster: app-styled confirmation instead of a raw system toast.
                Toaster.done()
            } else if (written > 0) {
                // Partial export: the user gets the pages that landed, told how many
                Toaster.e(R.string.rewind_error_export_partial, written, RewindDeckPageCount)
            } else {
                Toaster.e(R.string.rewind_error_export)
            }
        }
    }

    // Publish the themed palette; the slides read it from the rewindColors snapshot state,
    // which is readable from any context (composable calls, Canvas, remember, defaults).
    LaunchedEffect(palette) {
        rewindColors.value = RewindColors.fromPalette(palette)
    }

    // Load for the requested period; the VM cancels the previous load on a period change.
    LaunchedEffect(period) {
        viewModel.load(period)
    }

    // The scripted opening floor: the deck never reveals before MinimumOpeningRevealMs even
    // when the data is ready early (the loader's lockup needs its full run).
    LaunchedEffect(period) {
        val startedAt = SystemClock.elapsedRealtime()
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val remaining = (MinimumOpeningRevealMs - elapsed).coerceAtLeast(0L)
        if (remaining > 0L) delay(remaining)
        openingDone = true
    }

    val deckAudio = rememberRewindDeckAudio(uiState.data, period, pagerState)

    // Skip slide sharing during a deck export so captures do not compete.
    val onShareSlide: (() -> Unit)? = if (shareMode) {
        null
    } else {
        {
            scope.launch {
                shareRewindSlide(context, rootView, period, pagerState.currentPage)
            }
        }
    }

    val isLoading = uiState.isLoading || !openingDone
    val data = uiState.data ?: emptyRewindData(period)
    val username = uiState.username

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rewindColors.value.ink)
    ) {
        if (isLoading) {
            RewindLoadingScreen(
                periodLabel = period.label(),
                isMonthly = period is RewindPeriod.Month,
                data = uiState.data
            )
        } else {
            RewindDeckPager(
                pagerState = pagerState,
                scope = scope,
                period = period,
                data = data,
                username = username,
                faceAvatar = uiState.faceAvatar,
                shareMode = shareMode,
                onShareSlide = onShareSlide,
                regeneratePlaylist = regeneratePlaylist,
                regenerateAlltime = regenerateAlltime,
                onExportDeck = {
                    if (!shareMode) {
                        // Start the deck capture after the user picks a folder.
                        exportFolderLauncher.launch(null)
                    }
                },
            )
        }

        // The mini player is drawn as on every screen; AppNavigation wraps it in a jelly-spring
        // slide-down + fade while the deck is on screen (same animation as the header hide).
//
        // Hidden during any capture: it is inside the root view that PixelCopy / the software
        // replay copy, and would otherwise appear in every exported or shared frame
//
        // (patch "mini-player rendered inside the exported frames").
        if (!shareMode && !rewindShareCaptureActive.value && !rewindCaptureMode.value) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            ) {
                miniPlayer()
            }
        }

        // Hide live audio controls so they stay out of any captured slide.
        if (
            deckAudio.available &&
            !shareMode &&
            !rewindShareCaptureActive.value &&
            !rewindCaptureMode.value
        ) {
            // Volume 0 counts as off: it cuts the audio (player volume 0) and the toggle
            // shows the same "off" state as a disabled background
            val bgmOff = !deckAudio.enabled || deckAudio.volume <= 0
            var bgmSliderVisible by remember { mutableStateOf(false) }
            // Keep the slider's revealed state while the chrome animates out.
            val bgmChromeSettled = !pagerState.isScrollInProgress
            AnimatedVisibility(
                visible = bgmChromeSettled,
                enter = scaleIn(
                    initialScale = 0.5f,
                    // Spring with a light overshoot: a smooth transition that still reads as a pop
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
                ) + fadeIn(tween(200, easing = LinearOutSlowInEasing)),
                exit = scaleOut(
                    targetScale = 0.8f,
                    animationSpec = tween(160, easing = FastOutLinearInEasing)
                ) + fadeOut(tween(160, easing = FastOutLinearInEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 44.dp, end = 60.dp)
            ) {
                val actionShape = rewindActionShape(RoundedCornerShape(14.dp))
                RewindActionFeedback(actionShape) { feedback, source ->
                    Box(
                        modifier = Modifier.then(feedback)
                            .size(40.dp)
                            .clip(actionShape)
                            .iconBadgeBackground(rewindColors.value.cream.copy(alpha = 0.12f), actionShape)
                            .combinedClickable(
                                interactionSource = source,
                                indication = if (source == null) androidx.compose.foundation.LocalIndication.current else null,
                                onClick = {
                                    DataStoreUtils.saveBoolean(
                                        context,
                                        DataStoreUtils.KEY_REWIND_BGM_ENABLED,
                                        !deckAudio.enabled
                                    )
                                },
                                onLongClick = { bgmSliderVisible = !bgmSliderVisible }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.volume_up),
                            contentDescription = stringResource(R.string.rewind_background_music_toggle_accessibility),
                            tint = rewindColors.value.cream.copy(alpha = if (bgmOff) 0.35f else 0.85f),
                            modifier = Modifier.size(24.dp)
                        )
                        if (bgmOff) {
                            // No mute icon ships in the project: a rotated 2 dp bar over the
                            // speaker reads as "off" at a glance
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(2.dp)
                                    .graphicsLayer { rotationZ = -45f }
                                    .background(
                                        rewindColors.value.cream.copy(alpha = 0.85f),
                                        RoundedCornerShape(1.dp)
                                    )
                            )
                        }
                    }
                }
            }
            // The slider reveals below the toggle and expands downward from its row; it
            // depops/repopps with the button on every slide
            AnimatedVisibility(
                visible = bgmChromeSettled && bgmSliderVisible,
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = tween(200, easing = FastOutSlowInEasing)
                ) + fadeIn(tween(200, easing = FastOutSlowInEasing)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(160, easing = FastOutLinearInEasing)
                ) + fadeOut(tween(160, easing = FastOutLinearInEasing)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 92.dp, end = 56.dp)
            ) {
                RewindBgmVolumeSlider(
                    volume = deckAudio.volume.toFloat(),
                    colors = rewindColors.value,
                    onVolumeChange = deckAudio::previewVolume,
                    onVolumeReleased = {
                        DataStoreUtils.saveInt(
                            context,
                            DataStoreUtils.KEY_REWIND_BGM_VOLUME,
                            it
                        )
                    }
                )
            }
        }
    }
}

/**
 * Last-resort single-slide capture for the deck export: the finale, software-replayed with
 * its solid fallback backgrounds. [rewindCaptureMode] is held in a try/finally so a cancelled
 * capture cannot leave the deck stuck in its solid state until process death (patch
 * "rewindCaptureMode not in try/finally").
 *
 * @return the saved PNG, or null when the replay or the compression failed
 */
private suspend fun captureFinaleSlide(
    context: Context,
    view: View,
    pagerState: PagerState,
    period: RewindPeriod
): File? {
    if (pagerState.currentPage != RewindDeckPageCount - 1) {
        // The capture may have failed mid-deck: come back to the finale
        // (fresh reveal, then wait for its footer to settle)
        pagerState.scrollToPage(RewindDeckPageCount - 1)
        withFrameNanos { }
        delay(1_700)
        withFrameNanos { }
        withFrameNanos { }
    }
    try {
        rewindCaptureMode.value = true
        withFrameNanos { }
        withFrameNanos { }
        return captureRewindScreenshot(context, view, period, RewindDeckPageCount - 1)
    } finally {
        rewindCaptureMode.value = false
    }
}
