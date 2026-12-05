package app.n_zik.android.components.ui.screens.rewind

import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.withFrameNanos
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.core.profiles.ScopedTemporaryFiles
import app.n_zik.android.utils.coroutines.NzikDispatchers

private const val RewindCaptureDirectory = ScopedTemporaryFiles.REWIND_CAPTURE
private const val RewindCaptureMaxAgeMs = 24L * 60L * 60L * 1000L
private val rewindCaptureName = Regex(
    """NZik_Rewind_(?:GLOBAL|[0-9]{4}(?:_(?:0[1-9]|1[0-2]))?)_(?:0[0-9]|1[0-6]|[0-9]{13})[.]png"""
)
private val rewindCaptureLock = Mutex()

/** Keeps cached captures available until the current share or folder export finishes using them. */
internal suspend fun <T> withRewindCaptures(block: suspend () -> T): T =
    rewindCaptureLock.withLock { block() }

internal fun isExpiredRewindCapture(file: File, now: Long = System.currentTimeMillis()): Boolean =
    rewindCaptureName.matches(file.name) && file.lastModified() in 1L until now - RewindCaptureMaxAgeMs

private fun rewindCaptureDirectory(context: Context): File = ScopedTemporaryFiles.requireWritableDirectory(
    ScopedTemporaryFiles.directory(context, RewindCaptureDirectory, ScopedTemporaryFiles.activeOwner(context))
)

/** Sweeps only expired captures while no Rewind share or export is using the cache. */
internal fun cleanupExpiredRewindCaptures(cacheDir: File, now: Long = System.currentTimeMillis()) {
    if (!rewindCaptureLock.tryLock()) return
    try {
        val directory = cacheDir.resolve(RewindCaptureDirectory)
        if (!directory.exists()) return
        if (directory.canonicalFile != cacheDir.canonicalFile.resolve(RewindCaptureDirectory)) {
            throw IOException("Unexpected Rewind capture directory")
        }
        val captures = directory.listFiles() ?: throw IOException("Cannot list Rewind captures")
        for (file in captures) {
            if (!isExpiredRewindCapture(file, now) || !file.isFile || file.canonicalFile != directory.canonicalFile.resolve(file.name)) continue
            if (!file.delete() && file.exists()) {
                throw IOException("Cannot delete expired Rewind capture")
            }
        }
    } finally {
        rewindCaptureLock.unlock()
    }
}

/** Gives recomposition and artwork frames time to settle with [rewindShareCaptureActive] enabled. */
internal const val RewindPageSettleMs = 900L

/**
 * Copies the composited framebuffer on API 34+ so hardware-rendered backgrounds are preserved.
 * The deck retains its bar insets while the system bars are hidden.
 * @return PNG files in slide order, or null to request the single-slide software fallback.
 */
internal suspend fun captureRewindDeckPages(
    view: View,
    pagerState: PagerState,
    period: RewindPeriod,
    pageCount: Int
): List<File>? {
    val activity = view.context as? Activity ?: return null
    if (Build.VERSION.SDK_INT < 34) {
        // The display-framebuffer PixelCopy overloads only exist on API 34+; older
        // devices fall back to the single software-replayed final slide.
        Timber.tag("RewindShare").w("API < 34: single-slide fallback capture")
        return null
    }

    val shareDirectory = rewindCaptureDirectory(activity)
    // One fresh set per share run, so a new share never mixes with previous pages
    shareDirectory.listFiles()?.forEach(File::delete)

    val insetsController = WindowCompat.getInsetsController(activity.window, view)
    val files = mutableListOf<File>()
    try {
        // Keep capture mode active until the finally block restores the bars, including on cancellation.
        rewindShareCaptureActive.value = true
        insetsController.hide(WindowInsets.Type.systemBars())
        // Settle: bars out of the framebuffer, capture-mode recomposition landed, two clean frames
        rewindAwaitBarsHidden(view)
        withFrameNanos { }
        withFrameNanos { }
        delay(150)

        for (page in 0 until pageCount) {
            if (pagerState.currentPage != page) {
                pagerState.scrollToPage(page)
                withFrameNanos { }
            }
            delay(RewindPageSettleMs)
            withFrameNanos { }

            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val sourceRect = Rect(
                location[0],
                location[1],
                location[0] + view.width,
                location[1] + view.height
            )

            val bitmap = pixelCopyDisplayFrame(
                window = activity.window,
                sourceRect = sourceRect,
                width = view.width,
                height = view.height
            ) ?: run {
                // A failed copy aborts the pass: drop the pages already captured so the
                // caller's single-slide fallback cannot mix with them
                files.forEach(File::delete)
                return null
            }

            // Zero-pad the page number so galleries sort slides in deck order.
            val pageFile = File(
                shareDirectory,
                "NZik_Rewind_${period.fileNameToken()}_${(page + 1).toString().padStart(2, '0')}.png"
            )
            val compressed = withContext(NzikDispatchers.DATA) {
                pageFile.outputStream().buffered().use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                }
            }
            bitmap.recycle()
            if (!compressed) {
                files.forEach(File::delete)
                Timber.tag("RewindShare").e("PNG compression failed for page %d", page + 1)
                return null
            }
            files += pageFile
            Timber.tag("RewindShare").d(
                "Captured page %d/%d (%d bytes)",
                page + 1,
                pageCount,
                pageFile.length()
            )
        }
        return files
    } finally {
        rewindShareCaptureActive.value = false
        insetsController.show(WindowInsets.Type.systemBars())
    }
}

