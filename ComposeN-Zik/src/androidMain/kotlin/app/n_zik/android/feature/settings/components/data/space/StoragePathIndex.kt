package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import android.content.Context
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.cleanup.isTemporaryCleanupCandidate
import app.n_zik.android.data.profiles.cleanup.reclaimableThemeFiles
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.profileShares
import app.n_zik.android.data.profiles.storage.PLAYLIST_THUMBNAIL_ROOT
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.design.glass.profile.GlassProfilePreferences

private val migrationMarkerNames = setOf(".profile-cache-cleanup", ".historical-recovery.pending", "profile-state-restore-journal", "profile-state-names.pending")
private val historicalRootNames = setOf("rescue_backups", "protected-profile-history", "logs", "thumbnail", "n_zik_http_cache")

internal data class StorageAllocation(
    val category: StorageCategory,
    val owner: String? = null,
    val temporaryNamespace: String? = null,
    val cleanupRoot: File? = null,
)

private fun mediaAllocations(
    context: Context,
    ids: Set<String>,
    profileIds: List<String>,
): Map<String, StorageAllocation> = buildMap {
    for (id in ids) {
        val names = resolveProfileDataDirNames(id, emptySet())
        fun register(name: String, item: ProfileDataItem, category: StorageCategory) {
            val shared = id == DEFAULT_PROFILE_ID && profileIds.any { context.profileShares(item, it) }
            put(name, if (shared) StorageAllocation(StorageCategory.HISTORICAL) else StorageAllocation(category, id))
        }
        register(names.imageCacheDir, ProfileDataItem.IMAGES, StorageCategory.IMAGES)
        register(names.coversDir, ProfileDataItem.IMAGES, StorageCategory.COVERS)
        register(names.mediaCacheDir, ProfileDataItem.MEDIA_CACHE, StorageCategory.STREAMING)
        register(names.downloadsDir, ProfileDataItem.DOWNLOADS, StorageCategory.DOWNLOADS)
        register(names.waveformsDir, ProfileDataItem.WAVEFORMS, StorageCategory.WAVEFORMS)
    }
}

private fun databaseAllocations(
    context: Context,
    ids: Set<String>,
    profileIds: List<String>,
): Map<String, StorageAllocation> = buildMap {
    for (id in ids) {
        val suffix = if (id == DEFAULT_PROFILE_ID) "" else "_$id"
        val index = "exoplayer_internal$suffix.db"
        val sharedIndex = id == DEFAULT_PROFILE_ID && profileIds.any {
            context.profileShares(ProfileDataItem.DOWNLOADS, it) || context.profileShares(ProfileDataItem.MEDIA_CACHE, it)
        }
        for (side in listOf("", "-wal", "-shm", "-journal")) {
            put("data$suffix.db$side", StorageAllocation(StorageCategory.OTHER_NZIK, id))
            put(index + side, if (sharedIndex) StorageAllocation(StorageCategory.HISTORICAL)
            else StorageAllocation(StorageCategory.OTHER_NZIK, id))
        }
    }
}

private fun preferenceAllocations(
    identities: Map<String, ProfileStorageIdentity>,
): Map<String, StorageAllocation> = buildMap {
    for (id in identities.keys) {
        val suffix = if (id == DEFAULT_PROFILE_ID) "" else "_$id"
        val names = listOf("preferences$suffix", "secure_preferences$suffix", GlassProfilePreferences.fileName(id))
        for (name in names) {
            put("$name.xml", StorageAllocation(StorageCategory.OTHER_NZIK, id))
            put("$name.xml.bak", StorageAllocation(StorageCategory.OTHER_NZIK, id))
        }
        identities[id]?.let(ImageCacheFactory::profileMetadataFiles)?.forEach { name ->
            put(name, StorageAllocation(StorageCategory.IMAGES, id))
        }
    }
}

