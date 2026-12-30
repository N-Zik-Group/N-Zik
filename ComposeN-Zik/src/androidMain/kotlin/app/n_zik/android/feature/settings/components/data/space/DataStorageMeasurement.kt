package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import android.content.Context
import android.os.StatFs
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogMetadataFiles
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.cleanup.InactiveDownloadCleanup
import app.n_zik.android.data.profiles.cleanup.coilCacheEntry
import app.n_zik.android.data.profiles.cleanup.isDiagnosticPayload
import app.n_zik.android.data.profiles.cleanup.isImageMetadataPayload
import app.n_zik.android.data.profiles.cleanup.isWaveformPayload
import app.n_zik.android.data.profiles.cleanup.okHttpCacheEntry
import app.n_zik.android.data.profiles.cleanup.previewName
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe
import app.n_zik.android.data.profiles.preferences.parseProfileIds
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.storage.ProfileDataDirNames
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames

/** Cache bookkeeping is measured on disk but does not by itself create a cleanup action. */
internal fun isMeasuredCleanupPayload(category: StorageCategory, file: File, size: Long): Boolean =
    when (category) {
        StorageCategory.IMAGES -> coilCacheEntry.matches(file.name)
        StorageCategory.NETWORK -> okHttpCacheEntry.matches(file.name)
        StorageCategory.DIAGNOSTICS -> isDiagnosticPayload(file, size)
        StorageCategory.DOWNLOADS, StorageCategory.STREAMING -> InactiveDownloadCleanup.isSpanName(file.name)
        StorageCategory.WAVEFORMS -> isWaveformPayload(file)
        StorageCategory.THEMES -> file.name in themeCatalogMetadataFiles || previewName.matches(file.name)
        else -> true
    }

internal fun storagePayloadBytes(allocated: Long, logical: Long): Long =
    logical.coerceIn(0L, allocated)

/** Subtract each category from the available budget, avoiding overflow from inconsistent inputs. */
internal fun partitionStorage(
    totalBytes: Long,
    freeBytes: Long,
    appBytes: Map<StorageCategory, Long>,
): StorageBreakdown? {
    if (totalBytes <= 0L || freeBytes !in 0L..totalBytes) return null
    var otherUsed = totalBytes - freeBytes
    for (category in StorageCategory.entries) {
        if (category == StorageCategory.OTHER_USED || category == StorageCategory.FREE) continue
        val size = appBytes[category] ?: 0L
        if (size !in 0L..otherUsed) return null
        otherUsed -= size
    }
    val bytes = StorageCategory.entries.associateWith { category ->
        when (category) {
            StorageCategory.OTHER_USED -> otherUsed
            StorageCategory.FREE -> freeBytes
            else -> appBytes[category] ?: 0L
        }
    }
    return StorageBreakdown(totalBytes, bytes)
}

internal class StorageDirectories(profileIds: List<String>) {
    private val knownNames = buildMap {
        for (profileId in listOf(DEFAULT_PROFILE_ID) + profileIds) {
            // Include separate folders left behind after a profile starts sharing an item.
            val names = resolveProfileDataDirNames(profileId, emptySet())
            put(names.imageCacheDir, StorageCategory.IMAGES)
            put(names.mediaCacheDir, StorageCategory.STREAMING)
            put(names.downloadsDir, StorageCategory.DOWNLOADS)
            put(names.coversDir, StorageCategory.COVERS)
            put(names.waveformsDir, StorageCategory.WAVEFORMS)
        }
    }
    private val audioPrefixes = knownNames.filterValues {
        it == StorageCategory.STREAMING || it == StorageCategory.DOWNLOADS
    }
    private val baseNames = mapOf(
        ProfileDataDirNames.IMAGE_CACHE_DIR to StorageCategory.IMAGES,
        ProfileDataDirNames.MEDIA_CACHE_DIR to StorageCategory.STREAMING,
        ProfileDataDirNames.DOWNLOADS_DIR to StorageCategory.DOWNLOADS,
        ProfileDataDirNames.COVERS_DIR to StorageCategory.COVERS,
        ProfileDataDirNames.WAVEFORMS_DIR to StorageCategory.WAVEFORMS,
    )

    fun category(name: String, inFiles: Boolean, inCache: Boolean, inTemp: Boolean): StorageCategory {
        if (inFiles || inCache) {
            knownNames[name]?.let { if (inFiles || it.isCache) return it }
        }
        if (inTemp) temporaryAudio(name)?.let { return it }
        if (inFiles || inCache) legacyProfile(name, inFiles)?.let { return it }
        return StorageCategory.OTHER_NZIK
    }

