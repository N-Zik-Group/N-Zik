package app.n_zik.android.playback.services.streaming

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import io.mockk.every
import io.mockk.mockk
import java.io.EOFException
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.download.DownloadHttpRangeDataSource
import app.n_zik.android.playback.services.download.requireDownloadOnline
import app.n_zik.android.playback.services.engine.getHttpResponseCode
import app.n_zik.android.playback.services.engine.isExpiredUrlError

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackRangeDataSourceTest {
    @Test
    fun `download rechecks live policy at range rollover without polling on each read`() {
        val remote = RangeFixture()
        var blocked = false
        var checks = 0
        val response = mockk<HttpDataSource> { every { responseCode } returns 206 }
        val http = DownloadHttpRangeDataSource(remote, response, beforeOpen = {
            checks++
            requireDownloadOnline(blocked)
        }) { remote.audio.size.toLong() }
        val source = PlaybackRangeDataSource(http)
        try {
            source.open(request())
            assertEquals(listOf("bytes 0-3/11"), http.responseHeaders["Content-Range"])
            val buffer = ByteArray(4)
            assertEquals(2, source.read(buffer, 0, 2))
            assertEquals(2, source.read(buffer, 2, 2))
            assertEquals(1, checks)
            blocked = true
            assertThrows(IOException::class.java) { source.read(buffer, 0, 4) }
            assertEquals(2, checks)
            assertEquals(listOf(0L), remote.positions)
        } finally {
            source.close()
        }
    }

    @Test
    fun `unknown length is resolved from the full resource and reads through the final short block`() {
        val remote = RangeFixture()
        val source = PlaybackRangeDataSource(remote)
        try {
            assertEquals(11L, source.open(request()))
            assertArrayEquals(remote.audio, readAll(source))
            assertEquals(listOf(0L, 4L, 8L), remote.positions)
        } finally {
            source.close()
        }
    }

    @Test
    fun `seek preserves the offset and caller requested length`() {
        val remote = RangeFixture()
        val source = PlaybackRangeDataSource(remote)
        try {
            assertEquals(6L, source.open(request(position = 3, length = 6)))
            assertArrayEquals(remote.audio.copyOfRange(3, 9), readAll(source))
            assertEquals(listOf(3L, 7L), remote.positions)
        } finally {
            source.close()
        }
    }

    @Test
    fun `an exact end discovered through 416 completes even when open returns its requested length`() {
        val remote = RangeFixture(unknownTotal = true)
        val source = PlaybackRangeDataSource(remote)
        try {
            assertEquals(C.LENGTH_UNSET.toLong(), source.open(request()))
            assertArrayEquals(remote.audio, readAll(source))
            assertEquals(listOf(0L, 4L, 8L, 11L), remote.positions)
        } finally {
            source.close()
        }
    }

    @Test
    fun `wrong offsets and truncation fail instead of completing the file`() {
        val wrong = PlaybackRangeDataSource(RangeFixture(wrongStart = true))
        try {
            assertThrows(IOException::class.java) { wrong.open(request()) }
        } finally {
            wrong.close()
        }
        val truncated = PlaybackRangeDataSource(RangeFixture(truncated = true))
        try {
            truncated.open(request())
            assertThrows(EOFException::class.java) { readAll(truncated) }
        } finally {
            truncated.close()
        }
    }

    @Test
    fun `stale second chunk keeps delivered bytes pinned and requests refresh without opening a backup`() {
        val remote = RangeFixture(rejectedAt = 4L)
        var invalidated = 0
        val source = PlaybackAudioSource { spec, _ ->
            PlaybackAudioSource.Selection(
                PlaybackRangeDataSource(remote), spec, "test-song", "verified",
                onUrlRejected = { invalidated++ },
                completeCacheFallback = { throw AssertionError("Cannot change sources during read") },
                onFullRenditionRead = { throw AssertionError("A rejected range is incomplete") },
                renditionLength = 11L,
            )
        }
        try {
            assertEquals(11L, source.open(request()))
            val bytes = ByteArray(4)
            assertEquals(4, source.read(bytes, 0, bytes.size))
            assertArrayEquals(remote.audio.copyOfRange(0, 4), bytes)
            val failure = assertThrows(IOException::class.java) { source.read(bytes, 0, bytes.size) }
            assertTrue(failure.isExpiredUrlError())
            assertEquals(410, getHttpResponseCode(failure))
            assertEquals(1, invalidated)
            assertEquals(listOf(0L, 4L), remote.positions)
        } finally {
            source.close()
        }
    }

    private fun request(position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()): DataSpec =
        DataSpec.Builder()
            .setUri("https://media.example/audio")
            .setPosition(position)
            .setLength(length)
            .setCustomData(BoundedStreamRange(chunkSize = 4, contentLength = null))
            .build()

    private fun readAll(source: DataSource): ByteArray {
        val buffer = ByteArray(16)
        var size = 0
        while (true) {
            val read = source.read(buffer, size, buffer.size - size)
            if (read == C.RESULT_END_OF_INPUT) return buffer.copyOf(size)
            check(read > 0) { "Expected audio bytes or EOF" }
            size += read
        }
    }

    private class RangeFixture(
        private val wrongStart: Boolean = false,
        private val truncated: Boolean = false,
        private val unknownTotal: Boolean = false,
        private val rejectedAt: Long? = null,
    ) : DataSource {
        val audio = ByteArray(11) { it.toByte() }
        val positions = mutableListOf<Long>()
        private var headers = emptyMap<String, List<String>>()
        private var cursor = 0
        private var limit = 0

        override fun open(dataSpec: DataSpec): Long {
            positions.add(dataSpec.position)
            if (dataSpec.position == rejectedAt) throw HttpDataSource.InvalidResponseCodeException(
                410, null, null, emptyMap(), dataSpec, ByteArray(0),
            )
            val start = dataSpec.position.toInt()
            if (start == audio.size) {
                headers = mapOf("Content-Range" to listOf("bytes */${audio.size}"))
                return dataSpec.length
            }
            val endExclusive = minOf(start + dataSpec.length.toInt(), audio.size)
            val total = if (unknownTotal) "*" else audio.size.toString()
            headers = mapOf("Content-Range" to listOf("bytes ${if (wrongStart) start + 1 else start}-${endExclusive - 1}/$total"))
            cursor = start
            limit = if (truncated) endExclusive - 1 else endExclusive
            return (endExclusive - start).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (cursor >= limit) return C.RESULT_END_OF_INPUT
            val count = minOf(length, limit - cursor)
            audio.copyInto(buffer, offset, cursor, cursor + count)
            cursor += count
            return count
        }

        override fun getUri(): Uri? = null
        override fun getResponseHeaders(): Map<String, List<String>> = headers
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun close() = Unit
    }
}
