package app.n_zik.android.playback.services.sabr

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.WeakHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

import android.os.Build
import android.system.ErrnoException
import android.system.Os
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import timber.log.Timber

import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.playback.services.cache.StreamingCacheChanges
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.playback.services.streaming.probeCacheEntry

internal enum class DigestUse { Verify, Probe, Open, Availability }

/** Keeps availability evidence separate from the single-use playback handoff. */
@UnstableApi
internal object SabrIntegrity {
    private const val OPEN_WINDOW_NS = 5_000_000_000L
    private val caches = WeakHashMap<Cache, MutableMap<String, Slot>>()
    val downloadRevision = MutableStateFlow(0L)

    private val downloadFailure = AtomicReference<((Cache, String, String?) -> Unit)?>()

    fun observeDownloadFailures(cache: Cache, onFailure: (String, String?) -> Unit): Closeable {
        val listener: (Cache, String, String?) -> Unit = { source, key, identity ->
            if (source === cache) onFailure(key, identity)
        }
        downloadFailure.set(listener)
        return Closeable { downloadFailure.compareAndSet(listener, null) }
    }

    fun reportMissingDownload(cache: Cache, key: String) {
        downloadFailure.get()?.invoke(cache, key, null)
    }

    fun reportDownloadFailure(cache: Cache, key: String, identity: String?) {
        if (identity != null && cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == identity) {
            downloadFailure.get()?.invoke(cache, key, identity)
        }
    }

    private class Slot {
        @Volatile var result: Result? = null
        var checking: Inspection? = null
    }

    private class Inspection(val identity: String, val spans: List<Stamp>, val work: FutureTask<Boolean>)

    private class Result(
        val identity: String,
        val spans: List<Stamp>,
        val valid: Boolean,
        var probeTime: Long? = null,
    )
    private class Stamp(
        val span: CacheSpan, val modified: Long, val fileKey: Any?, val size: Long, val change: Any?,
    ) {
        val reusable = change != null && change !is Long
    }

    private fun slot(cache: Cache, key: String) = synchronized(caches) {
        caches.getOrPut(cache) { mutableMapOf() }.getOrPut(key) { Slot() }
    }

    fun invalidate(cache: Cache, key: String, download: Boolean = false) {
        val removed = synchronized(caches) { caches[cache]?.remove(key) }
        if (download && removed != null) downloadRevision.update { it + 1 }
    }

