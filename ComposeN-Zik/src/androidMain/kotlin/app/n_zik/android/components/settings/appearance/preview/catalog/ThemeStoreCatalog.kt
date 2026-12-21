package app.n_zik.android.components.settings.appearance.preview.catalog

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.archive.StockPreviewIndexFileName
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorMedia
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.components.settings.appearance.preview.creators.ThemeStoreCreatorDirectory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.ThemeStorePreviewCache
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreCardPreview
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.StoreFileNotFound
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.fetchStoreFile

internal const val ThemeMetadataLimit = 512 * 1024
private const val CatalogSnapshotLimit = 16 * 1024 * 1024
private val catalogSnapshotLock = Any()
internal const val ThemeStoreCatalogDirectory = "theme-store-catalog"
private const val CatalogV1FileName = "catalog-v1.json"
private const val CatalogV2FileName = "catalog-v2.json"
private const val CatalogV3FileName = "catalog-v3.json"
internal const val VerifiedCreatorsFileName = "verified-creators.json"

internal val themeCatalogMetadataFiles = setOf(
    CatalogV1FileName, CatalogV2FileName, CatalogV3FileName, VerifiedCreatorsFileName, StockPreviewIndexFileName,
).flatMap { listOf(it, "$it.bak", "$it.new") }.toSet()

internal fun <T> withThemeCatalogMetadata(action: () -> T): T = synchronized(catalogSnapshotLock, action)
internal const val ThemeDocumentLimit = 128 * 1024
internal const val ThemeStoreImageLimit = 4 * 1024 * 1024
internal const val ThemeLegacyMaxVersionCode = ThemeAppearanceV2MinimumVersionCode - 1
internal const val ThemeCatalogV1Path = "catalog/themes/index.json"
internal const val ThemeCatalogV2Path = "catalog/themes/index-v2.json"
internal const val ThemeCatalogV3Path = "catalog/themes/index-v3.json"
private const val BundledCatalogPolicy = "theme-store-default/catalog-policy.json"

internal fun themeCatalogIndexPath(schemaVersion: Int): String = when (schemaVersion) {
    1 -> ThemeCatalogV1Path
    ThemeAppearanceV2 -> ThemeCatalogV2Path
    ThemeAppearanceV3 -> ThemeCatalogV3Path
    else -> error("Unsupported theme catalog version $schemaVersion")
}

@Serializable
private data class CatalogSnapshot(val index: String, val manifests: List<String>, val syncedAt: Long? = null)

internal data class ThemeCatalogState(val themes: List<StoreTheme>, val syncedAt: Long?)

