package app.n_zik.android.design.image

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import android.app.Activity
import android.content.Context
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.R
import app.n_zik.android.core.coil.cache.coverSourceCandidates
import app.n_zik.android.core.coil.cache.readCachedCover
import app.n_zik.android.core.network.client.NetworkClientFactory
import okhttp3.Request
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Owns the edited copy until the caller saves or discards its draft. */
internal class PreparedImage internal constructor(
    val file: File,
    private val context: Context,
) : Closeable {
    val uri: Uri get() = Uri.fromFile(file)
    private val closed = AtomicBoolean(false)

    init {
        file.parentFile?.name?.let(PickedImageEditor::retainDirectory)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                PickedImageEditor.discard(context, file.parentFile?.name)
            }
        }
    }
}

/** Edits an isolated copy; callers retain ownership of persistence and target identity. */
internal object PickedImageEditor {
    internal const val SESSION_EXTRA = "image_edit_session"
    private const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
    private const val TAG = "PickedImageEditor"
    private val sessions = ConcurrentHashMap<String, EditSession>()
    private val directoryPaths = ConcurrentHashMap<String, File>()
    private val ownedDirectories = ConcurrentHashMap.newKeySet<String>()

    internal class EditSession(
        val id: String,
        val context: Context,
        val source: File,
        val mimeType: String,
        val originalSize: Boolean = false,
        val aspectRatio: Size? = null,
    ) {
        init {
            retainDirectory(id)
        }

        val result = CompletableDeferred<PreparedImage?>()
        val output = File(source.parentFile, "cropped")
        // uCrop owns a non-cancellable AsyncTask. Its callback is the write-completion barrier.
        var exportFinished: CompletableDeferred<Unit>? = null
        var outputReceived = false
    }

    /** Returns a staged result, or null when editing was cancelled or unavailable. */
    suspend fun edit(
        context: Context,
        source: Uri,
        originalSize: Boolean = false,
        aspectRatio: Size? = null,
    ): PreparedImage? =
        edit(context, originalSize, aspectRatio) { app, directory -> copyImage(app, source, directory, "input") }

    suspend fun edit(context: Context, source: ByteArray, originalSize: Boolean = false): PreparedImage? =
        edit(context, originalSize) { _, directory -> copyImage(source, directory, "input") }

    /** Stages a validated source without opening the crop activity. The caller owns the result. */
    suspend fun prepareSource(context: Context, source: Uri): PreparedImage {
        val app = context.applicationContext
        val id = UUID.randomUUID().toString()
        retainDirectory(id)
        var delivered = false
        try {
            val file = withContext(NzikDispatchers.DATA) {
                copyImage(app, source, directory(app, id), "input").first
            }
            val prepared = PreparedImage(file, app)
            delivered = true
            return prepared
        } finally {
            if (!delivered) withContext(NonCancellable + NzikDispatchers.DATA) { discard(app, id) }
        }
    }

    private suspend fun edit(
        context: Context,
        originalSize: Boolean = false,
        aspectRatio: Size? = null,
        copy: suspend (Context, File) -> Pair<File, String>,
    ): PreparedImage? = withContext(NzikDispatchers.UI) {
        val activity = context.activity()
        if (activity == null || activity.isFinishing || activity.isDestroyed) return@withContext null
        val app = context.applicationContext
        val id = UUID.randomUUID().toString()
        retainDirectory(id)
        var delivered = false
        var session: EditSession? = null
        try {
            session = withContext(NzikDispatchers.DATA) {
                cleanupOrphans(app)
                val copied = copy(app, directory(app, id))
                EditSession(id, app, copied.first, copied.second, originalSize, aspectRatio)
            }
            sessions[id] = session
            activity.startActivity(editIntent(activity, id))
            val prepared = session.result.await()
            delivered = prepared != null
            prepared
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.tag(TAG).e(error, "Could not prepare the image editor")
            Toaster.e(R.string.image_editor_failed)
            null
        } finally {
            sessions.remove(id)
            if (!delivered) {
                session?.result?.cancel()
                withContext(NonCancellable + NzikDispatchers.DATA) {
                    val activeSession = session
                    if (activeSession != null) cancelAndDiscard(activeSession) else discard(app, id)
                }
            }
        }
    }

    internal fun session(id: String?): EditSession? = id?.let(sessions::get)

    internal fun editIntent(context: Context, id: String): Intent =
        Intent(context, PickedImageEditorActivity::class.java).putExtra(SESSION_EXTRA, id)

    internal suspend fun prepareResult(session: EditSession, resultUri: Uri): PreparedImage = withContext(NzikDispatchers.DATA) {
        require(resultUri == Uri.fromFile(session.output)) { "Unexpected crop output" }
        // Detect the actual MIME: uCrop may copy an unchanged input instead of recompressing it.
        val file = copyImage(session.context, resultUri, requireNotNull(session.source.parentFile), "prepared").first
        PreparedImage(file, session.context)
    }

    internal suspend fun cancelAndDiscard(session: EditSession) = withContext(NonCancellable + NzikDispatchers.DATA) {
        session.exportFinished?.await()
        discard(session.context, session.id)
    }