internal class StoragePathIndex(
    context: Context,
    private val files: File,
    private val cache: File,
    private val prefs: File,
    private val databases: File,
    networkRoots: List<File>,
    private val temp: File?,
    private val identities: Map<String, ProfileStorageIdentity>,
) {
    private val transferCopies = DatabaseRestoreJournal.withProfileStorageMutation(context) {
        identities.values.flatMap { owner ->
            ProfileCacheLocationMigration.verifiedUnpublishedCopies(context, owner)
        }.toSet()
    }
    private val ids = identities.keys
    private val networkDirectories = (networkRoots + cache).distinct().flatMap { root ->
        ids.map { owner -> NetworkClientFactory.profileCacheDirectory(root, owner) }
    }.toSet()
    private val networkParentDirectories = networkDirectories.mapNotNull { it.parentFile }.toSet()
    private val profileIds = ids.filterNot { it == DEFAULT_PROFILE_ID }
    private val scopedTempNamespaces = setOf(
        ScopedTemporaryFiles.IMAGE_EDITOR, ScopedTemporaryFiles.REWIND_CAPTURE, ScopedTemporaryFiles.PRIVATE_ARTWORK,
    )
    private val directories = StorageDirectories(profileIds)
    private val media = mediaAllocations(context, ids, profileIds)
    private val databasesByName = databaseAllocations(context, ids, profileIds)
    private val prefsByName = preferenceAllocations(identities)

    private val reclaimableThemes = reclaimableThemeFiles(context)

    fun classify(file: File, parent: StorageAllocation, directory: Boolean): StorageAllocation {
        val name = file.name
        if (file in transferCopies || isMigrationMarker(name)) return StorageAllocation(StorageCategory.MIGRATION)
        val parentFile = file.parentFile
        if (!directory && parentFile == files.resolve(ThemeStoreCatalogDirectory) && name in reclaimableThemes) {
            return StorageAllocation(StorageCategory.THEMES)
        }
        temporaryAllocation(file, parent, directory)?.let { return it }
        if (parentFile == files || parentFile == cache || parentFile == temp) {
            mediaAllocation(file)?.let { return it }
        }
        return profileAllocation(file, parent, directory) ?: parent
    }

    private fun isMigrationMarker(name: String): Boolean =
        name in migrationMarkerNames || name.startsWith(".nzik-deferred-") ||
            name.startsWith(".download-probe-") || name.startsWith(".profile-state-prepare-")

    private fun temporaryAllocation(file: File, parent: StorageAllocation, directory: Boolean): StorageAllocation? {
        val parentFile = file.parentFile
        val name = file.name
        if (parentFile == cache && name == ScopedTemporaryFiles.PUBLIC_ARTWORK) {
            return StorageAllocation(StorageCategory.TEMPORARY, temporaryNamespace = name)
        }
        val temporaryNamespace = parent.temporaryNamespace
        if (temporaryNamespace != null) {
            val category = if (isTemporaryCleanupCandidate(temporaryNamespace, file, directory)) {
                StorageCategory.TEMPORARY
            } else StorageCategory.OTHER_NZIK
            return StorageAllocation(category, parent.owner)
        }
        if (parentFile != null && parentFile.parentFile == cache && parentFile.name in scopedTempNamespaces) {
            return StorageAllocation(StorageCategory.HISTORICAL)
        }
        val namespace = parentFile?.parentFile
        if (namespace != null && namespace.parentFile == cache && namespace.name in scopedTempNamespaces) {
            val owner = identities[parentFile.name]
            return if (owner != null && owner.generation == name) {
                StorageAllocation(StorageCategory.TEMPORARY, owner.id, namespace.name)
            } else StorageAllocation(StorageCategory.HISTORICAL)
        }
        return null
    }

    private fun mediaAllocation(file: File): StorageAllocation? {
        val parentFile = file.parentFile
        val name = file.name
        if (isMediaMigration(name)) return StorageAllocation(StorageCategory.MIGRATION)
        if (name in historicalRootNames) {
            return StorageAllocation(StorageCategory.HISTORICAL)
        }
        if (name.startsWith("waveform_temp_")) {
            val owner = name.removePrefix("waveform_temp_").takeIf { it in ids }
            return if (owner == null) StorageAllocation(StorageCategory.HISTORICAL)
            else StorageAllocation(StorageCategory.OTHER_NZIK, owner)
        }
        media[name]?.let { return if (it.category != StorageCategory.COVERS && it.category != StorageCategory.HISTORICAL) {
            it.copy(cleanupRoot = file)
        } else it }
        if (directories.category(name, parentFile == files, parentFile == cache, parentFile == temp) != StorageCategory.OTHER_NZIK) {
            return StorageAllocation(StorageCategory.HISTORICAL)
        }
        return null
    }

    private fun isMediaMigration(name: String): Boolean =
        name.startsWith(".nzik-location-") || name.startsWith(".nzik-retired-") ||
            name.startsWith(".nzik-separation-") || name.startsWith(".legacy-media") ||
            name.startsWith(".legacy-image") || name.startsWith(".download-cleanup-") ||
            name == ".profile-download-cleanup"

    private fun profileAllocation(file: File, parent: StorageAllocation, directory: Boolean): StorageAllocation? {
        val parentFile = file.parentFile
        val name = file.name
        if (parentFile == files.resolve(PLAYLIST_THUMBNAIL_ROOT)) {
            return if (name in ids) StorageAllocation(StorageCategory.COVERS, name)
            else StorageAllocation(StorageCategory.HISTORICAL)
        }
        if (parentFile == files.resolve("profiles")) {
            return if (name in ids) StorageAllocation(StorageCategory.OTHER_NZIK, name)
            else StorageAllocation(StorageCategory.HISTORICAL)
        }
        if (name == "diagnostics" && parent.owner != null && parentFile == files.resolve("profiles/${parent.owner}")) {
            return StorageAllocation(StorageCategory.DIAGNOSTICS, parent.owner, cleanupRoot = file)
        }
        if (directory && file in networkDirectories) return StorageAllocation(StorageCategory.NETWORK, name, cleanupRoot = file)
        if (parentFile != null && parentFile in networkParentDirectories) {
            return StorageAllocation(StorageCategory.HISTORICAL)
        }
        return metadataAllocation(parentFile, name)
    }

    private fun metadataAllocation(parentFile: File?, name: String): StorageAllocation? {
        if (parentFile == databases) {
            databasesByName[name]?.let { return it }
            return StorageAllocation(StorageCategory.HISTORICAL)
        }
        if (parentFile == prefs) {
            prefsByName[name]?.let { return it }
            if (name.startsWith("preferences_") || name.startsWith("secure_preferences_")) {
                return StorageAllocation(StorageCategory.HISTORICAL)
            }
        }
        return null
    }
}
