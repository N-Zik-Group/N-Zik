package app.n_zik.android.feature.settings.components.appearance.preview.downloads

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadedThemeSectionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `downloads retain search semantics and invalidate order access and profile changes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("downloadOrder", Context.MODE_PRIVATE)
        val other = context.getSharedPreferences("otherDownloadOrder", Context.MODE_PRIVATE)
        val library = mutableStateOf(ThemeStoreLibrary(prefs))
        fun row(name: String, id: Long, tags: List<String> = emptyList()): SavedTheme {
            val theme = StoreTheme(
                3, "id-$id", 1, name, "Theme", StoreAuthor(id, "author-$id"), tags, StoreCompatibility(101),
                StoreFile("appearance.json", "0".repeat(64)), emptyList(),
            )
            return SavedTheme(name, "{}", theme)
        }
        val stock = row("Stock", 1)
        val a = row("Cafe\u0301", 2, listOf("Glass Effect", "Dark Mode"))
        val b = row("Another", 3, listOf("dark", "Minimalistic"))
        val imported = SavedTheme("Local", "local", imported = true)
        val rows = mutableStateOf(listOf(a, b, imported, a), neverEqualPolicy())
        val term = mutableStateOf("")
        val verified = mutableStateOf(emptySet<Long>())
        val tags = mutableStateOf(emptyList<String>())
        val version = mutableStateOf(0)
        val section = mutableStateOf<ThemeStoreSection?>(null)
        val store = ThemeStoreSection.DownloadedStore
        val official = ThemeStoreSection.DownloadedOfficial
        lateinit var result: DownloadedThemeSections
        compose.setContent {
            result = rememberDownloadedThemeSections(
                library.value, stock, rows.value, emptyList(), verified.value, section.value, term.value,
                "previously-removed", tags.value, version.value,
            )
        }
        val original = compose.runOnIdle {
            assertEquals(listOf("glass", "dark", "minimal"), result.tags)
            assertEquals(listOf(a, b), result.groups[store])
            assertEquals(listOf(stock), result.groups[ThemeStoreSection.Stock])
            assertEquals(listOf(imported), result.groups[ThemeStoreSection.Imported])
            rows.value = rows.value.toList()
            result
        }
        compose.runOnIdle {
            assertSame(original, result)
            prefs.edit().putLong("themeStore.savedAt." + b.id, 100L).apply()
            version.value++
        }
        compose.runOnIdle {
            assertEquals(listOf(b, a), result.groups[store])
            library.value = ThemeStoreLibrary(other)
        }
        compose.runOnIdle {
            assertNotSame(original, result)
            assertEquals(listOf(a, b), result.groups[store])
            term.value = "  CAFÉ "
            verified.value = setOf(2L)
        }
        compose.runOnIdle {
            assertEquals(mapOf(official to listOf(a)), result.groups)
            term.value = ""
            tags.value = listOf("glass", "dark", "removed")
        }
        compose.runOnIdle {
            assertEquals(listOf("glass", "dark"), result.selectedTags)
            assertEquals(mapOf(official to listOf(a)), result.groups)
            section.value = store
        }
        compose.runOnIdle {
            assertTrue(result.groups.isEmpty())
            rows.value = listOf(b)
        }
        compose.runOnIdle { assertEquals(mapOf(store to listOf(b)), result.groups) }
    }
}