internal class ThemeStoreCatalog(
    private val directory: File,
    private val appVersionCode: Int = ThemeLegacyMaxVersionCode,
    private val bundledPolicy: (() -> ByteArray)? = null,
    private val fetch: (String, Int) -> ByteArray = ::fetchStoreFile,
) {
    private val snapshotV1 = AtomicFile(File(directory, CatalogV1FileName))
    private val snapshotV2 = AtomicFile(File(directory, CatalogV2FileName))
    private val snapshotV3 = AtomicFile(File(directory, CatalogV3FileName))
    private val supportsV2 = appVersionCode >= ThemeAppearanceV2MinimumVersionCode
    private val supportsV3 = appVersionCode >= ThemeAppearanceV3MinimumVersionCode
    private val previewCache = ThemeStorePreviewCache(directory, fetch)
    private val creatorDirectory = ThemeStoreCreatorDirectory(directory, fetch)
    internal val previewMetadata = android.util.LruCache<String, StoreCardPreview>(128)

    suspend fun cached(): List<StoreTheme>? = cachedState()?.themes

    suspend fun cachedForEditing(): List<StoreTheme> = withContext(NzikDispatchers.DATA) {
        listOfNotNull(
            readCatalogState(snapshotV3, ThemeAppearanceV3),
            readCatalogState(snapshotV2, ThemeAppearanceV2),
            readCatalogState(snapshotV1, 1),
        ).flatMap(ThemeCatalogState::themes).distinct()
    }

    suspend fun cachedState(): ThemeCatalogState? = withContext(NzikDispatchers.DATA) {
        if (supportsV3) {
            val states = listOfNotNull(
                readCatalogState(snapshotV3, ThemeAppearanceV3),
                readCatalogState(snapshotV2, ThemeAppearanceV2),
                readCatalogState(snapshotV1, 1),
            )
            if (states.isEmpty()) return@withContext null
            return@withContext ThemeCatalogState(
                states.flatMap(ThemeCatalogState::themes).latestCompatibleRevisions(appVersionCode),
                states.mapNotNull(ThemeCatalogState::syncedAt).maxOrNull(),
            )
        }
        if (supportsV2) readCatalogState(snapshotV2, ThemeAppearanceV2)?.let { return@withContext it }
        readCatalogState(snapshotV1, 1)
    }

    private fun readSnapshot(snapshot: AtomicFile): CatalogSnapshot =
        withThemeCatalogMetadata {
            snapshot.openRead().use { it.readThemeBytes(CatalogSnapshotLimit) }
        }.decodeToString().let { Json.decodeFromString<CatalogSnapshot>(it) }

    private fun readCatalogState(snapshot: AtomicFile, schemaVersion: Int): ThemeCatalogState? =
        try {
            val stored = readSnapshot(snapshot)
            ThemeCatalogState(validateCatalog(stored.index, stored.manifests, schemaVersion), stored.syncedAt)
        } catch (_: java.io.FileNotFoundException) {
            null
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not read the cached catalog")
            null
        }

    /** Only the official index defines the publishing limit. Older packages can still be read offline. */
    suspend fun submissionPreviewLimit(): Int = runInterruptible(NzikDispatchers.DATA) {
        val policies = if (supportsV3) listOf(ThemeCatalogV3Path to snapshotV3, ThemeCatalogV2Path to snapshotV2)
            else listOf(ThemeCatalogV2Path to snapshotV2)
        for ((path, snapshot) in policies) {
            val remote = try {
                fetch(path, ThemeMetadataLimit)
            } catch (_: java.io.IOException) {
                null
            }
            if (remote != null) {
                return@runInterruptible parseModernCatalogIndex(remote.decodeToString(throwOnInvalidSequence = true)).previewLimit
            }
            val cached = try {
                parseModernCatalogIndex(readSnapshot(snapshot).index)
            } catch (_: java.io.FileNotFoundException) {
                null
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not read the cached catalog policy")
                null
            }
            if (cached != null) return@runInterruptible cached.previewLimit
        }
        parseModernCatalogIndex(requireNotNull(bundledPolicy).invoke()
            .decodeToString(throwOnInvalidSequence = true)).previewLimit
    }

    suspend fun refresh(): List<StoreTheme> = refreshState().themes

    suspend fun refreshForEditing(): List<StoreTheme> = refreshState(forEditing = true).themes

    suspend fun firstPublicationDate(theme: StoreTheme): String? =
        publishedRevision(theme, 1).publishedOn

    internal suspend fun publishedRevision(theme: StoreTheme, revision: Int): StoreTheme =
        runInterruptible(NzikDispatchers.DATA) {
            require(revision in 1..theme.revision)
            if (revision == theme.revision) return@runInterruptible theme
            val manifest = fetch("catalog/themes/${theme.themeId}/$revision/manifest.json", ThemeMetadataLimit)
            val previous = parseStoreTheme(manifest.decodeToString(throwOnInvalidSequence = true))
            require(previous.themeId == theme.themeId && previous.revision == revision)
            previous
        }

    suspend fun refreshState(): ThemeCatalogState = refreshState(forEditing = false)

    private suspend fun refreshState(forEditing: Boolean): ThemeCatalogState = runInterruptible(NzikDispatchers.DATA) {
        val now = System.currentTimeMillis()
        val includeAllVersions = forEditing || supportsV3
        val versions = if (includeAllVersions) listOf(ThemeAppearanceV3, ThemeAppearanceV2, 1)
        else if (supportsV2) listOf(ThemeAppearanceV2, 1) else listOf(1)
        val downloads = if (includeAllVersions) {
            versions.mapNotNull { version -> fetchCatalogSnapshot(version, now)?.let { version to it } }
                .ifEmpty { throw StoreFileNotFound() }
        } else listOf(versions.firstNotNullOf { version -> fetchCatalogSnapshot(version, now)?.let { version to it } })
        val themes = downloads.flatMap { (version, snapshot) -> validateCatalog(snapshot.index, snapshot.manifests, version) }
        val writeTargets = downloads.map { (version, snapshot) ->
            version to Json.encodeToString(snapshot).encodeToByteArray().also { bytes ->
                require(bytes.size <= CatalogSnapshotLimit) { "Catalog snapshot exceeded its byte limit" }
            }
        }
        withThemeCatalogMetadata {
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
            for ((version, bytes) in writeTargets) writeThemeFile(catalogSnapshotFile(version), bytes)
            val requested = if (includeAllVersions) versions else versions.takeWhile { it >= downloads.single().first }
            (requested - downloads.map { it.first }.toSet()).forEach { catalogSnapshotFile(it).delete() }
        }
        val revisions = when {
            forEditing -> themes.distinct()
            supportsV3 -> themes.latestCompatibleRevisions(appVersionCode)
            else -> themes
        }
        ThemeCatalogState(revisions, now)
    }

    private fun catalogSnapshotFile(schemaVersion: Int): AtomicFile = when (schemaVersion) {
        1 -> snapshotV1
        ThemeAppearanceV2 -> snapshotV2
        ThemeAppearanceV3 -> snapshotV3
        else -> error("Unsupported theme catalog version $schemaVersion")
    }

    private fun fetchCatalogSnapshot(schemaVersion: Int, syncedAt: Long): CatalogSnapshot? {
        val indexBytes = try {
            fetch(themeCatalogIndexPath(schemaVersion), ThemeMetadataLimit)
        } catch (error: StoreFileNotFound) {
            if (schemaVersion == 1 && !supportsV3) throw error
            return null
        }
        val index = indexBytes.decodeToString(throwOnInvalidSequence = true)
        val entries = parseCatalogEntries(index, schemaVersion)
        var remainingBytes = CatalogSnapshotLimit - indexBytes.size
        val manifests = entries.map { entry ->
            // Moderation can update a manifest's publication date within the same revision.
            val path = "catalog/themes/${entry.themeId}/${entry.revision}/manifest.json?sha=${entry.manifestSha256}"
            val bytes = fetch(path, ThemeMetadataLimit)
            require(bytes.size <= remainingBytes) { "Catalog manifests exceeded the total byte limit" }
            remainingBytes -= bytes.size
            bytes.decodeToString(throwOnInvalidSequence = true)
        }
        return CatalogSnapshot(index, manifests, syncedAt)
    }

    suspend fun preview(theme: StoreTheme, glass: Boolean, dark: Boolean): File? {
        val preview = theme.playerPreview(glass, dark) ?: return null
        return preview(theme, preview)
    }

    suspend fun preview(theme: StoreTheme, preview: StorePreview): File? {
        require(preview in theme.previews)
        return try {
            requirePreview(theme, preview)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not load preview for %s", theme.themeId)
            null
        }
    }

    internal suspend fun requirePreview(theme: StoreTheme, preview: StorePreview): File =
        previewCache.requirePreview(theme, preview)

    suspend fun verifiedCreatorIds(): Set<Long> = creatorDirectory.verifiedCreatorIds()

    suspend fun creators(): List<CreatorProfile> = creatorDirectory.creators()

    suspend fun creatorImage(profile: CreatorProfile, media: CreatorMedia): Any? =
        creatorDirectory.creatorImage(profile, media)

    suspend fun reviews(theme: StoreTheme): StoreReviewSummary? = try {
        runInterruptible(NzikDispatchers.DATA) {
            val bytes = fetch(theme.directory + "reviews.json", ThemeMetadataLimit)
            parseStoreReviews(bytes.decodeToString(throwOnInvalidSequence = true))
        }
    } catch (_: StoreFileNotFound) {
        StoreReviewSummary(emptyList())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("ThemeStore").w(error, "Could not load reviews for %s", theme.themeId)
        null
    }

    suspend fun appearanceSize(theme: StoreTheme): Int? = try {
        runInterruptible(NzikDispatchers.DATA) { verifiedAppearance(theme).size }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("ThemeStore").w(error, "Could not check theme size for %s", theme.themeId)
        null
    }

    suspend fun download(theme: StoreTheme): String = runInterruptible(NzikDispatchers.DATA) {
        verifiedAppearance(theme).decodeToString(throwOnInvalidSequence = true).also {
            parseCatalogThemeAppearance(theme, it)
        }
    }

    suspend fun appearance(theme: StoreTheme, saved: SavedTheme?): StoreAppearance =
        runInterruptible(NzikDispatchers.DATA) {
            val savedBytes = saved?.document?.encodeToByteArray()
                ?.takeIf { it.size <= ThemeDocumentLimit && it.sha256() == theme.appearance.sha256 }
            val localCopy = savedBytes != null && saved?.imported == true && saved.theme == theme
            val bytes = savedBytes ?: verifiedAppearance(theme)
            val document = bytes.decodeToString(throwOnInvalidSequence = true)
            val settings = parseCatalogThemeAppearance(theme, document, validateFeatureCompatibility = !localCopy)
            StoreAppearance(document, bytes.size, settings.toStoreGroups())
        }

    private fun verifiedAppearance(theme: StoreTheme): ByteArray {
        val bytes = fetch(theme.directory + theme.appearance.path, ThemeDocumentLimit)
        require(bytes.sha256() == theme.appearance.sha256)
        return bytes
    }
}

internal fun themeStoreCatalog(context: android.content.Context, offline: Boolean) =
    ThemeStoreCatalog(
        File(context.filesDir, ThemeStoreCatalogDirectory),
        appVersionCode = BuildConfig.VERSION_CODE,
        bundledPolicy = { context.assets.open(BundledCatalogPolicy).use { it.readThemeBytes(ThemeMetadataLimit) } },
    ) { path, limit ->
        if (offline || app.n_zik.android.core.network.offline.OfflineMode.enabled(context)) {
            throw java.io.IOException("Theme Store is offline")
        }
        fetchStoreFile(path, limit)
    }

internal fun InputStream.readThemeBytes(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var count = read(buffer)
    while (count >= 0) {
        require(output.size() + count <= limit) { "Theme file exceeded its byte limit" }
        output.write(buffer, 0, count)
        count = read(buffer)
    }
    return output.toByteArray()
}

internal fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

internal fun writeThemeFile(file: AtomicFile, bytes: ByteArray) {
    val output = file.startWrite()
    try {
        output.write(bytes)
        file.finishWrite(output)
    } catch (error: Exception) {
        file.failWrite(output)
        throw error
    }
}
