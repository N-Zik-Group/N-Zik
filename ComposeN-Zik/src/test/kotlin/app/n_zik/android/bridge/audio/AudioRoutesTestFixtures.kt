package app.n_zik.android.bridge.audio

import app.n_zik.android.bridge.AudioQuality
import io.mockk.every
import io.ktor.http.contentType
import java.io.ByteArrayInputStream
import java.io.IOException

internal object AudioRoutesTestFixtures {
    const val NOW = 1_790_000_000_000L
    const val ONLINE = "dQw4w9WgXcQ"
    const val LOCAL = "local:42"
    const val FAILING = "failingTrk1"
    const val UNREACHABLE = "unreachabl1"
    const val GONE = "local:43"
    const val TRUNCATED = "truncated11"
    const val DURATION_MS = 212_000L

    /** Deterministic bytes: a file whose every byte depends on its position. */
    val FILE = ByteArray(300_000) { (it * 31 + 7).toByte() }


    class FakeAudioLibrary : AudioLibrary {
        val openedQualities = mutableListOf<AudioQuality>()

        override suspend fun track(trackId: String): AudioTrackInfo? = when (trackId) {
            ONLINE, FAILING, UNREACHABLE, TRUNCATED -> AudioTrackInfo(DURATION_MS)
            LOCAL, GONE -> AudioTrackInfo(null)
            else -> null
        }

        override suspend fun open(trackId: String, quality: AudioQuality): AudioOpenResult {
            openedQualities += quality
            return when (trackId) {
                ONLINE, LOCAL -> AudioOpenResult.Ready(object : AudioByteSource {
                    override val length = FILE.size.toLong()
                    override val contentType = "audio/webm"
                    override suspend fun openStream(position: Long, length: Long): AudioStream =
                        ByteArrayInputStream(FILE, position.toInt(), length.toInt()).asAudioStream()
                })
                FAILING -> AudioOpenResult.UpstreamFailed
                UNREACHABLE -> AudioOpenResult.Ready(object : AudioByteSource {
                    override val length = 10L
                    override val contentType = "audio/mp4"
                    override suspend fun openStream(position: Long, length: Long): AudioStream = throw IOException("upstream down")
                })
                GONE -> AudioOpenResult.Ready(object : AudioByteSource {
                    override val length = 10L
                    override val contentType = "audio/mpeg"
                    override suspend fun openStream(position: Long, length: Long): AudioStream =
                        throw AudioSourceGoneException("deleted")
                })
                TRUNCATED -> AudioOpenResult.Ready(object : AudioByteSource {
                    override val length = FILE.size.toLong()
                    override val contentType = "audio/webm"
                    override suspend fun openStream(position: Long, length: Long): AudioStream =
                        ByteArrayInputStream(FILE, 0, 1_000).asAudioStream()
                })
                else -> AudioOpenResult.NotFound
            }
        }
    }
}
