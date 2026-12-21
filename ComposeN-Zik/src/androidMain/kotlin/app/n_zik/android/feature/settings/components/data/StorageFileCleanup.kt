package app.n_zik.android.feature.settings.components.data

import java.io.File
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.delay
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import timber.log.Timber

import app.n_zik.android.design.image.PickedImageEditor
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalogDirectory
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.previewName
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.reclaimableThemeFiles
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogMetadataFiles
import app.n_zik.android.components.settings.appearance.preview.catalog.withThemeCatalogMetadata
import app.n_zik.android.feature.rewind.screen.share.isExpiredRewindCapture
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.data.profiles.storage.coilImageCacheDir
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.data.profiles.storage.waveformsDir
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.data.downloads.utils.cleanup.InactiveDownloadCleanup
import app.n_zik.android.core.debug.debugLogFiles
import app.n_zik.android.core.debug.diagnosticFileMutationLock

internal data class WaveformCleanupFile(
    val name: String,
    val device: Long,
    val inode: Long,
    val hash: String,
)

internal data class WaveformCleanupTarget(
    val identity: ProfileStorageIdentity?,
    val directory: File,
    val device: Long,
    val inode: Long,
    val files: List<WaveformCleanupFile>,
    val action: CleanupAction = CleanupAction.WAVEFORMS,
)

private val okHttpCacheEntry = Regex("[0-9a-f]{32}\\.[01](\\.tmp)?")

private data class CleanupNode(val device: Long, val inode: Long, val directory: Boolean)

private fun readCleanupNode(file: File): CleanupNode {
    check(file.canonicalFile == file.absoluteFile)
    if (Build.VERSION.SDK_INT == 0 || File.separatorChar == '\\') {
        val attributes = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        check(attributes.isDirectory || attributes.isRegularFile)
        val fileKey = attributes.fileKey()?.toString()?.hashCode() ?: if (attributes.isDirectory) {
            listOf(file.path, attributes.creationTime()).hashCode()
        } else {
            listOf(file.path, attributes.creationTime(), attributes.lastModifiedTime(), attributes.size()).hashCode()
        }
        return CleanupNode(
            Files.getFileStore(file.toPath()).name().hashCode().toLong(),
            fileKey.toLong(),
            attributes.isDirectory,
        )
    }
    val stat = Os.lstat(file.path)
    val directory = OsConstants.S_ISDIR(stat.st_mode)
    check(directory || (OsConstants.S_ISREG(stat.st_mode) && stat.st_nlink == 1L))
    return CleanupNode(stat.st_dev, stat.st_ino, directory)
}

private fun captureFileSet(
    identity: ProfileStorageIdentity?,
    action: CleanupAction,
    anchor: File,
    directory: File,
    allowDirectories: Boolean = false,
    presenceOnly: Boolean = false,
    include: (File) -> Boolean,
): WaveformCleanupTarget {
    check(directory.toPath().startsWith(anchor.toPath()))
    check(directory.canonicalFile == directory)
    if (!directory.exists()) {
        check(!Files.isSymbolicLink(directory.toPath()))
        return WaveformCleanupTarget(identity, directory, -1, -1, emptyList(), action)
    }
    val root = readCleanupNode(directory)
    check(root.directory && root.device == readCleanupNode(anchor).device) { "The cleanup root's volume could not be verified" }
    val files = checkNotNull(directory.listFiles()).filter { file ->
        (if (allowDirectories) file.isDirectory else file.isFile) && include(file)
    }.map { file ->
        val node = readCleanupNode(file)
        check(node.directory == allowDirectories) { "A cleanup candidate changed file type" }
        check(node.device == root.device) { "A cleanup candidate is on a different volume" }
        if (node.directory && !presenceOnly) validateCleanupTree(file, root.device)
        val hash = if (presenceOnly) "" else ProfileResetSnapshot.fingerprint(file)
        WaveformCleanupFile(file.name, node.device, node.inode, hash)
    }.sortedBy { it.name }
    return WaveformCleanupTarget(identity, directory, root.device, root.inode, files, action)
}

private fun validateCleanupTree(directory: File, device: Long) {
    checkNotNull(directory.listFiles()).forEach { child ->
        val node = readCleanupNode(child)
        check(node.device == device)
        if (node.directory) validateCleanupTree(child, device)
    }
}

private val coilCacheEntry = Regex("[0-9a-f]{64}\\.[01](\\.tmp)?")
private val coilJournals = setOf("journal", "journal.tmp", "journal.bkp")

