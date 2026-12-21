package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import java.util.Base64

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ThemeSubmissionPackageTest {
    @Test
    fun `packages draft previews in gallery order and hashes the archived bytes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val gif = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")
        val uri = Uri.parse("content://app.n_zik.test/previews/cover.gif")
        val resolver = mockk<ContentResolver>()
        every { resolver.getType(uri) } returns "image/gif"
        every { resolver.openInputStream(uri) } answers { gif.inputStream() }
        val submissionContext = mockk<Context>()
        every { submissionContext.contentResolver } returns resolver
        val appearance = """{"schemaVersion":2,"categories":{"colors":{"palette":"dynamic","mode":"system"}}}"""
        val compatibility = StoreCompatibility(99)
        val slots = listOf("queue-dark", "player-dark")
        val (theme, files) = createThemeSubmissionPackage(
            submissionContext, appearance, compatibility, slots, slots.associateWith { uri.toString() },
            publishedPreviews = emptyMap(), existing = null, catalog = themeStoreCatalog(context, offline = true),
            previewLimit = slots.size, captionFor = { if (it == "queue-dark") "  Queue  " else "  " },
        ) { appearanceFile, gallery ->
            StoreTheme(
                2, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 1, "Local", "Theme", StoreAuthor(0, "local"),
                emptyList(), compatibility, appearanceFile, gallery,
            )
        }

        assertEquals(slots.map { "previews/$it.gif" }, theme.previews.map { it.path })
        assertEquals(listOf("queue", "player"), theme.previews.map { it.role })
        assertEquals(listOf("Queue", null), theme.previews.map { it.caption })
        theme.previews.forEach {
            assertArrayEquals(gif, files.getValue(it.path))
            assertEquals(gif.sha256(), it.sha256)
        }
        assertArrayEquals(appearance.encodeToByteArray(), files.getValue("appearance.json"))
        assertEquals(appearance.encodeToByteArray().sha256(), theme.appearance.sha256)
        assertEquals(theme, Json.decodeFromString(StoreTheme.serializer(), files.getValue("manifest.json").decodeToString()))
    }
}
