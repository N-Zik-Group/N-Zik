package app.n_zik.android.feature.library.songs.dialog.metadata

import java.io.File

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import app.n_zik.android.models.Song

class MetadataArtifactTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `encodes opus as ogg and keeps the artifact only for pending permission`() {
        val original = File(folder, "track.opus").also { it.writeText("audio") }
        val request = MetadataSaveRequest(
            Song("local:1", "Song", "Artist", null, null), "base", 1, original.path, emptyList(), null,
        )
        val artifact = MetadataArtifact(folder, original)
        val session = mockk<FFmpegSession>()
        every { session.returnCode } returns ReturnCode(0)
        var arguments = emptyList<String>()
        mockkStatic(FFmpegKit::class)
        try {
            every { FFmpegKit.executeWithArguments(any()) } answers {
                arguments = firstArg<Array<String>>().toList()
                File(arguments.last()).writeBytes(original.readBytes())
                session
            }

            val encoded = artifact.encode(request, replaceCover = false, mediaStoreUri = null)
            assertEquals("ogg", encoded.extension)
            assertEquals(
                listOf("-y", "-nostdin", "-i", original.absolutePath, "-map", "0:a", "-c:a", "copy", encoded.absolutePath),
                arguments,
            )
            assertArrayEquals(original.readBytes(), encoded.readBytes())
            artifact.release(retainedForPermission = true)
            assertTrue(encoded.isFile)
            artifact.release(retainedForPermission = false)
            assertFalse(encoded.exists())
        } finally {
            artifact.release(retainedForPermission = false)
            unmockkStatic(FFmpegKit::class)
        }
    }
}