internal fun removeConfirmedCoilOrphans(target: WaveformCleanupTarget) {
    val root = readCleanupNode(target.directory)
    check(root.directory && root.device == target.device && root.inode == target.inode)
    val files = target.files.filter { coilCacheEntry.matches(it.name) }.mapNotNull { captured ->
        val file = target.directory.resolve(captured.name)
        if (!Files.exists(file.toPath(), NOFOLLOW_LINKS)) return@mapNotNull null
        val node = readCleanupNode(file)
        check(!node.directory && node.device == captured.device && node.inode == captured.inode &&
            ProfileResetSnapshot.fingerprint(file) == captured.hash)
        file
    }
    files.forEach(ProfileResetSnapshot::deleteVerifiedTree)
}

/** Cache bookkeeping is measured on disk but does not by itself create a cleanup action. */
internal fun isMeasuredCleanupPayload(category: StorageCategory, file: File, size: Long): Boolean =
    when (category) {
        StorageCategory.IMAGES -> coilCacheEntry.matches(file.name)
        StorageCategory.NETWORK -> okHttpCacheEntry.matches(file.name)
        StorageCategory.DIAGNOSTICS -> size > 0L && file.parentFile?.let { file in debugLogFiles(it) } == true
        StorageCategory.DOWNLOADS, StorageCategory.STREAMING -> InactiveDownloadCleanup.isSpanName(file.name)
        StorageCategory.WAVEFORMS -> file.extension == "json"
        StorageCategory.THEMES -> file.name in themeCatalogMetadataFiles || previewName.matches(file.name)
        else -> true
    }

internal fun isImageMetadataPayload(file: File): Boolean = runCatching {
    if (!file.isFile || file.canonicalFile != file.absoluteFile) return@runCatching false
    val builder = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }.newDocumentBuilder()
    builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
    builder.setErrorHandler(DefaultHandler())
    val map = file.inputStream().use { builder.parse(it).documentElement }
    map.tagName == "map" && map.getElementsByTagName("string").length > 0
}.getOrDefault(false)

internal fun isTemporaryCleanupCandidate(namespace: String, file: File, directory: Boolean): Boolean =
    when (namespace) {
        ScopedTemporaryFiles.IMAGE_EDITOR -> directory && PickedImageEditor.isAbandonedDirectory(file)
        ScopedTemporaryFiles.REWIND_CAPTURE -> !directory && isExpiredRewindCapture(file)
        ScopedTemporaryFiles.PRIVATE_ARTWORK, ScopedTemporaryFiles.PUBLIC_ARTWORK ->
            !directory && ScopedTemporaryFiles.isExpiredArtwork(file)
        else -> false
    }

private fun captureDiskCache(
    identity: ProfileStorageIdentity,
    action: CleanupAction,
    anchor: File,
    directory: File,
    presenceOnly: Boolean,
    entryPattern: Regex,
): WaveformCleanupTarget {
    check(directory.canonicalFile == directory)
    val hasPayload = directory.listFiles().orEmpty().any { entryPattern.matches(it.name) }
    return captureFileSet(identity, action, anchor, directory, presenceOnly = presenceOnly) {
        entryPattern.matches(it.name) || (hasPayload && it.name in coilJournals)
    }
}

