package app.n_zik.android.core.security.potoken

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PoTokenAttestationTest {
    @Test
    fun `only the current account and current app tokens identify the rejected attestation`() {
        val owner = Any()
        val attestation = PoTokenAttestation().apply {
            this.owner = owner
            record("video", "AQ==", "Ag==")
        }

        assertTrue(attestation.matches(owner, "video", byteArrayOf(1)))
        assertTrue(attestation.matches(owner, "video", byteArrayOf(2)))
        assertFalse(attestation.matches(Any(), "video", byteArrayOf(2)))
        assertFalse(attestation.matches(owner, "other", byteArrayOf(2)))
        assertFalse(attestation.matches(owner, "video", byteArrayOf(3)))

        attestation.record("video", "BA==", "BQ==")
        assertFalse(attestation.matches(owner, "video", byteArrayOf(2)))
        assertTrue(attestation.matches(owner, "video", byteArrayOf(5)))
        attestation.reset()
        assertFalse(attestation.matches(owner, "video", byteArrayOf(5)))
    }
}
