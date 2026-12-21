package app.n_zik.android.feature.settings.components.appearance.preview.catalog

import java.io.File
import java.io.IOException

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StorePreview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV1Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV2Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV3Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreImageLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorMedia
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeSubmissionRevision
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.themeSubmissionRevision

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ThemeStoreCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun creatorMetadataUsesTheSchemaUnicodeLimits() = runTest {
        val symbol = "\uD83C\uDFB5"
        var profile = CreatorProfile(1, 1, "Creator", symbol.repeat(60), symbol.repeat(280),
            CreatorMedia("github"), CreatorMedia("generated"))
        val store = ThemeStoreCatalog(folder.root) { path, _ ->
            val bytes = Json.encodeToString(profile).encodeToByteArray()
            if (path == "catalog/creators/index.json") {
                """{"schemaVersion":1,"creators":[{"githubId":1,"profileSha256":"${bytes.sha256()}"}]}""".encodeToByteArray()
            } else bytes
        }
        assertEquals(listOf(profile), store.creators())
        val valid = profile
        profile = valid.copy(displayName = valid.displayName + symbol)
        assertTrue(runCatching { store.creators() }.exceptionOrNull() is IllegalArgumentException)
        profile = valid.copy(bio = valid.bio + symbol)
        assertTrue(runCatching { store.creators() }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `verified creators fall back to the last validated list on disk`() = runTest {
        val offline = ThemeStoreCatalog(folder.root) { path, limit ->
            assertEquals("catalog/creators/verified.json", path)
            assertEquals(ThemeMetadataLimit, limit)
            throw IOException("Offline")
        }
        assertTrue(runCatching { offline.verifiedCreatorIds() }.exceptionOrNull() is IOException)

        var response = """{"schemaVersion":1,"githubIds":[12,34]}"""
        val online = ThemeStoreCatalog(folder.root) { path, limit ->
            assertEquals("catalog/creators/verified.json", path)
            assertEquals(ThemeMetadataLimit, limit)
            response.encodeToByteArray()
        }
        assertEquals(setOf(12L, 34L), online.verifiedCreatorIds())

        response = """{"schemaVersion":1,"githubIds":[56,56]}"""
        assertTrue(runCatching { online.verifiedCreatorIds() }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(setOf(12L, 34L), offline.verifiedCreatorIds())
    }

    @Test
    fun `custom creator media is cached and reused only when its hash matches`() = runTest {
        val image = byteArrayOf(1, 2, 3)
        val invalidImage = byteArrayOf(3, 2, 1)
        val asset = StoreFile("avatar.webp", image.sha256())
        val media = CreatorMedia("custom", asset)
        val profile = CreatorProfile(1, 12, "Creator", "Creator", "", media, CreatorMedia("generated"))
        val cached = File(folder.root, "${asset.sha256}.webp")
        var response = invalidImage
        val online = ThemeStoreCatalog(folder.root) { path, limit ->
            assertEquals("catalog/creators/12/avatar.webp?sha=${asset.sha256}", path)
            assertEquals(ThemeStoreImageLimit, limit)
            response
        }

        assertTrue(runCatching { online.creatorImage(profile, media) }.exceptionOrNull() is IllegalArgumentException)
        assertFalse(cached.exists())

        response = image
        assertEquals(cached, online.creatorImage(profile, media))
        assertArrayEquals(image, cached.readBytes())

        val offline = ThemeStoreCatalog(folder.root) { _, _ -> throw IOException("Offline") }
        assertEquals(cached, offline.creatorImage(profile, media))
        cached.writeBytes(invalidImage)
        assertTrue(runCatching { offline.creatorImage(profile, media) }.exceptionOrNull() is IOException)
    }

    @Test
    fun rejectedRefreshDoesNotReplaceValidatedCatalog() = runTest {
        val theme = StoreTheme(
            1, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 1, "Blurred Cover", "Theme",
            StoreAuthor(1, "N-Zik-Group"), listOf("artwork"),
            StoreCompatibility(null), StoreFile("appearance.json", "a".repeat(64)), emptyList(),
        )
        val manifest = Json.encodeToString(theme).encodeToByteArray()
        val index = """{"schemaVersion":1,"themes":[{"themeId":"${theme.themeId}","revision":1,"manifestSha256":"${manifest.sha256()}"}]}"""
        var response = manifest
        var offline = false
        val store = ThemeStoreCatalog(folder.root) { path, _ ->
            if (offline) throw IOException("Offline")
            if (path == "catalog/themes/index.json") index.encodeToByteArray() else response
        }
        assertNull(store.cached())
        val synced = store.refreshState()
        assertEquals(listOf(theme), synced.themes)
        assertTrue((synced.syncedAt ?: 0) > 0)

        response = Json.encodeToString(theme.copy(title = "Unverified")).encodeToByteArray()
        assertTrue(runCatching { store.refresh() }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(synced, store.cachedState())
        offline = true
        assertTrue(runCatching { store.refresh() }.exceptionOrNull() is IOException)
        assertEquals(synced, store.cachedState())
    }

    @Test
    fun refreshReadsTheNewManifestWhenPublicationMetadataChangesInPlace() = runTest {
        var theme = StoreTheme(
            1, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 1, "Blurred Cover", "Theme",
            StoreAuthor(1, "N-Zik-Group"), emptyList(),
            StoreCompatibility(null), StoreFile("appearance.json", "a".repeat(64)), emptyList(),
        )
        val manifestCache = mutableMapOf<String, ByteArray>()
        val store = ThemeStoreCatalog(folder.root) { path, _ ->
            val bytes = Json.encodeToString(theme).encodeToByteArray()
            if (path == "catalog/themes/index.json") {
                """{"schemaVersion":1,"themes":[{"themeId":"${theme.themeId}","revision":1,"manifestSha256":"${bytes.sha256()}"}]}""".encodeToByteArray()
            } else manifestCache.getOrPut(path) { bytes }
        }

        assertEquals(listOf(theme), store.refresh())
        theme = theme.copy(publishedOn = "2026-11-15")
        assertEquals(listOf(theme), store.refresh())
        assertEquals(2, manifestCache.size)
    }

    @Test
    fun v2UsesTrustedPreviewLimitAndRetainsItOffline() = runTest {
        val theme = StoreTheme(
            2, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 3, "Theme", "Theme", StoreAuthor(1, "Creator"),
            emptyList(), StoreCompatibility(99), StoreFile("appearance.json", "a".repeat(64)),
            List(80) { slot -> StorePreview("previews/player-$slot.webp", "other", "b".repeat(64)) },
        )
        val manifest = Json.encodeToString(theme).encodeToByteArray()
        val index = """{"schemaVersion":1,"previewLimit":80,"legacyMaxVersionCode":98,"themes":[
            {"themeId":"${theme.themeId}","revision":3,"manifestSha256":"${manifest.sha256()}"}
        ]}"""
        val bundled = """{"schemaVersion":1,"previewLimit":64,"legacyMaxVersionCode":98,"themes":[]}""".encodeToByteArray()
        var remoteIndex = index
        var offline = true
        val store = ThemeStoreCatalog(folder.root, appVersionCode = 99, bundledPolicy = { bundled }) { path, _ ->
            if (offline) throw IOException("Offline")
            when (path.substringBefore('?')) {
                ThemeCatalogV2Path -> remoteIndex.encodeToByteArray()
                "${theme.directory}manifest.json" -> manifest
                else -> error("Unexpected path $path")
            }
        }

        assertEquals(64, store.submissionPreviewLimit())
        offline = false
        assertEquals(80, store.submissionPreviewLimit())
        assertEquals(listOf(theme), store.refresh())
        remoteIndex = index.replace("\"previewLimit\":80", "\"previewLimit\":79")
        assertTrue(runCatching { store.refresh() }.exceptionOrNull() is IllegalArgumentException)
        remoteIndex = index.replace("\"previewLimit\":80", "\"previewLimit\":0")
        assertTrue(runCatching { store.submissionPreviewLimit() }.exceptionOrNull() is IllegalArgumentException)
        offline = true
        assertEquals(80, store.submissionPreviewLimit())
        assertEquals(listOf(theme), store.cached())
    }

    @Test
    fun missingV2IndexFallsBackToV1Only() = runTest {
        val paths = mutableListOf<String>()
        val store = ThemeStoreCatalog(folder.root, appVersionCode = 99) { path, _ ->
            paths += path
            when (path) {
                ThemeCatalogV2Path -> throw StoreFileNotFound()
                ThemeCatalogV1Path -> """{"schemaVersion":1,"themes":[]}""".encodeToByteArray()
                else -> error("Unexpected path $path")
            }
        }
        assertEquals(emptyList<StoreTheme>(), store.refresh())
        assertEquals(listOf(ThemeCatalogV2Path, ThemeCatalogV1Path), paths)
        assertEquals(emptyList<StoreTheme>(), store.cached())
    }

    @Test
    fun v3MergesCompatibleRevisionsAndFallsBackWhenItsIndexDisappears() = runTest {
        val legacy = StoreTheme(
            1, "99edc843-6a9b-5753-8e76-cc11fe9b3295", 1, "Legacy", "Theme", StoreAuthor(1, "Creator"),
            emptyList(), StoreCompatibility(98), StoreFile("appearance.json", "a".repeat(64)), emptyList(),
        )
        val v2Document = """{"schemaVersion":2,"categories":{"colors":{"palette":"dynamic","mode":"light"}}}"""
        val v2 = legacy.copy(
            schemaVersion = 2, revision = 2, compatibility = StoreCompatibility(99),
            appearance = StoreFile("appearance.json", v2Document.encodeToByteArray().sha256()),
            previews = listOf(StorePreview("previews/player-normal.webp", "player", "b".repeat(64))),
        )
        val future = v2.copy(
            schemaVersion = 3, revision = 3, compatibility = StoreCompatibility(102),
            previews = listOf(StorePreview("previews/player-normal.webp", "player", "c".repeat(64))),
        )
        val v3 = future.copy(
            themeId = "99999999-6a9b-5753-8e76-cc11fe9b3295",
            revision = 1,
            compatibility = StoreCompatibility(101),
        )
        val manifests = (listOf(legacy, v2, future, v3)).associateWith { Json.encodeToString(it).encodeToByteArray() }
        fun index(themes: List<StoreTheme>, modern: Boolean): ByteArray {
            val entries = themes.joinToString(",") { theme ->
                """{"themeId":"${theme.themeId}","revision":${theme.revision},"manifestSha256":"${manifests.getValue(theme).sha256()}"}"""
            }
            val policy = if (modern) ""","previewLimit":80,"legacyMaxVersionCode":98""" else ""
            return """{"schemaVersion":1,"themes":[$entries]$policy}""".encodeToByteArray()
        }
        var legacyAvailable = true
        var v3Available = true
        fun fetch(path: String): ByteArray = when (val canonical = path.substringBefore('?')) {
            ThemeCatalogV1Path -> if (legacyAvailable) index(listOf(legacy), modern = false) else throw StoreFileNotFound()
            ThemeCatalogV2Path -> index(listOf(v2), modern = true)
            ThemeCatalogV3Path -> if (v3Available) index(listOf(future, v3), modern = true) else throw StoreFileNotFound()
            "${v2.directory}appearance.json" -> v2Document.encodeToByteArray()
            else -> manifests.getValue(manifests.keys.single { "${it.directory}manifest.json" == canonical })
        }

        val catalog = ThemeStoreCatalog(folder.root, appVersionCode = 101) { path, _ -> fetch(path) }
        val legacyClient = ThemeStoreCatalog(folder.newFolder("legacy"), appVersionCode = 100) { path, _ -> fetch(path) }
        assertEquals(listOf(v2), legacyClient.refresh())
        val revisions = legacyClient.refreshForEditing()
        assertEquals(listOf(future, v3, v2, legacy), revisions)
        assertEquals(revisions, legacyClient.cachedForEditing())
        val edit = themeSubmissionRevision(revisions, v2.themeId, creatorId = 1L, appVersionCode = 100)
        val base = requireNotNull(edit.editBase)
        assertEquals(v2, base)
        assertEquals(v2Document, legacyClient.download(base))
        assertEquals(v2.previews, base.previews)
        assertEquals(4, edit.nextRevision)
        assertEquals(ThemeSubmissionRevision(future, 4),
            themeSubmissionRevision(revisions, v2.themeId, creatorId = 1L, appVersionCode = 102))
        assertEquals(ThemeSubmissionRevision(null, 4),
            themeSubmissionRevision(revisions, v2.themeId, creatorId = 2L, appVersionCode = 100))
        assertEquals(listOf(v2, v3), catalog.refresh())
        assertEquals(listOf(v2, v3), catalog.cached())
        legacyAvailable = false
        assertEquals(listOf(v2, v3), catalog.refresh())
        assertEquals(listOf(v2, v3), catalog.cached())
        v3Available = false
        assertEquals(listOf(v2), catalog.refresh())
        assertEquals(listOf(v2), catalog.cached())
    }

    @Test
    fun newProfileHasNoDownloadsOrFollows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val library = ThemeStoreLibrary(context.getSharedPreferences("emptyStore", Context.MODE_PRIVATE))
        assertTrue(library.downloads().isEmpty())
        assertTrue(library.follows().isEmpty())
    }
}
