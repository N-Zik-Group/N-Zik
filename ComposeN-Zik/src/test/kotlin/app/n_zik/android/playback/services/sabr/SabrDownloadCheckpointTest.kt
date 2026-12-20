package app.n_zik.android.playback.services.sabr

import java.io.IOException

import androidx.media3.common.util.UnstableApi
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.chunk
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSourceTestFixtures.renewalBootstrap

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
class SabrDownloadCheckpointTest {
    @get:Rule val folder = TemporaryFolder()
    private val init = chunk(0, "a", initialization = true)
    private val anchor = chunk(1, "bc", 2_000).copy(sequenceNumber = 1, durationMs = 3_000L)
    private val tail = chunk(3, "de", 5_000).copy(sequenceNumber = 2, durationMs = 5_000L)

    private fun capture(owner: String = "current", revision: Long = 123) =
        checkNotNull(SabrDurableCapture.create(
            folder.root, Format("abcdefghijk", 251, "audio/webm"), renewalBootstrap(revision),
            "HIGH", 5L, "key", owner,
        ))

    private fun save() {
        capture().use {
            it.append(init)
            it.append(anchor)
        }
    }

    @Test
    fun `new contiguous bytes cannot restart the timeline after a verified replay`() {
        val first = chunk(1, "b", 0).copy(sequenceNumber = 1, durationMs = 5_000L)
        val second = chunk(2, "c", 5_000).copy(sequenceNumber = 2, durationMs = 5_000L)
        capture().use {
            it.append(init)
            it.append(first)
            it.append(second)
            assertFalse(it.append(first))
            val regression = chunk(3, "de", 0).copy(sequenceNumber = 3, durationMs = 5_000L)
            assertThrows(IOException::class.java) { it.append(regression) }
        }
        assertEquals(0, folder.root.listFiles()?.size)
    }

    @Test
    fun `a reopened capture validates the original init and segment before appending`() {
        save()
        capture().use {
            assertEquals(1_000L, it.resumeTimeMs)
            assertFalse(it.append(init))
            assertFalse(it.append(anchor))
            it.append(tail)
            it.finish { file -> assertEquals("abcde", file.readText()) }.close()
        }
        assertEquals(0, folder.root.listFiles()?.size)
    }

    @Test
    fun `a segment overlapping its predecessor verifies the entire replay and resumes from its suffix`() {
        val overlapping = chunk(2, "cde", 5_000).copy(sequenceNumber = 2, durationMs = 5_000L)
        capture().use {
            it.append(init)
            it.append(anchor)
            it.append(overlapping)
        }
        capture().use {
            assertEquals(4_000L, it.resumeTimeMs)
            it.append(init)
            assertFalse(it.append(overlapping))
            it.finish { file -> assertEquals("abcde", file.readText()) }.close()
        }
    }

    @Test
    fun `changed bytes in the overlap before the recorded suffix reject the replay`() {
        val overlapping = chunk(2, "cde", 5_000).copy(sequenceNumber = 2, durationMs = 5_000L)
        capture().use {
            it.append(init)
            it.append(anchor)
            it.append(overlapping)
        }
        capture().use {
            it.append(init)
            assertThrows(IOException::class.java) { it.append(overlapping.copy(data = "Xde".encodeToByteArray())) }
        }
        assertEquals(0, folder.root.listFiles()?.size)
    }

    @Test
    fun `low space leaves a restored checkpoint available for a later retry`() {
        save()
        assertThrows(IOException::class.java) {
            SabrDurableCapture.create(
                folder.root, Format("abcdefghijk", 251, "audio/webm"), renewalBootstrap(123),
                "HIGH", 5L, "key", "current", usableSpace = { 0L },
            )
        }
        capture().use {
            assertEquals(1_000L, it.resumeTimeMs)
            it.append(init)
            it.append(anchor)
            it.append(tail)
            it.finish { file -> assertEquals("abcde", file.readText()) }.close()
        }
    }

    @Test
    fun `a changed owner revision or damaged prefix starts empty`() {
        save()
        capture(owner = "other").use { assertEquals(0L, it.resumeTimeMs) }
        save()
        capture(revision = 456).use { assertEquals(0L, it.resumeTimeMs) }
        save()
        folder.root.listFiles().orEmpty().single { it.extension == "part" }.writeText("abX")
        capture().use { assertEquals(0L, it.resumeTimeMs) }
    }

    @Test
    fun `a skipped or incompatible resume boundary rejects the stage`() {
        for (invalid in listOf(tail, anchor.copy(sequenceNumber = 4), anchor.copy(data = "xy".encodeToByteArray()))) {
            save()
            capture().use {
                it.append(init)
                assertThrows(IOException::class.java) { it.append(invalid) }
            }
            assertEquals(0, folder.root.listFiles()?.size)
        }
    }

    @Test
    fun `a changed file fails the final digest`() {
        capture().use {
            it.append(init)
            it.append(anchor)
            it.append(tail)
            assertThrows(IOException::class.java) { it.finish { file -> file.writeText("abcdf") } }
        }
    }
}