    internal fun discard(context: Context, id: String?) {
        if (id == null || !runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) return
        val folder = directoryPaths.remove(id) ?: context.cacheDir.canonicalFile.resolve("image_edit/$id")
        runCatching { ProfileResetSnapshot.deleteVerifiedTree(folder) }
            .onFailure { Timber.tag(TAG).w(it, "Could not remove an image edit directory") }
        ownedDirectories.remove(id)
    }

    internal fun directory(context: Context, id: String): File = directoryPaths.computeIfAbsent(id) {
        val root = ScopedTemporaryFiles.directory(
            context, ScopedTemporaryFiles.IMAGE_EDITOR, ScopedTemporaryFiles.activeOwner(context)
        )
        root.resolve(id).also { check(it.canonicalFile == it) }
    }

    internal fun isAbandonedDirectory(file: File): Boolean =
        file.name !in ownedDirectories &&
            runCatching { UUID.fromString(file.name).toString() == file.name }.getOrDefault(false)

    internal fun retainDirectory(id: String) {
        ownedDirectories.add(id)
    }

    /** Sweeps abandoned process state without touching live editors or unapplied image drafts. */
    internal suspend fun cleanupOrphans(context: Context) = withContext(NzikDispatchers.DATA) {
        val owner = ScopedTemporaryFiles.activeOwner(context)
        val root = ScopedTemporaryFiles.directory(context, ScopedTemporaryFiles.IMAGE_EDITOR, owner)
        if (root.canonicalFile != root) return@withContext
        root.listFiles()?.filter(::isAbandonedDirectory)?.forEach {
            runCatching { ProfileResetSnapshot.deleteVerifiedTree(it) }
                .onFailure { error -> Timber.tag(TAG).w(error, "Could not remove an abandoned image edit directory") }
        }
    }

    internal suspend fun copyImage(context: Context, source: Uri, directory: File, name: String): Pair<File, String> {
        return when (source.scheme?.lowercase()) {
            "content", "file" -> copyImage(directory, name) {
                context.contentResolver.openInputStream(source) ?: throw IOException("Cannot open image")
            }
            "http", "https" -> copyRemoteImage(source.toString(), directory, name)
            else -> throw IOException("Unsupported image URI")
        }
    }

    internal suspend fun copyImage(bytes: ByteArray, directory: File, name: String): Pair<File, String> =
        copyImage(directory, name) { bytes.inputStream() }

    private suspend fun copyRemoteImage(url: String, directory: File, name: String): Pair<File, String> {
        try {
            val cached = readCachedCover(url) { input ->
                try {
                    copyImage(directory, name) { input }
                } catch (error: IOException) {
                    Timber.tag(TAG).w(error, "Could not use cached cover bytes")
                    null
                }
            }
            if (cached != null) return cached
        } catch (error: IOException) {
            Timber.tag(TAG).w(error, "Could not read the artwork disk cache")
        }

        for (candidate in coverSourceCandidates(url)) {
            val copied = fetchRemoteImage(candidate, directory, name)
            if (copied != null) return copied
        }
        throw IOException("Image request failed")
    }

    private suspend fun fetchRemoteImage(url: String, directory: File, name: String): Pair<File, String>? = coroutineScope {
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url(url).build()
            val call = NetworkClientFactory.getClient().newCall(request)
            call.timeout().timeout(30, TimeUnit.SECONDS)
            // Keep cancellation registered until the entire body has been copied and closed.
            continuation.invokeOnCancellation { call.cancel() }
            launch(NzikDispatchers.DATA) {
                try {
                    val result = call.execute().use { response ->
                        if (response.code in RETRYABLE_COVER_STATUSES) return@use null
                        if (!response.isSuccessful) throw IOException("Image request failed")
                        val body = response.body
                        if (body.contentLength() > MAX_IMAGE_BYTES) throw IOException("Image exceeds the editor size limit")
                        copyImage(directory, name, body::byteStream)
                    }
                    continuation.resume(result)
                } catch (error: CancellationException) {
                    continuation.cancel(error)
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        }
    }

    private val RETRYABLE_COVER_STATUSES = setOf(403, 404, 410)

    private suspend fun copyImage(directory: File, name: String, open: () -> InputStream): Pair<File, String> {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create image edit directory" }
        val pending = File(directory, "$name.pending")
        try {
            open().use { stream ->
                pending.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var count = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val size = stream.read(buffer)
                        if (size < 0) break
                        count += size
                        if (count > MAX_IMAGE_BYTES) throw IOException("Image exceeds the editor size limit")
                        output.write(buffer, 0, size)
                    }
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(pending.absolutePath, bounds)
            val mimeType = bounds.outMimeType?.takeIf { it.startsWith("image/") }
                ?: throw IOException("Unsupported image data")
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image dimensions")
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
            val checkBitmap = BitmapFactory.decodeFile(pending.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("Cannot decode image data")
            checkBitmap.recycle()
            val extension = when (mimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/heif", "image/heic" -> "heic"
                else -> "img"
            }
            val file = File(directory, "$name.$extension")
            if (!pending.renameTo(file)) throw IOException("Cannot prepare image file")
            return file to mimeType
        } finally {
            if (pending.exists() && !pending.delete()) Timber.tag(TAG).w("Could not remove an incomplete image copy")
        }
    }

    private fun Context.activity(): Activity? {
        var current = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            val base = current.baseContext
            if (base === current) return null
            current = base
        }
        return null
    }
}
