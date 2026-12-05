package app.n_zik.android.bridge.audio

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.n_zik.android.bridge.AudioQuality
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.utils.coroutines.NzikDispatchers

/** Pins one audio representation per track and quality so successive ranges read the same bytes. */
internal class AudioSourceMemo(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val idleTtlMs: Long = BridgeContract.AUDIO_URL_MAX_TTL_MS,
    private val maxEntries: Int = 8,
    private val expirationScope: CoroutineScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA),
) {
    private data class Key(val trackId: String, val quality: AudioQuality)

    private class Entry(val source: MemoizedSource, var lastUsedMs: Long, val retirementPin: Closeable?) {
        var expiration: Job? = null
    }

    private val entries = LinkedHashMap<Key, Entry>(0, 0.75f, true)

    /** One opening at a time per key: a `HEAD` and a `GET` sent together share one source. */
    private val keyLocks = ConcurrentHashMap<Key, Mutex>()

    /** The remembered source of [trackId] at [quality], or the result of [open], remembered when ready. */
    suspend fun getOrOpen(trackId: String, quality: AudioQuality, open: suspend () -> AudioOpenResult): AudioOpenResult {
        val key = Key(trackId, quality)
        return keyLocks.computeIfAbsent(key) { Mutex() }.withLock {
            cached(key)?.let { return@withLock it }
            when (val result = open()) {
                is AudioOpenResult.Ready -> {
                    val download = result.source as? DownloadAudioSource
                    val pin = try {
                        download?.pinUntilRetirement()
                    } catch (e: IOException) {
                        // Retirement or explicit cleanup can win between the head read and memo insertion.
                        return@withLock AudioOpenResult.UpstreamFailed
                    }
                    val source = MemoizedSource(key, result.source)
                    store(key, Entry(source, clock(), pin))
                    AudioOpenResult.Ready(source)
                }
                else -> result
            }
        }
    }

    private fun cached(key: Key): AudioOpenResult? {
        val source = synchronized(entries) {
            val entry = entries[key] ?: return null
            val now = clock()
            if (now - entry.lastUsedMs > idleTtlMs) {
                remove(key)
                return null
            }
            entry.lastUsedMs = now
            entry.source
        }
        return if (source.isAvailable()) AudioOpenResult.Ready(source) else AudioOpenResult.UpstreamFailed
    }

    private fun store(key: Key, entry: Entry) = synchronized(entries) {
        entries[key] = entry
        if (entry.retirementPin != null) {
            entry.expiration = expirationScope.launch { expire(key, entry) }
        }
        if (entries.size > maxEntries) remove(entries.keys.first())
    }

    private fun forget(key: Key, source: AudioByteSource) = synchronized(entries) {
        if (entries[key]?.source === source) remove(key)
    }

    private fun remove(key: Key) {
        val entry = entries.remove(key) ?: return
        entry.expiration?.cancel()
        entry.retirementPin?.close()
    }

    private suspend fun expire(key: Key, entry: Entry) {
        while (true) {
            val remaining = synchronized(entries) {
                val remaining = idleTtlMs - (clock() - entry.lastUsedMs)
                if (remaining < 0 && entries[key] === entry) remove(key)
                remaining
            }
            if (remaining < 0) return
            delay(remaining + 1)
        }
    }

    private inner class MemoizedSource(private val key: Key, private val delegate: AudioByteSource) : AudioByteSource {
        override val length: Long get() = delegate.length
        override val contentType: String get() = delegate.contentType

        fun isAvailable(): Boolean = (delegate as? DownloadAudioSource)?.isAvailable() ?: true

        override suspend fun openStream(position: Long, length: Long): AudioStream {
            val stream = try {
                delegate.openStream(position, length)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (delegate !is DownloadAudioSource) forget(key, this)
                throw e
            }
            return object : AudioStream {
                override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    try {
                        stream.read(buffer, offset, length)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (delegate !is DownloadAudioSource) forget(key, this@MemoizedSource)
                        throw e
                    }

                override fun close() = stream.close()
            }
        }
    }
}