    private fun stamps(cache: Cache, key: String): List<Stamp> = synchronized(cache) {
        cache.getCachedSpans(key).map { span ->
            val file = span.file ?: throw IOException("Missing SABR span")
            // ctime changes even when a writer restores mtime after an in-place edit.
            val stat = try {
                Os.stat(file.absolutePath)
            } catch (failure: ErrnoException) {
                throw IOException("Cannot inspect SABR span", failure)
            }
            val change = when {
                file.length() <= 64L -> file.inputStream().use { input ->
                    val bytes = ByteArray(file.length().coerceIn(0L, 64L).toInt())
                    DataInputStream(input).readFully(bytes)
                    bytes.toList()
                }
                Build.VERSION.SDK_INT >= 27 && stat?.st_ctim != null && stat.st_ctim.tv_sec > 0 ->
                    stat.st_ctim.tv_sec to stat.st_ctim.tv_nsec
                // A coarse ctime can detect changes but cannot prove two reads saw the same bytes.
                stat != null && stat.st_ctime > 0 -> stat.st_ctime
                else -> null
            }
            if (Build.VERSION.SDK_INT >= 26) {
                val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                Stamp(span, attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS), attrs.fileKey(), attrs.size(), change)
            } else {
                Stamp(span, file.lastModified(), stat?.st_ino, file.length(), change)
            }
        }
    }

    private fun List<Stamp>.matches(other: List<Stamp>): Boolean = size == other.size && indices.all {
        val a = this[it]
        val b = other[it]
        a.span === b.span && a.modified == b.modified && a.fileKey == b.fileKey && a.size == b.size && a.change == b.change
    }

    private fun List<Stamp>.reusable() = all { it.reusable }

    private fun List<Stamp>.canReuse(current: List<Stamp>) =
        reusable() && current.reusable() && matches(current)

    class RejectionGuard(
        val matches: (Cache, String) -> Boolean,
        val confirm: ((Cache, String) -> Boolean)? = null,
    )

    /** Only the cheap stamp check may run under the cache monitor. */
    fun rejectionGuard(cache: Cache, key: String, identity: String?): RejectionGuard {
        val digest = expectedSabrDigest(identity) ?: return RejectionGuard({ _, _ -> true })
        val failed = slot(cache, key).result?.takeIf { !it.valid && it.identity == identity }
            ?: return RejectionGuard({ _, _ -> false })
        val matches: (Cache, String) -> Boolean = { current, id ->
            try {
                val now = stamps(current, id)
                failed.spans.matches(now) && (!failed.spans.reusable() || now.reusable())
            } catch (_: IOException) {
                false
            }
        }
        return if (failed.spans.reusable()) RejectionGuard(matches)
        else RejectionGuard(matches) { current, id ->
            !verify(current, id, failed.identity, DigestUse.Availability) { current.sabrPayloadMatches(id, digest) }
        }
    }

    fun needsFreshDigest(cache: Cache, key: String, identity: String?): Boolean {
        val result = slot(cache, key).result ?: return false
        return result.identity == identity && !result.spans.reusable()
    }

    // The staged file was hashed during copy and atomically renamed under the cache monitor.
    fun recordPublication(cache: Cache, key: String, identity: String) {
        val entry = slot(cache, key)
        val published = Result(identity, stamps(cache, key), true)
        synchronized(entry) { entry.result = published }
    }

    fun available(cache: Cache, key: String, identity: String?): Boolean? {
        if (expectedSabrDigest(identity) == null) return true
        val result = slot(cache, key).result ?: return null
        if (result.identity != identity) return null
        return result.valid.takeIf { result.spans.canReuse(stamps(cache, key)) }
    }

    fun verify(
        cache: Cache,
        key: String,
        identity: String,
        use: DigestUse,
        digest: () -> Boolean,
    ): Boolean {
        val entry = slot(cache, key)
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR verification interrupted")
        val before = stamps(cache, key)
        reusableResult(entry, identity, before, use)?.let { return it }
        if (use != DigestUse.Availability || before.reusable()) {
            return inspect(cache, key, identity, use, entry, before, digest)
        }
        // Never wait under Media3's monitor. Only overlapping availability checks may share a coarse scan.
        if (Thread.holdsLock(cache)) throw IOException("Cannot verify SABR under the cache monitor")
        val own = Inspection(identity, before, FutureTask {
            inspect(cache, key, identity, use, entry, before, digest)
        })
        return awaitInspection(cache, key, identity, before, entry, own)
    }

    private fun reusableResult(entry: Slot, identity: String, before: List<Stamp>, use: DigestUse): Boolean? {
        synchronized(entry) {
            val result = entry.result
            if (result != null && result.identity == identity && result.spans.canReuse(before)) {
                if (use == DigestUse.Availability) return result.valid
                val probe = result.probeTime
                if (use == DigestUse.Open && probe != null && System.nanoTime() - probe in 0L..OPEN_WINDOW_NS) {
                    result.probeTime = null
                    return result.valid
                }
            }
        }
        return null
    }

    private fun awaitInspection(
        cache: Cache,
        key: String,
        identity: String,
        before: List<Stamp>,
        entry: Slot,
        own: Inspection,
    ): Boolean {
        val scan = synchronized(entry) {
            entry.checking?.takeIf { !it.work.isDone && it.identity == identity && it.spans.matches(before) }
                ?: own.also { entry.checking = it }
        }
        try {
            if (scan === own) scan.work.run()
            val valid = scan.work.get()
            if (entry !== slot(cache, key)) throw IOException("SABR verification invalidated")
            return valid
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("SABR verification interrupted")
        } catch (failure: ExecutionException) {
            throw failure.cause ?: failure
        } finally {
            if (scan === own) synchronized(entry) {
                if (entry.checking === own) entry.checking = null
            }
        }
    }

    private fun inspect(
        cache: Cache,
        key: String,
        identity: String,
        use: DigestUse,
        entry: Slot,
        before: List<Stamp>,
        digest: () -> Boolean,
    ): Boolean {
        val valid = digest()
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR verification interrupted")
        synchronized(cache) {
            if (!before.matches(stamps(cache, key)) || entry !== slot(cache, key)) {
                throw IOException("SABR spans changed during verification")
            }
            val previous = entry.result
            val changed = previous == null || previous.identity != identity ||
                previous.valid != valid || !previous.spans.matches(before) ||
                previous.spans.reusable() != before.reusable()
            synchronized(entry) {
                val probe = if (valid && use == DigestUse.Probe) System.nanoTime() else null
                entry.result = Result(identity, before, valid, probe)
            }
            if (!changed) return valid
            if (cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) == identity) {
                downloadRevision.update { it + 1 }
            } else if (valid) {
                StreamingCacheChanges.verified(cache)
            }
        }
        return valid
    }
}