internal fun captureFiles(
    context: Context,
    identity: ProfileStorageIdentity?,
    action: CleanupAction,
    presenceOnly: Boolean = false,
    allowActive: Boolean = false,
): List<WaveformCleanupTarget>? {
    if (identity != null && profileStorageIdentity(context, identity.id) != identity) return null
    val cache = context.cacheDir.canonicalFile
    val files = context.filesDir.canonicalFile
    if (identity == null) {
        return when (action) {
            CleanupAction.TEMPORARY_FILES -> listOf(
                captureFileSet(null, action, cache, ScopedTemporaryFiles.publicArtwork(context), presenceOnly = presenceOnly) {
                    isTemporaryCleanupCandidate(ScopedTemporaryFiles.PUBLIC_ARTWORK, it, directory = false)
                }
            )
            CleanupAction.THEMES -> withThemeCatalogMetadata {
                val candidates = reclaimableThemeFiles(context)
                listOf(captureFileSet(
                    null, action, files, files.resolve(ThemeStoreCatalogDirectory), presenceOnly = presenceOnly,
                ) { it.name in candidates })
            }
            else -> null
        }
    }
    val active = isProcessStorageProfile(context, identity.id)
    return when (action) {
        CleanupAction.WAVEFORMS -> {
            if (!presenceOnly && isLegacyStorageShared(context, identity.id, ProfileDataItem.WAVEFORMS)) return null
            listOf(captureFileSet(identity, action, files, files.resolve(waveformsDir(context, identity.id).name), presenceOnly = presenceOnly) {
                isMeasuredCleanupPayload(StorageCategory.WAVEFORMS, it, 0L)
            })
        }
        CleanupAction.DIAGNOSTIC_LOGS -> {
            if (active && !presenceOnly && !allowActive) return null
            val directory = files.resolve("profiles/${identity.id}/diagnostics")
            listOf(captureFileSet(identity, action, files, directory, presenceOnly = presenceOnly) {
                isMeasuredCleanupPayload(StorageCategory.DIAGNOSTICS, it, it.length())
            })
        }
        CleanupAction.NETWORK -> {
            NetworkClientFactory.profileCacheRoots(context).map { root ->
                val directory = NetworkClientFactory.profileCacheDirectory(root, identity.id)
                checkNotNull(NetworkClientFactory.withProfileCacheOwner(directory) {
                    captureFileSet(identity, action, root, directory, presenceOnly = presenceOnly) {
                        okHttpCacheEntry.matches(it.name)
                    }
                })
            }.distinctBy { it.device to it.inode }
        }
        CleanupAction.IMAGES -> {
            if (!presenceOnly && ((active && !allowActive) || isLegacyStorageShared(context, identity.id, ProfileDataItem.IMAGES))) return null
            val name = resolveProfileDataDirNames(identity.id, if (presenceOnly) context.profileSharedItems(identity.id) else emptySet()).imageCacheDir
            val caches = listOf(files, cache).distinct().map { anchor ->
                captureDiskCache(identity, action, anchor, anchor.resolve(name), presenceOnly, coilCacheEntry)
            }
            val data = File(context.applicationInfo.dataDir).canonicalFile
            val metadata = ImageCacheFactory.profileMetadataFiles(identity)
            val preferences = data.resolve("shared_prefs")
            val populated = metadata.asSequence().filter { isImageMetadataPayload(preferences.resolve(it)) }
                .map { it.removeSuffix(".bak") }.toSet()
            caches + captureFileSet(identity, action, data, preferences, presenceOnly = presenceOnly) {
                it.name in metadata && it.name.removeSuffix(".bak") in populated
            }
        }
        CleanupAction.TEMPORARY_FILES -> {
            fun directory(namespace: String) = ScopedTemporaryFiles.directory(context, namespace, identity)
            listOf(
                captureFileSet(identity, action, cache, directory(ScopedTemporaryFiles.IMAGE_EDITOR), allowDirectories = true, presenceOnly = presenceOnly) {
                    isTemporaryCleanupCandidate(ScopedTemporaryFiles.IMAGE_EDITOR, it, directory = true)
                },
                captureFileSet(identity, action, cache, directory(ScopedTemporaryFiles.REWIND_CAPTURE), presenceOnly = presenceOnly) {
                    isTemporaryCleanupCandidate(ScopedTemporaryFiles.REWIND_CAPTURE, it, directory = false)
                },
                captureFileSet(identity, action, cache, directory(ScopedTemporaryFiles.PRIVATE_ARTWORK), presenceOnly = presenceOnly) {
                    isTemporaryCleanupCandidate(ScopedTemporaryFiles.PRIVATE_ARTWORK, it, directory = false)
                },
            )
        }
        else -> null
    }
}

internal fun cleanConfirmedFiles(context: Context, confirmed: List<WaveformCleanupTarget>): CleanupResult =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        fun clean(): CleanupResult = runCatching {
            val first = confirmed.first()
            val current = captureFiles(context, first.identity, first.action) ?: return@runCatching CleanupResult.SKIPPED
            if (confirmed.any { previous ->
                current.none {
                    it.identity == previous.identity && it.action == previous.action &&
                        it.directory == previous.directory && it.device == previous.device && it.inode == previous.inode &&
                        if (first.action == CleanupAction.IMAGES) it.files == previous.files else it.files.containsAll(previous.files)
                }
            }) return@runCatching CleanupResult.SKIPPED
            confirmed.forEach { root ->
                root.files.forEach { file -> ProfileResetSnapshot.deleteVerifiedTree(root.directory.resolve(file.name)) }
            }
            CleanupResult.COMPLETED
        }.getOrElse { error ->
            Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed profile files")
            CleanupResult.FAILED
        }
        if (confirmed.firstOrNull()?.action == CleanupAction.THEMES) {
            withThemeCatalogMetadata { ThemeStoreLibrary.withStableDownloads(::clean) }
        } else clean()
    }

