package app.n_zik.android.feature.library.playlists.dialog

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import io.mockk.every
import io.mockk.mockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ImportPlaylistDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `import rejects internal markers and accepts a corrected title`() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val imports = mutableListOf<String>()
        lateinit var dialog: ImportPlaylistDialog
        compose.setContent { dialog = ImportPlaylistDialog(initialValue = "Source") { imports.add(it) } }

        mockkStatic(::appTextResources) {
            every { appTextResources() } returns resources
            compose.runOnIdle {
                dialog.showDialog()
                for ((name, message) in listOf(
                    " Pinned:Essai " to R.string.playlist_name_reserved_prefix,
                    "rewind-alltime" to R.string.playlist_name_reserved,
                    " pinned:Rewind-monthly:202611 " to R.string.playlist_name_reserved,
                )) {
                    dialog.onSet(name)
                    assertEquals(resources.getString(message), dialog.errorMessage)
                    assertTrue(dialog.isActive)
                    assertTrue(imports.isEmpty())
                }
                dialog.onSet("Rewind November 2026")
                assertEquals(listOf("Rewind November 2026"), imports)
                assertFalse(dialog.isActive)
            }
        }
    }

    @Test
    fun `opening and reopening uses the latest source title without overwriting an open draft`() {
        val sourceTitle = mutableStateOf("")
        lateinit var dialog: ImportPlaylistDialog
        compose.setContent {
            val importDialog = ImportPlaylistDialog(initialValue = sourceTitle.value) {}
            SideEffect { dialog = importDialog }
        }

        compose.runOnIdle { sourceTitle.value = "Podcast title" }
        compose.runOnIdle {
            dialog.onShortClick()
            assertTrue(dialog.isActive)
            assertEquals("Podcast title", dialog.value.text)
            dialog.value = TextFieldValue("Draft")
            sourceTitle.value = "Updated podcast title"
        }
        compose.runOnIdle {
            assertEquals("Draft", dialog.value.text)
            dialog.hideDialog()
            assertFalse(dialog.isActive)
            dialog.onShortClick()
            assertTrue(dialog.isActive)
            assertEquals("Updated podcast title", dialog.value.text)
        }
    }
}