/**
 * Waits for the system bars to finish hiding before copying the displayed slide on API 34+.
 * @return A PNG in the shared Rewind cache, or null if capture fails.
 */
internal suspend fun captureRewindSlidePng(
    view: View,
    period: RewindPeriod,
    page: Int
): File? {
    val activity = view.context as? Activity ?: return null
    val shareDirectory = rewindCaptureDirectory(activity)
    val insetsController = WindowCompat.getInsetsController(activity.window, view)
    var succeeded = false
    try {
        rewindShareCaptureActive.value = true
        insetsController.hide(WindowInsets.Type.systemBars())
        // Wait for the system bar transition and capture-mode recomposition to reach the framebuffer.
        rewindAwaitBarsHidden(view)
        withFrameNanos { }
        withFrameNanos { }
        delay(150)

        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val sourceRect = Rect(
            location[0],
            location[1],
            location[0] + view.width,
            location[1] + view.height
        )
        val bitmap = pixelCopyDisplayFrame(
            window = activity.window,
            sourceRect = sourceRect,
            width = view.width,
            height = view.height
        ) ?: return null

        // Use the deck export naming scheme so both kinds of captures sort together.
        val slideFile = File(
            shareDirectory,
            "NZik_Rewind_${period.fileNameToken()}_${(page + 1).toString().padStart(2, '0')}.png"
        )
        val compressed = withContext(NzikDispatchers.DATA) {
            slideFile.outputStream().buffered().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
        }
        bitmap.recycle()
        if (!compressed) {
            Timber.tag("RewindShare").e("PNG compression failed for slide %d", page + 1)
            return null
        }
        Timber.tag("RewindShare").d("Captured slide %d (%d bytes)", page + 1, slideFile.length())
        succeeded = true
        return slideFile
    } finally {
        rewindShareCaptureActive.value = false
        if (!succeeded) {
            // The copy failed and no share sheet is coming: fade the bars straight back
            insetsController.show(WindowInsets.Type.systemBars())
        }
    }
}

/**
 * Uses framebuffer capture on API 34+ and software replay on older devices.
 * Capture mode hides interactive chrome, and the share sheet keeps the system bars hidden until resume.
 */
internal suspend fun shareRewindSlide(
    context: Context,
    view: View,
    period: RewindPeriod,
    page: Int
): Unit = withRewindCaptures {
    val file = if (Build.VERSION.SDK_INT >= 34) {
        captureRewindSlidePng(view, period, page)
    } else {
        try {
            // Exclude the interactive share controls from the software replay.
            rewindShareCaptureActive.value = true
            rewindCaptureMode.value = true
            withFrameNanos { }
            withFrameNanos { }
            captureRewindScreenshot(context, view, period, page)
        } finally {
            rewindCaptureMode.value = false
            rewindShareCaptureActive.value = false
        }
    }
    if (file == null) {
        Timber.tag("RewindShare").e("Failed to capture slide %d for sharing", page + 1)
        return@withRewindCaptures
    }
    val shared = runCatching { shareImageFile(context, file) }
        .onFailure { error ->
            Timber.tag("RewindShare").e(error, "Failed to share slide %d", page + 1)
        }
        .isSuccess
    if (Build.VERSION.SDK_INT >= 34) {
        val activity = view.context as? ComponentActivity
        if (shared) {
            // Wait until resume to avoid flashing the bars before the sheet covers the deck.
            activity?.showSystemBarsOnNextResume()
        } else {
            // The sheet never opened: fade the bars straight back
            activity?.let {
                WindowCompat.getInsetsController(it.window, it.window.decorView)
                    .show(WindowInsets.Type.systemBars())
            }
        }
    }
}

