package app.n_zik.android.feature.recognition

import java.security.MessageDigest
import java.util.Random

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShazamSignatureTest {
    @Test
    fun `peak spreading preserves the reference signature across ring wraparound`() {
        val random = Random(785L)
        val pcm = ShortArray(40000) { random.nextInt().toShort() }
        val uri = ShazamSignature().safeCreate(pcm)
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray())
        assertEquals(
            "aca791b140cac1ba75e53d217601060dd2d77f8c057acb565c29c4e4cb0ab6a0",
            digest.joinToString("") { "%02x".format(it) },
        )
    }
}
