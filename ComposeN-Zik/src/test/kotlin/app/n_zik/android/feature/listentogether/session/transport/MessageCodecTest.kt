// Ported from Metrolist (GPL-3.0, https://github.com/MetrolistGroup/Metrolist):
// app/src/test/kotlin/com/metrolist/music/listentogether/MessageCodecTest.kt

// Adapted to JUnit 5 and the app.n_zik.android.listentogether package.
package app.n_zik.android.feature.listentogether.session.transport

import app.n_zik.android.listentogether.proto.Listentogether
import com.google.protobuf.ByteString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertThrows
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.jupiter.api.Test

class MessageCodecTest {
    private val codec = MessageCodec(compressionEnabled = true)

    @Test
    fun `playback timing fields survive a protobuf round trip`() {
        val action =
            PlaybackActionPayload(
                action = PlaybackActions.PLAY,
                trackId = "track",
                position = 1_234L,
                serverTime = 9_000L,
                revision = 12L,
                capturedAtServerTime = 8_950L,
            )

        val (type, payload) = codec.decode(codec.encode(MessageTypes.PLAYBACK_ACTION, action))
        val decoded = codec.decodePayload(MessageTypes.SYNC_PLAYBACK, payload) as PlaybackActionPayload

        assertEquals(MessageTypes.PLAYBACK_ACTION, type)
        assertEquals(action.action, decoded.action)
        assertEquals(action.trackId, decoded.trackId)
        assertEquals(action.position, decoded.position)
        assertEquals(action.serverTime, decoded.serverTime)
        assertEquals(action.revision, decoded.revision)
        assertEquals(action.capturedAtServerTime, decoded.capturedAtServerTime)
    }

    @Test
    fun `timestamped ping is encoded and pong is decoded`() {
        val ping = PingPayload(clientTime = 1_000L, sequence = 3L)
        val (_, pingBytes) = codec.decode(codec.encode(MessageTypes.PING, ping))
        val encodedPing = Listentogether.PingPayload.parseFrom(pingBytes)
        assertEquals(1_000L, encodedPing.clientTime)
        assertEquals(3L, encodedPing.sequence)

        val pong =
            Listentogether.PongPayload
                .newBuilder()
                .setClientTime(1_000L)
                .setServerReceiveTime(10_000L)
                .setServerSendTime(10_001L)
                .setSequence(3L)
                .build()
        val envelope =
            Listentogether.Envelope
                .newBuilder()
                .setType(MessageTypes.PONG)
                .setPayload(ByteString.copyFrom(pong.toByteArray()))
                .build()
        val (type, pongBytes) = codec.decode(envelope.toByteArray())
        val decoded = codec.decodePayload(type, pongBytes) as PongPayload

        assertEquals(pong, decoded)
        assertTrue(decoded.serverSendTime >= decoded.serverReceiveTime)
    }

    private fun compressedEnvelope(bytes: ByteArray) = Listentogether.Envelope.newBuilder()
        .setType(MessageTypes.PONG)
        .setPayload(ByteString.copyFrom(bytes))
        .setCompressed(true)
        .build().toByteArray()

    @Test
    fun malformedCompressionDoesNotPassRawBytesToTheParser() {
        assertThrows(java.io.IOException::class.java) { codec.decode(compressedEnvelope(byteArrayOf(1, 2))) }
    }

    @Test
    fun expandedPayloadIsBoundedEvenWhenTheEnvelopeIsSmall() {
        fun compressed(extra: Boolean): ByteArray {
            val stream = ByteArrayOutputStream()
            GZIPOutputStream(stream).use { gzip ->
                val block = ByteArray(8192)
                repeat(MessageCodec.MAX_EXPANDED_BYTES / block.size) { gzip.write(block) }
                if (extra) gzip.write(1)
            }
            return compressedEnvelope(stream.toByteArray())
        }
        assertEquals(MessageCodec.MAX_EXPANDED_BYTES, codec.decode(compressed(false)).second.size)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(compressed(true)) }
    }
}
