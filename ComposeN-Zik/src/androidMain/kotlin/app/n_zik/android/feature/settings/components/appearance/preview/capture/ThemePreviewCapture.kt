package app.n_zik.android.feature.settings.components.appearance.preview.capture

import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import android.view.PixelCopy
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import app.n_zik.android.feature.settings.components.appearance.preview.PreviewPage
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.GalleryActions
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewCaptureWindow
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewInsetFrame
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewViewport
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.rememberThemePreviewAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewFollowsSystem
import app.n_zik.android.design.layout.InterfaceLayoutDirection
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.searchResultScreenTabIndexKey
import app.n_zik.android.data.settings.transitionEffectKey

internal data class CaptureFrame(
    val scene: ThemePreviewScene,
    val glass: Boolean,
    val palette: ColorPaletteMode?,
) {
    val name: String get() = buildString {
        append(scene.fileName)
        when (palette) {
            ColorPaletteMode.Light -> append("-light")
            ColorPaletteMode.Dark -> append("-dark")
            else -> Unit
        }
        append(if (glass) "-glass" else "-normal")
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class, ExperimentalComposeUiApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun CaptureGallery(
    document: String?, player: ExoPlayer, automation: Boolean, window: Window, filesDir: File,
    insetFrame: ThemePreviewInsetFrame,
    progressNotification: ThemePreviewProgressNotification? = null,
    onCancel: (() -> Unit)? = null,
    onCaptured: ((List<File>) -> Unit)? = null,
) {
    val host = LocalContext.current
    val intent = (host as? ComponentActivity)?.intent
    val requestedScenes = if (automation) {
        intent?.getStringExtra("scene")?.split(',')?.mapNotNull { requested ->
            ThemePreviewScene.entries.firstOrNull { it.fileName == requested }
        }?.distinct().orEmpty()
    } else emptyList()
    val inspectOnly = requestedScenes.size == 1 && intent?.getBooleanExtra("inspectOnly", false) == true
    val playbackOnly = automation && intent?.getBooleanExtra("playbackOnly", false) == true
    val followsSystem = remember(document) { themePreviewFollowsSystem(document) }
    val scenes = requestedScenes.ifEmpty {
        ThemePreviewScene.entries.filter { !playbackOnly || it.playing }
    }
    val normal = rememberThemePreviewAppearance(document, false)
    val glass = rememberThemePreviewAppearance(document, true)
    val frames = remember(scenes, followsSystem, requestedScenes) {
        val palettes = if (followsSystem && requestedScenes.isEmpty()) {
            listOf(ColorPaletteMode.Light, ColorPaletteMode.Dark)
        } else listOf(null)
        palettes.flatMap { palette ->
            scenes.flatMap { scene ->
                listOf(CaptureFrame(scene, false, palette), CaptureFrame(scene, true, palette))
            }
        }
    }
    val staging = remember { mutableMapOf<CaptureFrame, File>() }
    var gallery by remember { mutableStateOf<Map<CaptureFrame, File>>(emptyMap()) }
    var frameIndex by remember { mutableStateOf(if (automation) 0 else -1) }
    var completedImages by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf<CaptureFrame?>(null) }
    val frame = frames.getOrNull(frameIndex)
    val captureJob = remember { java.util.concurrent.atomic.AtomicReference<Job?>() }
    val cancelCapture by rememberUpdatedState {
        captureJob.getAndSet(null)?.cancel()
        player.pause()
        progressNotification?.cancel()
        if (onCancel != null) onCancel() else frameIndex = -1
        Unit
    }
    if (frame != null) {
        DisposableEffect(inspectOnly) {
            if (inspectOnly) progressNotification?.cancel()
            else progressNotification?.start { cancelCapture() }
            onDispose { progressNotification?.cancel() }
        }
        if (!inspectOnly) ThemePreviewProgressDialog(completedImages, frames.size, onCancel = cancelCapture)
        DisposableEffect(window, inspectOnly) {
            val alreadyKeptAwake = window.attributes.flags and FLAG_KEEP_SCREEN_ON != 0
            val keepAwake = !inspectOnly && !alreadyKeptAwake
            if (keepAwake) window.addFlags(FLAG_KEEP_SCREEN_ON)
            val backCallback = if (Build.VERSION.SDK_INT >= 33) {
                OnBackInvokedCallback { cancelCapture() }.also {
                    window.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_OVERLAY, it,
                    )
                }
            } else null
            onDispose {
                if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
                    window.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
                }
                if (keepAwake) window.clearFlags(FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    val paletteOverride = frame?.palette
    val visibleTheme = if (frame != null && paletteOverride != null) {
        rememberThemePreviewAppearance(document, frame.glass, paletteOverride)
    } else if (frame?.glass == true) glass else normal
    val dark = if (frame != null) visibleTheme.appearance.colorPalette.isDark else colorPalette().isDark
    val hideStatusBar = frame != null && visibleTheme.preferences[hideStatusBarKey] == true
    val capturing = frame != null
    DisposableEffect(window, capturing) {
        val captureWindow = if (capturing) ThemePreviewCaptureWindow(window).also { it.enter() } else null
        onDispose {
            insetFrame.setCapture(false, false)
            captureWindow?.restore()
        }
    }
    DisposableEffect(insetFrame, capturing, hideStatusBar) {
        insetFrame.setCapture(capturing, hideStatusBar)
        onDispose { }
    }
    LaunchedEffect(window, dark, hideStatusBar) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
            if (hideStatusBar) {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.statusBars())
            } else {
                show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }
    val completionKey = document?.let { Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) }.orEmpty()
    val output = remember {
        File(filesDir, if (onCaptured == null) "theme-preview-output" else "theme-submission-previews/${java.util.UUID.randomUUID()}")
    }

    val working = remember(output) {
        if (onCaptured == null) File(filesDir, "theme-preview-working")
        else File(filesDir, "theme-preview-working-${output.name}")
    }

    BackHandler(frame != null && Build.VERSION.SDK_INT < 33, onBack = cancelCapture)
    if (frame != null) {
        val theme = visibleTheme
        val lifecycleOwner = LocalLifecycleOwner.current
        val previewBackOwner = remember(lifecycleOwner) {
            // Demo destinations can install back handlers without handling activity navigation.
            object : OnBackPressedDispatcherOwner {
                override val lifecycle = lifecycleOwner.lifecycle
                override val onBackPressedDispatcher = OnBackPressedDispatcher()
            }
        }
        key(frame) {
            val previewContext = remember {
                ThemePreviewContext.create(
                    host,
                    theme.preferences + mapOf(
                        transitionEffectKey to "None",
                        pauseSearchHistoryKey to true,
                    ) + (frame.scene.searchTab?.let { mapOf(searchResultScreenTabIndexKey to it) }.orEmpty()),
                    frame.scene,
                )
            }
            val session = remember(frame, player) { ThemePreviewSession(frame.scene, player) }
            CompositionLocalProvider(
                LocalContext provides previewContext,
                LocalOnBackPressedDispatcherOwner provides previewBackOwner,
            ) {
                InterfaceLayoutDirection { PreviewPage(session, theme) }
            }
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            })
            LaunchedEffect(frame) {
                player.playWhenReady = frame.scene.playing
                if (!frame.scene.playing || player.currentPosition > ThemePreviewDemo.positionMs + 3_000) {
                    player.seekTo(0, ThemePreviewDemo.positionMs)
                }
                if (inspectOnly) return@LaunchedEffect
                progressNotification?.show(frameIndex, frames.size)
                val job = currentCoroutineContext().job
                captureJob.set(job)
                val captureIndex = frameIndex
                try {
                    if (captureIndex == 0) withContext(NzikDispatchers.DATA) {
                        previewCaptureFiles.withLock { resetCaptureFolder(working) }
                        staging.clear()
                    }
                    withTimeoutOrNull(5_000) {
                        while (player.duration <= 0 && player.playerError == null) delay(50)
                    }
                    check(player.duration > 0) { "Preview audio did not load" }
                    if (frame.scene == ThemePreviewScene.QUEUE || frame.scene == ThemePreviewScene.LOCAL_PLAYLIST) {
                        val rowsPlaced = withTimeoutOrNull(10_000) {
                            snapshotFlow { session.previewRowsPlaced.value }.first { it }
                        }
                        check(rowsPlaced == true) { "Preview list did not render" }
                    }
                    stagePreviewFrame(
                        session, frame, working, staging, completionKey.takeIf { captureIndex == frames.lastIndex },
                    ) { window.captureFrame() }
                    completedImages = captureIndex + 1
                    progressNotification?.show(completedImages, frames.size)
                    if (captureIndex == frames.lastIndex) {
                        currentCoroutineContext().ensureActive()
                        gallery = withContext(NzikDispatchers.DATA) {
                            previewCaptureFiles.withLock {
                                currentCoroutineContext().ensureActive()
                                publishCapture(working, output, staging)
                            }
                        }
                        player.pause()
                        progressNotification?.cancel()
                        onCaptured?.invoke(gallery.values.toList())
                        if (onCaptured == null) frameIndex = -1
                    } else {
                        frameIndex++
                    }
                } catch (cancelled: CancellationException) {
                    if (onCaptured != null) withContext(NonCancellable + NzikDispatchers.DATA) {
                        previewCaptureFiles.withLock {
                            working.deleteRecursively()
                            // This unique submission has no caller-owned result after cancellation.
                            output.deleteRecursively()
                        }
                    }
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("ThemePreview").e(error, "Capture failed for %s", frame.name)
                    player.pause()
                    progressNotification?.cancel()
                    failed = frame
                    frameIndex = -1
                } finally {
                    captureJob.compareAndSet(job, null)
                }
            }
        }
    } else {
        GalleryActions(
            if (onCaptured == null) gallery else emptyMap(),
            failed,
            onGenerate = {
                failed = null
                completedImages = 0
                frameIndex = 0
            },
            onReplace = { target, file -> gallery = gallery + (target to file) },
        )
    }
}

