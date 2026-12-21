package app.n_zik.android.core.rescue.process

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class RescueProcessTest {
    private fun flagFile(dir: File) = File(dir, RescueProcess.KILL_REQUEST_FLAG_NAME)

    // Consume without a pending request

    @Test
    fun `consuming without a pending flag returns false and creates nothing`(@TempDir tmp: File) {
        assertFalse(RescueProcess.consumeKillRequestFlag(tmp))
        assertFalse(flagFile(tmp).exists())
        assertFalse(File(flagFile(tmp).path + ".consumed").exists())
    }

    // Write + consume

    @Test
    fun `writing a flag then consuming it removes it and returns true`(@TempDir tmp: File) {
        val flag = RescueProcess.writeKillRequestFlag(tmp, "rescue pid=42 at=123456")
        assertTrue(flag.exists())
        assertEquals("rescue pid=42 at=123456", flag.readText())

        assertTrue(RescueProcess.consumeKillRequestFlag(tmp))
        assertFalse(flag.exists(), "the consumed flag must be gone")
        assertFalse(
            File(flag.path + ".consumed").exists(),
            "the parking file must not survive the consumption"
        )
    }

    @Test
    fun `consuming twice is idempotent so a failed kill cannot loop`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "once")

        assertTrue(RescueProcess.consumeKillRequestFlag(tmp), "the first consume must see the request")
        assertFalse(
            RescueProcess.consumeKillRequestFlag(tmp),
            "the second consume must not re-trigger the kill (no kill loop)"
        )
    }

    @Test
    fun `an empty flag is still consumed, only the log payload is affected`(@TempDir tmp: File) {
        flagFile(tmp).writeText("")

        assertTrue(RescueProcess.consumeKillRequestFlag(tmp))
        assertFalse(flagFile(tmp).exists())
    }

    // Re-request and overwrite

    @Test
    fun `a new request after consumption creates a fresh pending flag`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "first")
        assertTrue(RescueProcess.consumeKillRequestFlag(tmp))

        RescueProcess.writeKillRequestFlag(tmp, "second")
        val flag = flagFile(tmp)
        assertTrue(flag.exists())
        assertEquals("second", flag.readText())
        assertTrue(RescueProcess.consumeKillRequestFlag(tmp))
        assertFalse(flag.exists())
    }

    @Test
    fun `writing twice overwrites the previous request`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "stale")
        RescueProcess.writeKillRequestFlag(tmp, "fresh")

        val flag = flagFile(tmp)
        assertTrue(flag.exists())
        assertEquals("fresh", flag.readText())
        assertFalse(
            File(flag.path + ".tmp").exists(),
            "the temp file must not survive the write"
        )
        assertTrue(RescueProcess.consumeKillRequestFlag(tmp))
        assertFalse(flag.exists())
    }

    // Cancel (main process observed dead: the request is moot)

    @Test
    fun `cancelling without a pending flag is a no-op`(@TempDir tmp: File) {
        RescueProcess.cancelKillRequestFlag(tmp)
        assertFalse(flagFile(tmp).exists())
    }

    @Test
    fun `cancelling removes a pending flag so the next launch does not self-kill`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "pending")

        RescueProcess.cancelKillRequestFlag(tmp)

        assertFalse(flagFile(tmp).exists(), "the discarded flag must not leak into the next launch")
        assertFalse(RescueProcess.consumeKillRequestFlag(tmp))
    }

    @Test
    fun `cancelling also clears a leftover parking file from an interrupted consumption`(@TempDir tmp: File) {
        flagFile(tmp).writeText("pending")
        // Simulates a consumption that died between the rename and the delete.
        File(flagFile(tmp).path + ".consumed").writeText("pending")
        flagFile(tmp).renameTo(File(flagFile(tmp).path + ".consumed"))

        RescueProcess.cancelKillRequestFlag(tmp)

        assertFalse(flagFile(tmp).exists())
        assertFalse(File(flagFile(tmp).path + ".consumed").exists())
    }

    // Nonce verification (hot-kill sender check)

    @Test
    fun `flagNonce returns the nonce embedded in a requestKillMain-style payload`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "nonce=abc-123 rescue pid=1 at=2")

        assertEquals("abc-123", RescueProcess.flagNonce(tmp))
    }

    @Test
    fun `flagNonce returns null when there is no pending flag`(@TempDir tmp: File) {
        assertNull(RescueProcess.flagNonce(tmp))
    }

    @Test
    fun `flagNonce returns null for a flag that carries no nonce token`(@TempDir tmp: File) {
        flagFile(tmp).writeText("")

        assertNull(RescueProcess.flagNonce(tmp))
    }

    @Test
    fun `flagNonce on a legacy pre-nonce payload returns null so it can never match`(@TempDir tmp: File) {
        flagFile(tmp).writeText("rescue pid=42 at=123456")

        assertNull(RescueProcess.flagNonce(tmp))
    }

    @Test
    fun `a matching nonce consumes the pending flag`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "nonce=abc-123 rescue pid=1 at=2")

        assertTrue(RescueProcess.consumeKillRequestIfNonceMatches(tmp, "abc-123"))
        assertFalse(flagFile(tmp).exists(), "the consumed flag must be gone")
    }

    @Test
    fun `a wrong nonce is refused and the pending flag stays`(@TempDir tmp: File) {
        RescueProcess.writeKillRequestFlag(tmp, "nonce=abc-123 rescue pid=1 at=2")

        assertFalse(RescueProcess.consumeKillRequestIfNonceMatches(tmp, "evil-nonce"))
        assertTrue(
            flagFile(tmp).exists(),
            "a refused broadcast must leave the pending request intact"
        )
    }

    @Test
    fun `a missing flag is refused and creates nothing`(@TempDir tmp: File) {
        assertFalse(RescueProcess.consumeKillRequestIfNonceMatches(tmp, "abc-123"))
        assertFalse(flagFile(tmp).exists())
        assertFalse(File(flagFile(tmp).path + ".consumed").exists())
    }

}