internal fun cleanLiveFiles(context: Context, confirmed: List<WaveformCleanupTarget>, imageRevision: Long?): CleanupResult =
    DatabaseRestoreJournal.withProfileStorageMutation(context) {
        val first = confirmed.first()
        val owner = checkNotNull(first.identity)
        if (!isCurrentProcessStorageProfile(context, owner)) return@withProfileStorageMutation CleanupResult.SKIPPED
        if (first.action == CleanupAction.DIAGNOSTIC_LOGS) {
            return@withProfileStorageMutation synchronized(diagnosticFileMutationLock) {
                val current = captureFiles(context, owner, first.action, presenceOnly = true, allowActive = true)
                val verified = confirmed.all { old ->
                    current.orEmpty().any { root ->
                        root.directory == old.directory && root.device == old.device && root.inode == old.inode &&
                            old.files.all { file ->
                                root.files.any { it.name == file.name && it.device == file.device && it.inode == file.inode }
                            }
                    }
                }
                if (!verified) CleanupResult.SKIPPED
                else {
                    confirmed.forEach { root ->
                        root.files.forEach { file -> ProfileResetSnapshot.deleteVerifiedTree(root.directory.resolve(file.name)) }
                    }
                    CleanupResult.COMPLETED
                }
            }
        }
        when (first.action) {
            CleanupAction.IMAGES -> {
                val expected = coilImageCacheDir(context, owner.id).canonicalFile
                val disk = confirmed.singleOrNull { it.directory == expected }
                val metadata = confirmed.firstOrNull { it.directory.name == "shared_prefs" }
                    ?.files.orEmpty().map { it.name }.toSet()
                val verify = { captureFiles(context, owner, first.action, allowActive = true) == confirmed }
                if (isLegacyStorageShared(context, owner.id, ProfileDataItem.IMAGES) ||
                    imageRevision == null || disk == null ||
                    !ImageCacheFactory.clearBoundProfileCache(
                        context, owner, expected, imageRevision, disk.files.isNotEmpty(), metadata, verify,
                        removeOrphans = { removeConfirmedCoilOrphans(disk) },
                    )
                ) return@withProfileStorageMutation CleanupResult.SKIPPED
                // The other physical root is closed and was included in the exact preflight.
                confirmed.filter { it.directory != expected && it.directory.name != "shared_prefs" }.forEach { root ->
                    root.files.forEach { file -> ProfileResetSnapshot.deleteVerifiedTree(root.directory.resolve(file.name)) }
                }
                CleanupResult.COMPLETED
            }
            else -> CleanupResult.SKIPPED
        }
    }

private suspend fun cleanLiveNetworkCache(context: Context, confirmed: WaveformCleanupTarget): CleanupResult {
    val owner = checkNotNull(confirmed.identity)
    val directory = confirmed.directory
    val entries = confirmed.files.filter { okHttpCacheEntry.matches(it.name) }
        .groupBy { it.name.substringBefore('.') }
    repeat(8) { attempt ->
        val result = DatabaseRestoreJournal.withProfileStorageMutation(context) {
            if (profileStorageIdentity(context, owner.id) != owner) {
                return@withProfileStorageMutation NetworkClientFactory.CacheCleanup.TARGET_CHANGED
            }
            NetworkClientFactory.clearBoundProfileCache(
                directory, entries.keys,
                verify = {
                    val root = NetworkClientFactory.profileCacheRoots(context).firstOrNull {
                        NetworkClientFactory.profileCacheDirectory(it, owner.id) == directory
                    }
                    val current = root?.let {
                        captureFileSet(owner, CleanupAction.NETWORK, it, directory, presenceOnly = true) { file ->
                            okHttpCacheEntry.matches(file.name)
                        }
                    }
                    current != null && current.directory == directory &&
                        current.device == confirmed.device && current.inode == confirmed.inode
                },
                removeOrphan = { key ->
                    // OkHttp has no row or writer for these files. Remove only the confirmed inodes.
                    entries.getValue(key).forEach { old ->
                        val file = directory.resolve(old.name)
                        if (file.isFile) {
                            val node = readCleanupNode(file)
                            if (!node.directory && node.device == old.device && node.inode == old.inode) {
                                ProfileResetSnapshot.deleteVerifiedTree(file)
                            }
                        }
                    }
                },
                hasPayload = {
                    checkNotNull(directory.list()).any { name ->
                        okHttpCacheEntry.matches(name) && name.substringBefore('.') in entries
                    }
                },
            )
        }
        when (result) {
            NetworkClientFactory.CacheCleanup.COMPLETED -> return CleanupResult.COMPLETED
            NetworkClientFactory.CacheCleanup.TARGET_CHANGED -> return CleanupResult.TARGET_CHANGED
            NetworkClientFactory.CacheCleanup.RETRY -> if (attempt < 7) delay(250)
        }
    }
    Timber.tag("DataStorageCleanup").w("The selected network cache entries were still present after retrying")
    return CleanupResult.FAILED
}

internal suspend fun cleanNetworkCaches(context: Context, confirmed: List<WaveformCleanupTarget>): CleanupResult {
    val outcomes = confirmed.filter { it.files.isNotEmpty() }.map { cleanLiveNetworkCache(context, it) }
    return when {
        CleanupResult.FAILED in outcomes -> CleanupResult.FAILED
        CleanupResult.TARGET_CHANGED in outcomes -> CleanupResult.TARGET_CHANGED
        else -> CleanupResult.COMPLETED
    }
}