internal suspend fun stagePreviewFrame(
    session: ThemePreviewSession,
    frame: CaptureFrame,
    working: File,
    staging: MutableMap<CaptureFrame, File>,
    completionKey: String?,
    captureFrame: suspend () -> Bitmap,
) {
    if (session.artistArtwork != null) {
        session.artistArtwork.awaitDraw()
        withFrameNanos { }
    } else {
        delay(2200)
    }
    if (frame.scene.playing) check(session.player.isPlaying) { "Preview playback did not start" }
    withFrameNanos { }
    val bitmap = captureFrame()
    try {
        val destination = File(working, "${frame.name}.webp")
        withContext(NzikDispatchers.DATA) {
            previewCaptureFiles.withLock {
                destination.outputStream().use { stream ->
                    @Suppress("DEPRECATION")
                    check(bitmap.compress(Bitmap.CompressFormat.WEBP, 92, stream))
                }
                staging[frame] = destination
                if (completionKey != null) {
                    File(working, "complete").writeText(completionKey)
                }
            }
        }
    } finally {
        bitmap.recycle()
    }
}

private suspend fun Window.captureFrame(): Bitmap = suspendCancellableCoroutine { continuation ->
    val view = decorView
    ThemePreviewViewport.requireCanonicalSize(view.width, view.height)
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(this, bitmap, { status ->
        if (!continuation.isActive) {
            bitmap.recycle()
        } else if (status == PixelCopy.SUCCESS) {
            continuation.resume(bitmap)
        } else {
            bitmap.recycle()
            continuation.resumeWithException(IllegalStateException("PixelCopy: $status"))
        }
    }, view.handler)
}

private val previewCaptureFiles = Mutex()

private fun resetCaptureFolder(folder: File) {
    folder.listFiles()?.filter { it.isFile }?.forEach { check(it.delete()) }
    check(folder.isDirectory || folder.mkdir())
}

private fun publishCapture(staging: File, output: File, frames: Map<CaptureFrame, File>): Map<CaptureFrame, File> {
    check(output.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
    val previous = File(output.parentFile, "theme-preview-previous")
    resetCaptureFolder(previous)
    check(previous.delete())
    if (output.exists()) check(output.renameTo(previous))
    try {
        check(staging.renameTo(output))
    } catch (error: Exception) {
        if (previous.exists()) check(previous.renameTo(output))
        throw error
    }
    resetCaptureFolder(previous)
    return frames.keys.associateWith { File(output, "${it.name}.webp") }
}