    private fun temporaryAudio(name: String): StorageCategory? {
        for ((prefix, category) in audioPrefixes) {
            if (name.startsWith(prefix) && name.substring(prefix.length).toULongOrNull() != null) {
                return category
            }
        }
        return null
    }

    private fun legacyProfile(name: String, inFiles: Boolean): StorageCategory? {
        // Older profile IDs may be absent from the current profiles list.
        for ((base, category) in baseNames) {
            val prefix = "${base}_"
            if ((inFiles || category.isCache) && name.startsWith(prefix)) {
                val id = name.substring(prefix.length)
                if (id.isNotBlank() && isProfileIdSafe(id)) return category
            }
        }
        return null
    }

    private val StorageCategory.isCache: Boolean
        get() = this != StorageCategory.COVERS && this != StorageCategory.WAVEFORMS
}

internal fun storageAllocationCategory(
    category: StorageCategory,
    file: File,
    directory: Boolean,
    size: Long,
    imageMetadata: Boolean = false,
    cleanupRoot: File? = null,
): StorageCategory {
    if (directory) return when (category) {
        StorageCategory.IMAGES, StorageCategory.STREAMING, StorageCategory.DOWNLOADS,
        StorageCategory.WAVEFORMS, StorageCategory.NETWORK, StorageCategory.DIAGNOSTICS,
        StorageCategory.TEMPORARY, StorageCategory.MIGRATION -> StorageCategory.OTHER_NZIK
        else -> category
    }
    val parent = file.parentFile
    val directlyOwned = cleanupRoot == null || parent == cleanupRoot ||
        ((category == StorageCategory.DOWNLOADS || category == StorageCategory.STREAMING) &&
            parent != null && parent.parentFile == cleanupRoot && parent.name.toIntOrNull() != null)
    if (imageMetadata || (directlyOwned && isMeasuredCleanupPayload(category, file, size))) return category
    return if (category == StorageCategory.THEMES) StorageCategory.INSTALLATION else StorageCategory.OTHER_NZIK
}

private class StorageVolumeAccumulator(private val path: File) {
    private val before = StatFs(path.path)
    val bytes = mutableMapOf<StorageCategory, Long>()
    var hasFiles = false
    val ownersWithFiles = mutableSetOf<String>()

    fun partition(): StorageBreakdown? {
        val after = StatFs(path.path)
        if (before.totalBytes != after.totalBytes || partitionStorage(before.totalBytes, before.availableBytes, bytes) == null) return null
        return partitionStorage(after.totalBytes, after.availableBytes, bytes)
    }
}

private data class StorageVolume(val identity: String, val label: String?)
private const val INTERNAL_STORAGE_UUID = "41217664-9172-527a-b3d5-edabb50a7d69"

internal fun storageVolumeIdentity(device: Long, uuid: String?, primaryEmulated: Boolean): String =
    when {
        primaryEmulated -> "uuid:$INTERNAL_STORAGE_UUID"
        uuid != null -> "uuid:${uuid.lowercase()}"
        else -> "device:$device"
    }

private fun resolveVolume(context: Context, manager: StorageManager?, path: File, device: Long): StorageVolume {
    val storage = runCatching { manager?.getStorageVolume(path) }.getOrNull()
    val uuid = runCatching { manager?.getUuidForPath(path)?.toString() }.getOrNull()
    val primaryEmulated = storage?.isPrimary == true && storage.isEmulated && storage.uuid == null
    val knownInternal = path.path == "/data" || path.path.startsWith("/data/")
    return StorageVolume(
        storageVolumeIdentity(device, uuid ?: storage?.uuid ?: INTERNAL_STORAGE_UUID.takeIf { knownInternal }, primaryEmulated),
        storage?.getDescription(context),
    )
}