@UnstableApi
internal fun Cache.downloadAvailable(download: Download): Boolean {
    val key = download.request.cacheKey
    val length = playbackDownloadLength(download) ?: return false
    val identity = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    return try {
        SabrIntegrity.available(this, key, identity)?.also { valid ->
            if (!valid) SabrIntegrity.reportDownloadFailure(this, key, identity)
        } ?: probeCacheEntry(this, key) {
            if (matchesSabrDigest(key, identity, DigestUse.Availability)) length else null
        }
    } catch (failure: InterruptedIOException) {
        throw failure
    } catch (failure: IOException) {
        Timber.tag("SabrIntegrity").w("Unable to inspect downloaded audio")
        false
    }
}

@UnstableApi
internal fun Cache.matchesSabrDigest(
    key: String,
    identity: String? = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?),
    use: DigestUse = DigestUse.Verify,
): Boolean = try {
    verifySabrDigest(key, identity, use).also { valid ->
        if (!valid) SabrIntegrity.reportDownloadFailure(this, key, identity)
    }
} catch (failure: InterruptedIOException) {
    throw failure
} catch (failure: IOException) {
    Timber.tag("SabrCapture").w("Unable to verify persisted SABR audio")
    false
}

@UnstableApi
internal fun Cache.verifySabrDigest(
    key: String,
    identity: String? = getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?),
    use: DigestUse = DigestUse.Verify,
): Boolean {
    val digest = expectedSabrDigest(identity) ?: return true
    return SabrIntegrity.verify(this, key, requireNotNull(identity), use) { sabrPayloadMatches(key, digest) }
}

@UnstableApi
internal fun Cache.sabrPayloadMatches(
    key: String,
    expectedDigest: String,
    open: (File) -> InputStream = { it.inputStream() },
): Boolean {
    if (expectedDigest.length != 64) return false
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var position = 0L
    for (span in getCachedSpans(key)) {
        val file = span.file ?: return false
        if (span.position != position) return false
        open(file).buffered().use { input ->
            var spanBytes = 0L
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException("SABR verification was interrupted")
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                spanBytes += count
            }
            if (spanBytes != span.length) return false
        }
        position += span.length
    }
    return digest.digest().toHexString() == expectedDigest
}

internal fun expectedSabrDigest(identity: String?): String? =
    identity?.substringAfterLast('|')?.takeIf { it.startsWith("sabr:") }?.substringAfterLast(':')