/**
 * Replays the page in capture mode so software drawing skips hardware-only shader backgrounds.
 * @param page Deck page, or null to use a timestamp for the file name.
 * @return The saved PNG, or null if replay or compression fails.
 */
internal suspend fun captureRewindScreenshot(
    context: Context,
    view: View,
    period: RewindPeriod,
    page: Int? = null
): File? {
    return runCatching {
        val bitmap = withContext(NzikDispatchers.UI.immediate) {
            val width = view.width.coerceAtLeast(1)
            val height = view.height.coerceAtLeast(1)
            Timber.tag("RewindShare").d("Capturing %dx%d from %s", width, height, view.javaClass.simpleName)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { target ->
                view.draw(AndroidCanvas(target))
            }
        }
        val imageFile = withContext(NzikDispatchers.DATA) {
            val shareDirectory = rewindCaptureDirectory(context)
            // Captures from previous share runs (> 24 h old) are dropped (spec cleanup)
            val staleBefore = System.currentTimeMillis() - RewindCaptureMaxAgeMs
            shareDirectory.listFiles()
                ?.filter { it.lastModified() < staleBefore }
                ?.forEach(File::delete)
            val pageSuffix = page?.let { "_${it.toString().padStart(2, '0')}" }
                ?: "_${System.currentTimeMillis()}"
            File(
                shareDirectory,
                "NZik_Rewind_${period.fileNameToken()}${pageSuffix}.png"
            ).also { outputFile ->
                outputFile.outputStream().buffered().use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        "PNG compression failed"
                    }
                }
                Timber.tag("RewindShare").d("Saved %d bytes to %s", outputFile.length(), outputFile.name)
            }
        }
        bitmap.recycle()
        imageFile
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Timber.tag("RewindShare").e(error, "Failed to capture Rewind screenshot")
        null
    }
}

/** Waits for the platform bar transition so it does not appear in the captured frame. */
private suspend fun rewindAwaitBarsHidden(view: View) {
    withTimeoutOrNull(500) {
        settle@ while (true) {
            val root = view.rootWindowInsets
            if (root != null &&
                root.getInsets(WindowInsets.Type.statusBars()).top == 0 &&
                root.getInsets(WindowInsets.Type.navigationBars()).bottom == 0
            ) {
                break@settle
            }
            delay(16)
        }
    }
}

/** Restores the bars when the activity resumes so they stay hidden under the share sheet. */
private fun ComponentActivity.showSystemBarsOnNextResume() {
    val observer = object : LifecycleEventObserver {
        override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
            if (event == Lifecycle.Event.ON_RESUME) {
                lifecycle.removeObserver(this)
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsets.Type.systemBars())
            }
        }
    }
    lifecycle.addObserver(observer)
}

/** Clamps the bitmap size for views that have yet to finish layout. */
private suspend fun pixelCopyDisplayFrame(
    window: Window,
    sourceRect: Rect,
    width: Int,
    height: Int
): Bitmap? {
    val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { bitmap.recycle() }
        PixelCopy.request(
            window,
            sourceRect,
            bitmap,
            PixelCopy.OnPixelCopyFinishedListener { result ->
                when {
                    continuation.isCancelled -> bitmap.recycle()
                    result == PixelCopy.SUCCESS -> continuation.resume(bitmap)
                    else -> {
                        Timber.tag("RewindShare").e("PixelCopy failed, result=%d", result)
                        bitmap.recycle()
                        continuation.resume(null)
                    }
                }
            },
            Handler(Looper.getMainLooper())
        )
    }
}