internal suspend fun measureStorage(context: Context): StorageBreakdown? = withContext(NzikDispatchers.DATA) {
    try {
        StorageSurvey(context, currentCoroutineContext()).measure()
    } catch (_: ErrnoException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: ArithmeticException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** The scan runs outside the lock. Only publish its results for the same registered generations. */
internal class StorageProfileSnapshot(private val context: Context, files: File) {
    private val profileFile = files.resolve(PROFILE_NAMES_FILE_NAME)
    val identities = DatabaseRestoreJournal.withProfileStorageMutation(context, ::readIdentities)

    fun <T> ifUnchanged(action: () -> T): T? =
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            if (readIdentities() == identities) action() else null
        }

    private fun readIdentities(): Map<String, ProfileStorageIdentity> {
        val registered = if (profileFile.canonicalFile == profileFile && profileFile.isFile) {
            require(profileFile.parentFile == context.filesDir.canonicalFile) { "Unexpected profile registry location" }
            parseProfileIds(profileFile.readText())
        } else emptyList()
        return (listOf(DEFAULT_PROFILE_ID) + registered).associateWith { id ->
            ProfileStorageIdentity(id, profileStorageGeneration(context, id))
        }
    }
}

private class StorageSurvey(
    private val context: Context,
    private val samplingContext: CoroutineContext,
) {
    private val root = File(context.applicationInfo.dataDir).canonicalFile
    private val files = root.resolve("files")
    private val cache = root.resolve("cache")
    private val prefs = root.resolve("shared_prefs")
    private val databases = root.resolve("databases")
    private val networkRoots = NetworkClientFactory.profileCacheRoots(context)
    private val externalRoots = (networkRoots + context.getExternalFilesDirs(null).orEmpty().filterNotNull())
        .filter { it.isDirectory }.map { it.canonicalFile }.distinct().filterNot { it == cache }
    private val temp = System.getProperty("java.io.tmpdir")?.let { File(it).canonicalFile }
    private val profiles = StorageProfileSnapshot(context, files)
    private val identities = profiles.identities
    private val paths = StoragePathIndex(context, files, cache, prefs, databases, networkRoots, temp, identities)
    private val volumes = linkedMapOf<String, StorageVolumeAccumulator>()
    private val volumeLabels = mutableMapOf<String, String>()
    private val profileUsage = mutableMapOf<Pair<String, String>, MutableMap<StorageCategory, Long>>()
    private val profileFileCategories = mutableMapOf<Pair<String, String>, MutableSet<StorageCategory>>()
    private val lyricsBackingBytes = mutableMapOf<Pair<String, String>, Long>()
    private val lyricsTextBytes = mutableMapOf<Pair<String, String>, Long>()
    private val seen = mutableSetOf<Pair<Long, Long>>()
    private val storageManager = context.getSystemService(StorageManager::class.java)
    private val mainDevice = Os.lstat(root.path).st_dev
    private val mainVolume = resolveVolume(context, storageManager, root, mainDevice)
    private val aliases = mutableSetOf<Pair<String, String>>()

    fun measure(): StorageBreakdown? {
        val installation = StorageAllocation(StorageCategory.INSTALLATION)
        scan(root, installation, mutableMapOf(mainDevice to mainVolume))
        externalRoots.forEach { external ->
            val device = Os.lstat(external.path).st_dev
            val physical = resolveVolume(context, storageManager, external, device)
            val androidRelative = external.invariantSeparatorsPath.substringAfter("/Android/", missingDelimiterValue = "")
            if (androidRelative.isEmpty() || aliases.add(physical.identity to androidRelative)) {
                scan(external, installation, mutableMapOf(device to physical))
            }
        }
        accountForLyrics()
        val partitions = volumes.mapValues { (_, volume) -> volume.partition() ?: return null }
        val primary = partitions.getValue(mainVolume.identity)
        val measuredProfiles = profiles.ifUnchanged(::measureProfiles) ?: return null
        return primary.copy(
            profiles = measuredProfiles,
            otherVolumes = partitions.filterKeys { it != mainVolume.identity }.map { (identity, partition) ->
                otherVolume(identity, partition, measuredProfiles)
            },
        )
    }

    private fun add(bytes: MutableMap<StorageCategory, Long>, category: StorageCategory, allocated: Long) {
        bytes[category] = Math.addExact(bytes[category] ?: 0L, allocated)
    }

    private fun scan(file: File, inherited: StorageAllocation, rootVolumes: MutableMap<Long, StorageVolume>) {
        samplingContext.ensureActive()
        val stat = try {
            Os.lstat(file.path)
        } catch (error: ErrnoException) {
            if (file != root && error.errno == OsConstants.ENOENT) return
            throw error
        }
        val directory = OsConstants.S_ISDIR(stat.st_mode)
        if (!directory && !OsConstants.S_ISREG(stat.st_mode)) return
        if (!seen.add(stat.st_dev to stat.st_ino)) return
        val physical = rootVolumes.getOrPut(stat.st_dev) { resolveVolume(context, storageManager, file, stat.st_dev) }
        physical.label?.let { volumeLabels.putIfAbsent(physical.identity, it) }
        val volume = volumes.getOrPut(physical.identity) { StorageVolumeAccumulator(file) }
        val allocation = if (!directory && stat.st_nlink > 1) StorageAllocation(StorageCategory.HISTORICAL)
            else paths.classify(file, inherited, directory)
        recordAllocation(physical, volume, file, allocation, directory, stat.st_blocks, stat.st_size)
        if (directory) {
            val children = file.listFiles() ?: throw IOException("Unable to list app storage")
            children.forEach { child -> scan(child, allocation, rootVolumes) }
        }
    }

    private fun recordAllocation(
        physical: StorageVolume,
        volume: StorageVolumeAccumulator,
        file: File,
        allocation: StorageAllocation,
        directory: Boolean,
        blocks: Long,
        size: Long,
    ) {
        val allocated = Math.multiplyExact(blocks, 512L)
        if (!directory && allocated > 0L) {
            volume.hasFiles = true
            allocation.owner?.let(volume.ownersWithFiles::add)
        }
        val imageMetadata = allocation.category == StorageCategory.IMAGES && file.parentFile == prefs &&
            isImageMetadataPayload(file)
        val category = storageAllocationCategory(
            allocation.category, file, directory, size, imageMetadata, allocation.cleanupRoot,
        )
        val owner = allocation.owner
        add(volume.bytes, category, allocated)
        owner?.let {
            val key = physical.identity to owner
            val profileBytes = profileUsage.getOrPut(key) { mutableMapOf() }
            add(profileBytes, category, allocated)
            if (!directory && category == StorageCategory.OTHER_NZIK && file.parentFile == databases) {
                recordLyrics(file, key, allocated)
            }
            if (!directory && category == allocation.category) {
                profileFileCategories.getOrPut(key) { mutableSetOf() }.add(category)
            }
        }
    }

    private fun recordLyrics(file: File, key: Pair<String, String>, allocated: Long) {
        val databaseName = Database.fileNameForProfile(key.second)
        if (file.name == databaseName || file.name == "$databaseName-wal") {
            lyricsBackingBytes[key] = Math.addExact(lyricsBackingBytes[key] ?: 0L, allocated)
        }
        if (file.name == databaseName) lyricsTextBytes[key] = measureLyricsTextBytes(file)
    }

    private fun accountForLyrics() {
        // The SQLite snapshot includes WAL rows. Attribute their text once across both backing files.
        for ((key, logicalBytes) in lyricsTextBytes) {
            val payload = storagePayloadBytes(lyricsBackingBytes.getValue(key), logicalBytes)
            if (payload == 0L) continue
            for (usage in listOf(volumes.getValue(key.first).bytes, profileUsage.getValue(key))) {
                add(usage, StorageCategory.OTHER_NZIK, -payload)
                add(usage, StorageCategory.LYRICS, payload)
            }
        }
    }

    private fun measureProfiles(): List<ProfileStorageUsage> =
        identities.map { (id, identity) ->
            val label = resolveProfileDisplayName(id, context.profileDisplayName(id), context.getString(R.string.profile_base_name))
            val shared = profileSharing(id)
            val key = mainVolume.identity to id
            ProfileStorageUsage(
                identity, label, profileUsage[key].orEmpty(), shared, profileFileCategories[key].orEmpty().toSet(),
            )
        }

    private fun profileSharing(id: String): Set<ProfileDataItem> {
        if (id != DEFAULT_PROFILE_ID) return context.profileSharedItems(id)
        val consumed = identities.keys.filterNot { it == DEFAULT_PROFILE_ID }
            .flatMap { context.profileSharedItems(it) }.toSet()
        return if (ProfileDataItem.DOWNLOADS in consumed || ProfileDataItem.MEDIA_CACHE in consumed) {
            consumed + ProfileDataItem.DOWNLOADS + ProfileDataItem.MEDIA_CACHE
        } else consumed
    }

    private fun otherVolume(
        identity: String,
        partition: StorageBreakdown,
        measuredProfiles: List<ProfileStorageUsage>,
    ): StorageBreakdown {
        val volume = volumes.getValue(identity)
        return partition.copy(
            volumeLabel = volumeLabels[identity],
            filePresence = StorageFilePresence(volume.hasFiles, volume.ownersWithFiles.toSet()),
            profiles = measuredProfiles.map { profile ->
                val key = identity to profile.identity.id
                profile.copy(
                    bytes = profileUsage[key].orEmpty(),
                    fileCategories = profileFileCategories[key].orEmpty().toSet(),
                )
            },
        )
    }
}
