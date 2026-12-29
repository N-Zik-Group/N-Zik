package app.n_zik.android.feature.settings.components.appearance.preview.catalog

import java.io.File

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.settings.appearance.preview.archive.bundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.parseCatalogEntries
import app.n_zik.android.components.settings.appearance.preview.catalog.parseCatalogThemeAppearance
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.validateCatalog
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.feature.player.components.actions.defaultPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.readPlayerActionBarTopSlots
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceForPublication
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.store.applyTo
import app.n_zik.android.feature.settings.components.appearance.preview.store.selectedSettings
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OfficialThemeCatalogAuditTest {
    private fun catalogDirectory(): File {
        val catalogPath = System.getenv("NZIK_OFFICIAL_THEME_CATALOG")
        assumeTrue("Set NZIK_OFFICIAL_THEME_CATALOG to the Theme Store checkout's catalog directory", catalogPath != null)
        return File(requireNotNull(catalogPath))
    }

    @Test
    fun `indexed and archived revisions migrate to V3 and return to Stock without losing undo`() {
        val themes = catalogDirectory().resolve("themes")
        val indexed = listOf("index.json", "index-v2.json", "index-v3.json").flatMapIndexed { index, name ->
            val schema = index + 1
            val source = themes.resolve(name).readText()
            val entries = parseCatalogEntries(source, schema)
            assertTrue(name, entries.isNotEmpty())
            val directories = entries.map { themes.resolve("${it.themeId}/${it.revision}") }
            validateCatalog(source, directories.map { it.resolve("manifest.json").readText() }, schema)
            directories
        }.toSet()
        val revisions = themes.walkTopDown().maxDepth(3)
            .filter { it.name == "manifest.json" }
            .map { requireNotNull(it.parentFile) }.toSet()
        assertTrue(revisions.containsAll(indexed))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = context.getSharedPreferences("catalog-profile", Context.MODE_PRIVATE)
        val glass = context.getSharedPreferences("catalog-glass", Context.MODE_PRIVATE)
        val app = context.getSharedPreferences("catalog-app", Context.MODE_PRIVATE)
        val stores = listOf(profile, glass, app)
        stores.forEach { it.edit().clear().putString("unrelated", "keep").commit() }
        val before = stores.map { it.all }
        val resets = listOf(100, 101).associateWith { version ->
            val saved = bundledDefaultTheme(context, previewMetadata = emptyList(), versionCode = version)
            val doc = saved.document
            val stock = StoreAppearance(doc, doc.length, parseThemeAppearance(doc).toStoreGroups())
            requireNotNull(stock.selectedSettings(requireNotNull(saved.theme), version, stock.groups.keys, bundled = true))
        }
        for (directory in revisions) {
            val name = directory.relativeTo(themes).path
            val theme = parseStoreTheme(directory.resolve("manifest.json").readText())
            val bytes = directory.resolve("appearance.json").readBytes()
            assertEquals(name, theme.appearance.sha256, bytes.sha256())
            val source = bytes.decodeToString()
            val parsed = parseCatalogThemeAppearance(theme, source)
            val published = requireNotNull(themeAppearanceForPublication(source, ThemeAppearanceV3)) { name }
            assertFalse(name, "statsfornerds" in published || "statsExpanded" in published)
            assertEquals(name, parsed.keys, parseThemeAppearance(published).keys)
            val groups = parsed.toStoreGroups()
            val appearance = StoreAppearance(source, bytes.size, groups)
            val minimum = requireNotNull(theme.compatibility.minVersionCode)
            val selected = requireNotNull(appearance.selectedSettings(theme, minimum, groups.keys)) { name }
            val undo = selected.applyTo(profile, glass, app)
            val applied = stores.map { it.all }
            assertTrue(name, applied != before)
            for ((version, reset) in resets) {
                if (version < minimum) continue
                val revert = reset.applyTo(profile, glass, app)
                assertEquals("$name to Stock $version", defaultPlayerActionBarTopSlots, readPlayerActionBarTopSlots(profile))
                stores.forEach { assertEquals(name, "keep", it.getString("unrelated", null)) }
                revert()
                assertEquals(name, applied, stores.map { it.all })
            }
            undo()
            assertEquals(name, before, stores.map { it.all })
        }
    }

    @Test fun `official v2 themes apply and undo over every palette mode and Glass toggle`() {
        val catalog = catalogDirectory()
        val officialIds = Json.parseToJsonElement(catalog.resolve("creators/verified.json").readText())
            .jsonObject.getValue("githubIds").jsonArray.map { it.jsonPrimitive.int }.toSet()
        val entries = Json.parseToJsonElement(catalog.resolve("themes/index-v2.json").readText())
            .jsonObject.getValue("themes").jsonArray
        val documents = entries.mapNotNull { entry ->
            val fields = entry.jsonObject
            val id = fields.getValue("themeId").jsonPrimitive.content
            val revision = fields.getValue("revision").jsonPrimitive.int
            val directory = catalog.resolve("themes/$id/$revision")
            val manifest = Json.parseToJsonElement(directory.resolve("manifest.json").readText()).jsonObject
            val author = manifest.getValue("author").jsonObject.getValue("githubId").jsonPrimitive.int
            if (author !in officialIds) return@mapNotNull null
            val minimum = manifest.getValue("compatibility").jsonObject.getValue("minVersionCode").jsonPrimitive.int
            val title = manifest.getValue("title").jsonPrimitive.content
            Triple(title, minimum, directory.resolve("appearance.json").readText())
        } + Triple("N-Zik stock", ThemeAppearanceV2MinimumVersionCode, defaultThemeAppearanceDocument())
        assertTrue("Official themes must exist in the local catalog", documents.size > 1)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = context.getSharedPreferences("official-audit-profile", Context.MODE_PRIVATE)
        val glass = context.getSharedPreferences("official-audit-glass", Context.MODE_PRIVATE)
        val app = context.getSharedPreferences("official-audit-app", Context.MODE_PRIVATE)
        for ((title, minimum, source) in documents) {
            val groups = parseThemeAppearance(source, allowEmptyCategories = false, advertisedMinVersionCode = minimum)
                .toStoreGroups()
            val appearance = StoreAppearance(source, source.length, groups)
            val selected = requireNotNull(appearance.selectedSettings(StoreCompatibility(minimum), 100, groups.keys))
            for (mode in ColorPaletteMode.entries) for (enabled in listOf(false, true)) {
                profile.edit().clear().putString(colorPaletteModeKey, mode.name).commit()
                glass.edit().clear().putBoolean(glassEnabledKey, enabled).commit()
                app.edit().clear().putString("outside_theme", "preserved").commit()
                val before = listOf(profile, glass, app).map { it.all }
                val undo = selected.applyTo(profile, glass, app)
                assertEquals(title, "preserved", app.getString("outside_theme", null))
                assertTrue("$title must apply at least one published preference", before != listOf(profile, glass, app).map { it.all })
                undo()
                assertEquals("$title/$mode/Glass=$enabled", before, listOf(profile, glass, app).map { it.all })
            }
        }
    }

    @Test fun `published v3 appearances and Stock survive read apply and re-export`() {
        val catalog = catalogDirectory()
        val entries = Json.parseToJsonElement(catalog.resolve("themes/index-v3.json").readText())
            .jsonObject.getValue("themes").jsonArray
        assertTrue(entries.isNotEmpty())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = context.getSharedPreferences("v3-audit-profile", Context.MODE_PRIVATE)
        val glass = context.getSharedPreferences("v3-audit-glass", Context.MODE_PRIVATE)
        val app = context.getSharedPreferences("v3-audit-app", Context.MODE_PRIVATE)
        val documents = entries.map { entry ->
            val fields = entry.jsonObject
            val id = fields.getValue("themeId").jsonPrimitive.content
            val revision = fields.getValue("revision").jsonPrimitive.int
            val directory = catalog.resolve("themes/$id/$revision")
            val manifest = Json.parseToJsonElement(directory.resolve("manifest.json").readText()).jsonObject
            val minimum = manifest.getValue("compatibility").jsonObject.getValue("minVersionCode").jsonPrimitive.int
            Triple(id, minimum, directory.resolve("appearance.json").readText())
        } + bundledDefaultTheme(context, previewMetadata = emptyList(), versionCode = 101).let {
            Triple("Stock", 101, it.document)
        }
        for ((name, minimum, source) in documents) {
            val parsed = parseThemeAppearance(source, allowEmptyCategories = false, advertisedMinVersionCode = minimum)
            val exported = requireNotNull(themeAppearanceForPublication(source, ThemeAppearanceV3))
            assertEquals(name, parsed, parseThemeAppearance(exported, allowEmptyCategories = false, advertisedMinVersionCode = minimum))
            val groups = parsed.toStoreGroups()
            val appearance = StoreAppearance(source, source.length, groups)
            val selected = requireNotNull(appearance.selectedSettings(StoreCompatibility(minimum), 101, groups.keys))
            val before = listOf(profile, glass, app).map { it.all }
            val undo = selected.applyTo(profile, glass, app)
            assertTrue("$name must apply its appearance", before != listOf(profile, glass, app).map { it.all })
            undo()
            assertEquals(name, before, listOf(profile, glass, app).map { it.all })
        }
    }
}
