package app.n_zik.android.feature.settings.components.appearance.preview.archive

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

import android.app.Application
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionResult
import app.n_zik.android.components.settings.appearance.preview.archive.bindRestoredStoreThemes
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.components.settings.appearance.preview.archive.prepareSelectedThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.readRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.readThemeCollectionIndex
import app.n_zik.android.components.settings.appearance.preview.archive.restoreRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.restoreThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.withThemeCollection
import app.n_zik.android.components.settings.appearance.preview.archive.writeRescueThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.writeStagedThemeArchive
import app.n_zik.android.components.settings.appearance.preview.archive.writeThemeCollectionArchive
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeDocumentLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.parseStoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreOrigin
import app.n_zik.android.components.settings.appearance.preview.submissions.SubmissionPreviewLimit
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.invalidateProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.lyricsSizeKey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.design.glass.policy.glassBlurKey
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.store.applyTo
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeCollectionArchiveTest : ThemeArchiveFixture() {
    private val library = ThemeStoreLibrary(context.getSharedPreferences("restored-themes", Context.MODE_PRIVATE))

    @Test
    fun backupRestoresSelectedLocalAndStoreThemesWithoutOverwritingTheSameId() = runBlocking {
        val first = theme("12345678-1111-2222-3333-123456789012")
        val second = theme("12345678-1111-2222-3333-123456789013")
        val online = theme("12345678-1111-2222-3333-123456789014", imported = false)
        val backup = export(first, second, online)
        val entries = readThemeCollectionIndex(context, backup.inputStream())
        val onlineCopyId = entries.single { it.id !in setOf(first.id, second.id) }.id
        val onlineTheme = requireNotNull(online.theme)
        assertEquals(3, entries.size)

        library.save(first.copy(name = "Edited locally"))
        assertEquals(
            ThemeCollectionResult(imported = 1, skipped = 1),
            restoreThemeCollection(context, backup.inputStream(), library, setOf(first.id, onlineCopyId)),
        )
        assertEquals("Edited locally", library.download(first.id)?.name)
        assertNull(library.download(second.id))
        assertNull(library.download(online.id))
        val restored = requireNotNull(library.download(onlineCopyId))
        assertTrue(restored.imported)
        assertEquals(ThemeStoreOrigin(onlineTheme.themeId, 1), restored.storeOrigin)
        assertEquals(onlineTheme.previews, restored.theme?.previews)
        assertArrayEquals(preview, themeArchivePreviewFile(context, onlineTheme.previews.first()).readBytes())

        assertEquals(0, bindRestoredStoreThemes(library, listOf(onlineTheme.copy(title = "Different"))))
        assertEquals(1, bindRestoredStoreThemes(library, listOf(onlineTheme)))
        assertEquals(online, library.download(online.id))
        assertNull(library.download(onlineCopyId))
    }

    @Test
    fun legacyMinimumIsRaisedOnImportAndExportWithoutLosingTheTrustedStoreOrigin() = runBlocking {
        val current = theme("12345678-1111-2222-3333-123456789019", imported = false)
        val legacyTheme = requireNotNull(current.theme).copy(compatibility = StoreCompatibility(96))
        val legacy = current.copy(theme = legacyTheme)
        val archive = export(legacy)
        val manifests = zipFiles(archive).filterKeys { it.endsWith("manifest.json") }.values
        assertEquals(97, Json.decodeFromString<StoreTheme>(manifests.single().decodeToString()).compatibility.minVersionCode)
        val entry = readThemeCollectionIndex(context, archive.inputStream()).single()
        assertEquals(ThemeCollectionResult(1, 0), restoreThemeCollection(context, archive.inputStream(), library, setOf(entry.id)))
        assertEquals(97, library.download(entry.id)?.theme?.compatibility?.minVersionCode)
        assertEquals(1, bindRestoredStoreThemes(library, listOf(legacyTheme)))
        assertEquals(legacy, library.download(legacy.id))

        val singleFiles = mutableMapOf(
            "manifest.json" to Json.encodeToString(legacyTheme).encodeToByteArray(),
            "appearance.json" to legacy.document.encodeToByteArray(),
            "reviews.json" to """{"schemaVersion":1,"reviews":[]}""".encodeToByteArray(),
        )
        legacyTheme.previews.forEach { singleFiles[it.path] = preview }
        val single = ByteArrayOutputStream().also { writeThemeArchive(it, singleFiles) }.toByteArray()
        assertEquals(97, readThemeArchive(context, single.inputStream()).theme?.compatibility?.minVersionCode)
        val oldManifest = Json.encodeToString(legacyTheme)
        assertEquals(97, parseStoreTheme(oldManifest).compatibility.minVersionCode)
        assertEquals(105, parseStoreTheme(Json.encodeToString(legacyTheme.copy(compatibility = StoreCompatibility(105))))
            .compatibility.minVersionCode)
    }

    @Test
    fun collectionRoundTripsMoreThanSixtyFourThemes() = runBlocking {
        val themes = (1..65).map { number ->
            theme("12345678-1111-2222-3333-" + number.toString().padStart(12, '0'))
        }
        val bytes = export(*themes.toTypedArray())

        val entries = readThemeCollectionIndex(context, bytes.inputStream())
        assertEquals(themes.map { it.id }.toSet(), entries.map { it.id }.toSet())
        val restored = restoreThemeCollection(context, bytes.inputStream(), library, setOf(themes.last().id))
        assertEquals(ThemeCollectionResult(imported = 1, skipped = 0), restored)
    }

    @Test
    // The JUnit fixture exports the archive through a suspend API.
    fun `direct restore rejects a replaced profile and discards staging`() = runBlocking {
        val target = getActiveProfile(context)
        val saved = theme("12345678-1111-2222-3333-123456789015")
        val archive = File.createTempFile("source-", ".zip", context.cacheDir)
        try {
            archive.writeBytes(export(saved))
            val selection = ThemeCollectionImport(Uri.fromFile(archive), setOf(saved.id))
            fun stages() = context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("theme-collection-") }
            val before = stages()
            assertThrows(IllegalStateException::class.java) {
                restoreSelectedThemeCollection(context, target, selection) {
                    invalidateProfileStorageIdentity(context, target)
                }
            }
            assertEquals(before, stages())
            assertNull(ThemeStoreLibrary(profileDataPrefs(context, target)).download(saved.id))
            assertEquals(ThemeCollectionResult(1, 0), restoreSelectedThemeCollection(context, target, selection))
        } finally {
            archive.delete()
        }
    }

    @Test
    fun selectedCollectionRestoresIntoChosenProfileOnly() = runBlocking {
        val target = "theme-restore-test-profile"
        val active = getActiveProfile(context)
        val saved = theme("12345678-1111-2222-3333-123456789015")
        val archive = kotlin.io.path.createTempFile(context.cacheDir.toPath(), suffix = ".zip").toFile()
        try {
            archive.writeBytes(export(saved))
            val selection = ThemeCollectionImport(Uri.fromFile(archive), setOf(saved.id))
            val restored = prepareSelectedThemeCollection(context, target, selection).use { it.install() }
            assertEquals(ThemeCollectionResult(1, 0), restored)
            assertEquals(saved.id, ThemeStoreLibrary(profileDataPrefs(context, target)).download(saved.id)?.id)
            assertNull(ThemeStoreLibrary(profileDataPrefs(context, active)).download(saved.id))
        } finally {
            archive.delete()
        }
    }

    @Test
    fun invalidSelectedFileDoesNotRestoreOtherThemes() = runBlocking {
        val first = theme("12345678-1111-2222-3333-123456789012")
        val second = theme("12345678-1111-2222-3333-123456789013")
        val files = zipFiles(export(first, second))
        val path = files.keys.single { it.contains(requireNotNull(second.theme).themeId) && it.endsWith("appearance.json") }
        files[path] = "corrupt".encodeToByteArray()
        val invalid = ByteArrayOutputStream().also { writeThemeArchive(it, files) }.toByteArray()

        assertThrows(IllegalArgumentException::class.java) {
            restoreThemeCollection(context, invalid.inputStream(), library, setOf(first.id, second.id))
        }
        assertTrue(library.downloads().isEmpty())
    }

    @Test
    fun singleArchiveAcceptsCatalogMetadataSizesThroughBothImportPaths() = runBlocking {
        val saved = theme("12345678-1111-2222-3333-123456789018")
        val symbol = "\uD83C\uDFB5"
        val theme = requireNotNull(saved.theme).copy(title = symbol.repeat(100))
        val files = mutableMapOf(
            "manifest.json" to Json.encodeToString(theme).padEnd(ThemeDocumentLimit + 1).encodeToByteArray(),
            "appearance.json" to saved.document.encodeToByteArray(),
            "reviews.json" to """{"schemaVersion":1,"reviews":[]}""".padEnd(ThemeDocumentLimit + 1).encodeToByteArray(),
        )
        theme.previews.forEach { files[it.path] = preview }
        val archive = ByteArrayOutputStream().also { writeThemeArchive(it, files) }.toByteArray()
        val imported = readThemeArchive(context, archive.inputStream())
        assertEquals(theme.title, imported.name)
        assertEquals(imported.id, readThemeCollectionIndex(context, archive.inputStream()).single().id)
        assertEquals(ThemeCollectionResult(1, 0),
            restoreThemeCollection(context, archive.inputStream(), library, setOf(imported.id)))
        assertEquals(theme.title, library.download(imported.id)?.name)
    }

    // Archive import and detail loading expose suspend APIs, so this test waits synchronously.
    @Test
    fun pureBlackImportedArchiveOpensDetailsWithoutWeakeningRemoteOrHashValidation() = runBlocking {
        val base = theme("12345678-1111-2222-3333-123456789021")
        val document = """{"schemaVersion":2,"categories":{"colors":{"palette":"dynamic","mode":"pure-black"}}}"""
        val bytes = document.encodeToByteArray()
        val manifest = requireNotNull(base.theme).copy(schemaVersion = 2,
            appearance = StoreFile("appearance.json", bytes.sha256()), compatibility = StoreCompatibility(99))
        val files = mutableMapOf(
            "manifest.json" to Json.encodeToString(manifest).encodeToByteArray(),
            "appearance.json" to bytes,
            "reviews.json" to """{"schemaVersion":1,"reviews":[]}""".encodeToByteArray(),
        )
        manifest.previews.forEach { files[it.path] = preview }
        val archive = ByteArrayOutputStream().also { writeThemeArchive(it, files) }.toByteArray()
        val imported = readThemeArchive(context, archive.inputStream())
        val localTheme = requireNotNull(imported.theme)
        assertTrue(imported.imported)
        assertTrue(localTheme.themeId != manifest.themeId)
        var requests = 0
        val catalog = ThemeStoreCatalog(File(context.cacheDir, "pure-black-details"), appVersionCode = 100,
            fetch = { _, _ -> requests++; bytes })
        assertEquals(document, catalog.appearance(localTheme, imported).document)
        assertEquals(0, requests)

        assertTrue(runCatching { catalog.appearance(manifest, null) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(1, requests)
        assertTrue(runCatching {
            catalog.appearance(localTheme, imported.copy(imported = false))
        }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching {
            catalog.appearance(manifest, imported)
        }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(1, requests)
        assertTrue(runCatching {
            catalog.appearance(localTheme, imported.copy(document = document + " "))
        }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(2, requests)

        val tooOld = localTheme.copy(compatibility = StoreCompatibility(98))
        assertTrue(runCatching {
            catalog.appearance(tooOld, imported.copy(theme = tooOld))
        }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(document, catalog.appearance(manifest.copy(compatibility = StoreCompatibility(101)), null).document)
        assertEquals(3, requests)
    }

    @Test
    fun pureBlackArchiveSeparatesLocalImportFromPublicCompatibility() {
        val saved = theme("12345678-1111-2222-3333-123456789020")
        val document = """{"schemaVersion":2,"categories":{"colors":{"palette":"dynamic","mode":"pure-black"}}}"""
        val bytes = document.encodeToByteArray()
        val manifest = requireNotNull(saved.theme).copy(
            schemaVersion = 2, appearance = StoreFile("appearance.json", bytes.sha256()),
            compatibility = StoreCompatibility(99),
        )
        val read = { path: String, _: Int ->
            if (path == "appearance.json") bytes else "{\"schemaVersion\":1,\"reviews\":[]}".encodeToByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) { validateThemeArchiveDocuments(manifest, read) }
        assertEquals(document, validateThemeArchiveDocuments(manifest, read, validateFeatureCompatibility = false))
        assertEquals(document, validateThemeArchiveDocuments(manifest.copy(compatibility = StoreCompatibility(101)), read))
        assertThrows(IllegalArgumentException::class.java) {
            validateThemeArchiveDocuments(manifest.copy(compatibility = StoreCompatibility(98)), read,
                validateFeatureCompatibility = false)
        }
    }

    @Test
    fun versionThreeValidatesTheDeclarationAndDocumentBeforeRestore() {
        val saved = theme("12345678-1111-2222-3333-123456789023")
        val document = """{"schemaVersion":3,"categories":{"colors":{"palette":"dynamic","mode":"light"}}}"""
        val bytes = document.encodeToByteArray()
        val manifest = requireNotNull(saved.theme).copy(
            schemaVersion = 3, appearance = StoreFile("appearance.json", bytes.sha256()),
            compatibility = StoreCompatibility(101),
        )
        val manifestJson = Json.encodeToString(manifest)
        assertEquals(manifest, parseStoreTheme(manifestJson))
        for (invalid in listOf(
            manifestJson.replace("\"minVersionCode\":101", "\"minVersionCode\":100"),
            manifestJson.replace("\"minVersionCode\":101", "\"minVersionCode\":\"101\""),
            manifestJson.replace("\"minVersionCode\":101", "\"minVersionCode\":2147483648"),
            manifestJson.replace("\"minVersionCode\":101", ""),
            manifestJson.dropLast(1) + ""","license":"GPL-3.0"}""",
        )) {
            assertThrows(IllegalArgumentException::class.java) { parseStoreTheme(invalid) }
        }
        val reviews = """{"schemaVersion":1,"reviews":[]}""".encodeToByteArray()
        assertEquals(document, validateThemeArchiveDocuments(manifest, { path, _ ->
            if (path == "appearance.json") bytes else reviews
        }, validateFeatureCompatibility = false))
        assertThrows(IllegalArgumentException::class.java) {
            validateThemeArchiveDocuments(manifest.copy(appearance = StoreFile("appearance.json", "0".repeat(64))), { path, _ ->
                if (path == "appearance.json") bytes else reviews
            }, validateFeatureCompatibility = false)
        }
        for (invalid in listOf(
            document.replace("\"schemaVersion\":3", "\"schemaVersion\":2"),
            document.replace("\"mode\":\"light\"", "\"futureMode\":true"),
            document.replace(",\"mode\":\"light\"", ""),
            document.replace("\"mode\":\"light\"", "\"mode\":\"future\""),
        )) {
            val invalidBytes = invalid.encodeToByteArray()
            assertThrows(IllegalArgumentException::class.java) {
                val changed = manifest.copy(appearance = StoreFile("appearance.json", invalidBytes.sha256()))
                validateThemeArchiveDocuments(changed, { path, _ ->
                    if (path == "appearance.json") invalidBytes else reviews
                }, validateFeatureCompatibility = false)
            }
        }
    }

    @Test
    fun versionTwoArchiveRequiresCompatibilityCodeNinetyNine() {
        val saved = theme("12345678-1111-2222-3333-123456789019")
        val document = defaultThemeAppearanceDocument()
        val bytes = document.encodeToByteArray()
        val manifest = requireNotNull(saved.theme).copy(
            appearance = StoreFile("appearance.json", bytes.sha256()),
        )
        val read = { path: String, _: Int ->
            if (path == "appearance.json") bytes else "{\"schemaVersion\":1,\"reviews\":[]}".encodeToByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateThemeArchiveDocuments(manifest.copy(compatibility = StoreCompatibility(98)), read)
        }
        assertEquals(document, validateThemeArchiveDocuments(manifest.copy(compatibility = StoreCompatibility(99)), read))
    }

    @Test
    fun singleArchiveUsesTheSameLocalIdentityThroughEitherImportPath() = runBlocking {
        val saved = theme("12345678-1111-2222-3333-123456789012")
        val theme = requireNotNull(saved.theme)
        val files = mutableMapOf(
            "manifest.json" to Json.encodeToString(theme).encodeToByteArray(),
            "appearance.json" to saved.document.encodeToByteArray(),
            "reviews.json" to """{"schemaVersion":1,"reviews":[]}""".encodeToByteArray(),
        )
        theme.previews.forEach { files[it.path] = preview }
        val backup = ByteArrayOutputStream().also { writeThemeArchive(it, files) }.toByteArray()
        val single = readThemeArchive(context, backup.inputStream())
        val index = readThemeCollectionIndex(context, backup.inputStream())
        assertEquals(single.id, index.single().id)
        assertEquals(
            ThemeCollectionResult(imported = 1, skipped = 0),
            restoreThemeCollection(context, backup.inputStream(), library, setOf(single.id)),
        )
        assertEquals(single, library.download(single.id))
    }


    @Test
    fun zipRoundTripKeepsExpandedAppearanceAndAppliesIt() = runBlocking {
        val plain = mapOf(
            Preference.SEARCH_RESULT_GRID_STATES.key to "1101010",
            Preference.HOME_LIBRARY_ITEM_SIZE.key to "BIG",
            lyricsSizeKey to 38f,
            nowPlayingIndicatorKey to "CrazyBars",
        )
        val document = encodeThemeAppearance(plain, mapOf(glassBlurKey to 7f))
        val original = theme("12345678-1111-2222-3333-123456789022")
        val manifest = requireNotNull(original.theme).let { current ->
            current.copy(appearance = current.appearance.copy(sha256 = document.encodeToByteArray().sha256()))
        }
        val saved = original.copy(document = document, theme = manifest)
        val backup = export(saved)
        assertEquals(ThemeCollectionResult(1, 0),
            restoreThemeCollection(context, backup.inputStream(), library, setOf(saved.id)))

        val restored = requireNotNull(library.download(saved.id))
        assertEquals(document, restored.document)
        val settings = parseThemeAppearance(restored.document).toStoreGroups().values
        val profile = context.getSharedPreferences("zip-customization-test", Context.MODE_PRIVATE)
        val glass = context.getSharedPreferences("zip-customization-glass-test", Context.MODE_PRIVATE)
        settings.forEach { it.applyTo(profile, glass) }
        assertEquals(plain, profile.all.filterKeys { it in plain })
        assertEquals(7f, glass.getFloat(glassBlurKey, -1f))
    }

    @Test
    fun rescueBackupKeepsSelectionsScopedToTheirOriginalProfileAndExcludesStock() = runBlocking {
        val first = theme("12345678-1111-2222-3333-123456789012")
        val second = theme("12345678-1111-2222-3333-123456789013")
        val stock = first.copy(theme = requireNotNull(first.theme).copy(themeId = BundledThemeId))
        val other = rescueLibrary("other")
        val backup = ByteArrayOutputStream().also {
            writeRescueThemeArchive(context, it, mapOf("default" to listOf(first, stock), "other" to listOf(second)))
        }.toByteArray()
        val index = readRescueThemeArchive(context, backup.inputStream())

        assertEquals(listOf(first.id), index.getValue("default").map { it.id })
        assertEquals(listOf(second.id), index.getValue("other").map { it.id })
        assertEquals(
            ThemeCollectionResult(imported = 2, skipped = 0),
            restoreRescueThemeArchive(
                context, backup.inputStream(), mapOf("default" to library, "other" to other),
                mapOf("default" to setOf(first.id), "other" to setOf(second.id)),
            ),
        )
        assertEquals(first, library.download(first.id))
        assertEquals(second, other.download(second.id))
        assertNull(library.download(second.id))
        assertNull(other.download(first.id))
    }

    @Test
    fun rescueBackupRejectsCrossProfileSelectionBeforeRestoringAnything() = runBlocking {
        val first = theme("12345678-1111-2222-3333-123456789012")
        val second = theme("12345678-1111-2222-3333-123456789013")
        val other = rescueLibrary("other")
        val backup = ByteArrayOutputStream().also {
            writeRescueThemeArchive(context, it, mapOf("default" to listOf(first), "other" to listOf(second)))
        }.toByteArray()

        assertThrows(IllegalArgumentException::class.java) {
            restoreRescueThemeArchive(
                context, backup.inputStream(), mapOf("default" to library, "other" to other),
                mapOf("default" to setOf(first.id), "other" to setOf(first.id)),
            )
        }
        assertTrue(library.downloads().isEmpty())
        assertTrue(other.downloads().isEmpty())
    }

    @Test
    fun rescueAcceptsOrdinaryBackupIntoTheExplicitProfile() = runBlocking {
        val first = theme("12345678-1111-2222-3333-123456789012")
        val second = theme("12345678-1111-2222-3333-123456789013")
        val backup = export(first, second)
        val target = rescueLibrary("work")

        val index = readRescueThemeArchive(context, backup.inputStream(), ordinaryTarget = "work")
        assertEquals(setOf(first.id, second.id), index.getValue("work").map { it.id }.toSet())
        assertThrows(IllegalArgumentException::class.java) {
            readRescueThemeArchive(context, backup.inputStream())
        }
        assertEquals(
            ThemeCollectionResult(imported = 1, skipped = 0),
            restoreRescueThemeArchive(context, backup.inputStream(), mapOf("work" to target), mapOf("work" to setOf(second.id))),
        )
        assertEquals(second, target.download(second.id))
        assertNull(target.download(first.id))
        assertTrue(library.downloads().isEmpty())
    }

    @Test
    fun failedArchiveGenerationDoesNotReplaceAnExistingDestination() {
        val destination = File(context.cacheDir, "existing.zip").apply { writeText("previous backup") }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                writeStagedThemeArchive(context, Uri.fromFile(destination)) { output ->
                    output.write("partial archive".encodeToByteArray())
                    error("missing preview")
                }
            }
        }
        assertEquals("previous backup", destination.readText())
    }

    private fun rescueLibrary(name: String): ThemeStoreLibrary =
        ThemeStoreLibrary(context.getSharedPreferences("restored-themes-$name", Context.MODE_PRIVATE))

    private suspend fun export(vararg themes: SavedTheme): ByteArray =
        ByteArrayOutputStream().also {
            writeThemeCollectionArchive(context, it, themes.toList())
        }.toByteArray()

    private fun zipFiles(bytes: ByteArray): MutableMap<String, ByteArray> =
        ZipInputStream(bytes.inputStream()).use { zip ->
            buildMap {
                while (true) {
                    val entry = zip.nextEntry ?: break
                    put(entry.name, zip.readBytes())
                }
            }.toMutableMap()
        }
}

private fun readThemeArchive(context: Context, source: InputStream): SavedTheme {
    return withThemeCollection(context, source, ThemeArchiveZipByteLimit) { zip ->
        fun read(path: String, limit: Int) =
            zip.getInputStream(checkNotNull(zip.getEntry(path))).use { it.readThemeBytes(limit) }
        val manifest = read("manifest.json", ThemeMetadataLimit)
        val theme = parseStoreTheme(manifest.decodeToString(throwOnInvalidSequence = true), allowLocalAuthor = true)
        val expected = themeArchivePaths(theme)
        require(zip.size() == expected.size && zip.entries().asSequence().all { !it.isDirectory && it.name in expected })
        val document = validateThemeArchiveDocuments(theme, ::read, validateFeatureCompatibility = false)
        cacheThemeArchivePreviews(context, theme) { read(it, SubmissionPreviewLimit) }
        // A local package must never overwrite an online download with the same ID.
        val localId = localThemeArchiveId(manifest)
        SavedTheme(theme.title, document, theme.copy(themeId = localId), imported = true)
    }
}

private const val ThemeArchiveZipByteLimit = 514L * 1024 * 1024
