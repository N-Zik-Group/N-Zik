package app.n_zik.android.core.rescue.files

import java.io.File

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir

import app.n_zik.android.core.rescue.snapshot.ProfileStateMockEnvironment

internal abstract class RescueFilesProfileStateTestBase {
    @TempDir
    lateinit var tmp: File

    protected lateinit var filesDir: File
    protected lateinit var context: Context
    protected lateinit var resolver: ContentResolver
    protected val stateUri = mockk<Uri>()

    // The real profile_preferences store, backed by an in-memory map.
    protected val store = mutableMapOf<String, Any?>()

    private val editor = ProfileStateMockEnvironment.profileStateEditor(store)

    @BeforeEach
    fun setup() {
        filesDir = File(tmp, "files").apply { mkdirs() }
        val prefs = ProfileStateMockEnvironment.profileStatePreferences(editor, store)
        resolver = mockk()
        context = mockk()
        ProfileStateMockEnvironment.wireProfileStateContext(tmp, filesDir, resolver, context, prefs)
    }

    protected val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2)
    protected val notJpeg = "not a jpeg".toByteArray()
}
