package app.n_zik.android.components.settings.data

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import app.n_zik.android.components.dialog.backup.BackupContentOption
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.typography
import androidx.media3.common.Player
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.download.utils.ActiveDownloadCleanup
import app.n_zik.android.playback.services.ActiveStreamingCleanup
import app.n_zik.android.download.utils.InactiveDownloadCleanup
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreCatalogDirectory
import app.n_zik.android.components.settings.appearance.preview.themeCatalogMetadataFiles
import app.n_zik.android.components.settings.appearance.preview.withThemeCatalogMetadata
import app.n_zik.android.components.settings.common.CardCategoryLabel
import app.n_zik.android.components.settings.common.LocalSettingsPlayerRestart
import app.n_zik.android.components.settings.common.LocalSettingsTargets
import app.n_zik.android.components.settings.common.OtherSettingsEntry
import app.n_zik.android.components.settings.common.SettingsCardSectionDivider
import app.n_zik.android.components.settings.common.SettingsPlayerRestart
import app.n_zik.android.components.settings.common.settingsSearchTarget
import app.n_zik.android.core.backup.DatabaseRestoreJournal
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.components.image.PickedImageEditor
import app.n_zik.android.components.ui.screens.rewind.isExpiredRewindCapture
import app.n_zik.android.components.ui.screens.rewind.withRewindCaptures
import app.n_zik.android.core.profiles.ScopedTemporaryFiles
import app.n_zik.android.core.profiles.resolveProfileDataDirNames
import app.n_zik.android.core.profiles.profileSharedItems
import app.n_zik.android.core.profiles.ProfileDataItem
import app.n_zik.android.core.profiles.ProfileCacheLocationMigration
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.isLegacyStorageShared
import app.n_zik.android.core.profiles.isProcessStorageProfile
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.utils.debug.debugLogFiles
import app.n_zik.android.utils.normalizedSongId
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.profiles.isCurrentProcessStorageProfile
import app.n_zik.android.core.profiles.coilImageCacheDir
import app.n_zik.android.utils.debug.diagnosticFileMutationLock
import app.n_zik.android.core.profiles.waveformsDir
import app.n_zik.android.core.rescue.ProfileResetSnapshot
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.utils.coroutines.NzikDispatchers
import java.io.File
import java.io.StringReader
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import timber.log.Timber

private val cleanupInProgress = MutableStateFlow(false)
private val cleanupRevision = MutableStateFlow(0L)
internal val storageCleanupRevision = cleanupRevision.asStateFlow()
private val incompleteCleanupResult = MutableStateFlow<List<CleanupReportItem>?>(null)

internal enum class CleanupAction(
    val searchTargetId: String,
    val label: Int,
    val icon: Int,
    val description: Int,
    val dialogTitle: Int,
) {
    IMAGES(
        "data.cache.clear-images",
        R.string.settings_cache_clear_images_dialog_title,
        R.drawable.image,
        R.string.storage_cleanup_images_action_description,
        R.string.settings_cache_clear_images_dialog_title,
    ),
    STREAMING(
        "data.cache.clear-songs",
        R.string.storage_cleanup_clear_streaming_cache,
        R.drawable.music_file,
        R.string.storage_cleanup_streaming_action_description,
        R.string.storage_cleanup_clear_streaming_cache,
    ),
    DOWNLOADS(
        "data.cache.clear-downloads",
        R.string.storage_cleanup_clear_downloads,
        R.drawable.download,
        R.string.storage_cleanup_downloads_confirmed_description,
        R.string.storage_cleanup_clear_downloads,
    ),
    WAVEFORMS(
        "data.storage.clear-waveforms",
        R.string.storage_cleanup_waveforms_dialog_title,
        R.drawable.equalizer,
        R.string.storage_cleanup_waveforms_action_description,
        R.string.storage_cleanup_waveforms_dialog_title,
    ),
    NETWORK(
        "data.storage.cleanup.network",
        R.string.storage_cleanup_clear_network_cache,
        R.drawable.server,
        R.string.storage_cleanup_network_description,
        R.string.storage_cleanup_clear_network_cache,
    ),
    DIAGNOSTIC_LOGS(
        "data.storage.cleanup.diagnostic_logs",
        R.string.storage_cleanup_diagnostic_logs,
        R.drawable.trash,
        R.string.storage_cleanup_logs_action_description,
        R.string.storage_cleanup_diagnostic_logs,
    ),
    TEMPORARY_FILES(
        "data.storage.cleanup.temporary_files",
        R.string.storage_cleanup_clear_temporary_files,
        R.drawable.trash,
        R.string.storage_cleanup_temporary_action_description,
        R.string.storage_cleanup_clear_temporary_files,
    ),
    THEMES(
        "data.storage.cleanup.themes",
        R.string.storage_cleanup_clear_theme_cache,
        R.drawable.ui,
        R.string.storage_cleanup_theme_cache_description,
        R.string.storage_cleanup_clear_theme_cache,
    ),
    LYRICS(
        "data.storage.cleanup.lyrics",
        R.string.storage_cleanup_clear_lyrics,
        R.drawable.song_lyrics,
        R.string.storage_cleanup_lyrics_description,
        R.string.storage_cleanup_clear_lyrics,
    ),
    ALL(
        "data.storage.clear-all",
        R.string.storage_cleanup_all,
        R.drawable.trash,
        R.string.storage_cleanup_all_confirmed_description,
        R.string.storage_cleanup_all,
    ),
}

internal fun isStorageCleanupSearchTarget(id: String): Boolean = CleanupAction.entries.any { it.searchTargetId == id }

internal fun storageCleanupSearchLabels(id: String): List<Int> = CleanupAction.entries
    .firstOrNull { it.searchTargetId == id }
    ?.let { listOf(it.selectionLabel(), it.description) }
    .orEmpty()

private fun CleanupAction.selectionLabel(): Int = when (this) {
    CleanupAction.IMAGES -> R.string.storage_cleanup_option_cached_images
    CleanupAction.STREAMING -> R.string.storage_cleanup_option_streamed_audio
    CleanupAction.WAVEFORMS -> R.string.storage_cleanup_option_waveforms
    CleanupAction.NETWORK -> R.string.storage_cleanup_option_network_cache
    CleanupAction.DIAGNOSTIC_LOGS -> R.string.storage_cleanup_option_diagnostic_logs
    CleanupAction.TEMPORARY_FILES -> R.string.storage_cleanup_option_temporary_files
    CleanupAction.THEMES -> R.string.storage_cleanup_option_theme_catalog
    CleanupAction.LYRICS -> R.string.storage_cleanup_option_fetched_lyrics
    CleanupAction.DOWNLOADS -> R.string.storage_cleanup_option_offline_downloads
    CleanupAction.ALL -> R.string.storage_cleanup_picker_title
}

private fun CleanupAction.category(): StorageCategory = when (this) {
    CleanupAction.IMAGES -> StorageCategory.IMAGES
    CleanupAction.STREAMING -> StorageCategory.STREAMING
    CleanupAction.DOWNLOADS -> StorageCategory.DOWNLOADS
    CleanupAction.WAVEFORMS -> StorageCategory.WAVEFORMS
    CleanupAction.NETWORK -> StorageCategory.NETWORK
    CleanupAction.DIAGNOSTIC_LOGS -> StorageCategory.DIAGNOSTICS
    CleanupAction.TEMPORARY_FILES -> StorageCategory.TEMPORARY
    CleanupAction.THEMES -> StorageCategory.THEMES
    CleanupAction.LYRICS -> StorageCategory.LYRICS
    CleanupAction.ALL -> StorageCategory.OTHER_NZIK
}

private fun CleanupAction.transferredItem(): ProfileDataItem? = when (this) {
    CleanupAction.IMAGES -> ProfileDataItem.IMAGES
    CleanupAction.STREAMING -> ProfileDataItem.MEDIA_CACHE
    CleanupAction.DOWNLOADS -> ProfileDataItem.DOWNLOADS
    else -> null
}

private fun hasUnpublishedCleanupCopy(context: Context, identity: ProfileStorageIdentity, action: CleanupAction): Boolean =
    action.transferredItem()?.let { item ->
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            ProfileCacheLocationMigration.verifiedUnpublishedCopies(context, identity, item).isNotEmpty()
        }
    } == true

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

internal enum class CleanupResult { COMPLETED, SKIPPED, FAILED, SCHEDULED, TARGET_CHANGED }

private data class CleanupReportItem(
    val profileLabel: String?,
    val action: CleanupAction,
    val result: CleanupResult,
    val blockedReason: Int?,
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
        StorageCategory.THEMES -> file.name in themeCatalogMetadataFiles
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
                listOf(captureFileSet(
                    null, action, files, files.resolve(ThemeStoreCatalogDirectory), presenceOnly = presenceOnly,
                ) { isMeasuredCleanupPayload(StorageCategory.THEMES, it, 0L) })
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

internal fun cleanConfirmedWaveforms(context: Context, confirmed: WaveformCleanupTarget): CleanupResult =
    cleanConfirmedFiles(context, listOf(confirmed))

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
        if (confirmed.firstOrNull()?.action == CleanupAction.THEMES) withThemeCatalogMetadata(::clean) else clean()
    }

private fun cleanLiveFiles(context: Context, confirmed: List<WaveformCleanupTarget>, imageRevision: Long?): CleanupResult =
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

private suspend fun cleanNetworkCaches(context: Context, confirmed: List<WaveformCleanupTarget>): CleanupResult {
    val outcomes = confirmed.filter { it.files.isNotEmpty() }.map { cleanLiveNetworkCache(context, it) }
    return when {
        CleanupResult.FAILED in outcomes -> CleanupResult.FAILED
        CleanupResult.TARGET_CHANGED in outcomes -> CleanupResult.TARGET_CHANGED
        else -> CleanupResult.COMPLETED
    }
}

@UnstableApi
private suspend fun cleanActiveMedia(
    context: Context,
    streaming: ConfirmedStorageTarget.ActiveStreaming?,
    downloads: ConfirmedStorageTarget.ActiveDownloads?,
    binder: PlayerServiceModern.Binder?,
    restart: SettingsPlayerRestart?,
): Pair<CleanupResult?, CleanupResult?> {
    val (mediaId, playing) = withContext(NzikDispatchers.UI) {
        val player = binder?.player
        val item = player?.currentMediaItem
        val reading = player?.playWhenReady == true &&
            player.playbackState in setOf(Player.STATE_BUFFERING, Player.STATE_READY)
        item?.mediaId to item?.normalizedSongId?.takeIf { reading }
    }
    val streamed = streaming?.let {
        cleanStorageOr(ActiveStreamingCleanup.Outcome.FAILED) {
            ActiveStreamingCleanup.removeConfirmed(context, it.target, binder?.streamingCleanupCache, playing)
        }
    }
    val streamingUsesPlayer = streamed == ActiveStreamingCleanup.Outcome.BUSY
    val downloadsUsePlayer = downloads?.let {
        it.includesPlaying && (it.target.hasProtectedEntries || it.target.protects(mediaId))
    } == true
    if (binder == null || restart == null || (!streamingUsesPlayer && !downloadsUsePlayer)) {
        val downloaded = downloads?.let {
            cleanStorageOr(CleanupResult.FAILED) {
                ActiveDownloadCleanup.execute(context, it.target) { binder?.player?.currentMediaItem?.mediaId }
                    .asCleanupResult(it.target.hasProtectedEntries)
            }
        }
        return streamed?.asCleanupResult() to downloaded
    }

    val streamingCleanup = CompletableDeferred<ActiveStreamingCleanup.Outcome>()
    val downloadCleanup = CompletableDeferred<CleanupResult>()
    val replacement = CompletableDeferred<Boolean>()
    val afterPlaybackStops: ((ActiveStreamingCleanup.BoundCache?) -> Unit)? = if (streamingUsesPlayer && streaming != null) {
        { bound ->
            streamingCleanup.complete(
                runCatching { ActiveStreamingCleanup.removeConfirmed(context, streaming.target, bound, playing = null) }
                    .getOrElse { error ->
                        Timber.tag("DataStorageCleanup").w(error, "Could not clean the stopped player's streaming cache")
                        ActiveStreamingCleanup.Outcome.FAILED
                    },
            )
        }
    } else null
    val afterDestruction: (suspend () -> Unit)? = downloads?.let { confirmed ->
        suspend {
            downloadCleanup.complete(cleanStorageOr(CleanupResult.FAILED) {
                if (confirmed.includesPlaying) {
                    ActiveDownloadCleanup.executeAfterPlayerDestruction(context, confirmed.target).asCleanupResult()
                } else {
                    ActiveDownloadCleanup.execute(context, confirmed.target) { null }
                        .asCleanupResult(confirmed.target.hasProtectedEntries)
                }
            })
            Unit
        }
    }
    withContext(NzikDispatchers.UI) {
        restart(binder, afterPlaybackStops, afterDestruction) { replacement.complete(it) }
    }
    val restored = replacement.await()
    val streamingResult = streaming?.let {
        when {
            !isCurrentProcessStorageProfile(context, it.target.bound.owner) -> CleanupResult.TARGET_CHANGED
            !streamingUsesPlayer -> streamed?.asCleanupResult()
            restored && streamingCleanup.isCompleted -> streamingCleanup.await().asCleanupResult()
            else -> CleanupResult.FAILED
        }
    }
    val downloadResult = downloads?.let {
        when {
            !isCurrentProcessStorageProfile(context, it.target.commands.consumer) -> CleanupResult.TARGET_CHANGED
            restored && downloadCleanup.isCompleted -> downloadCleanup.await()
            else -> CleanupResult.FAILED
        }
    }
    return streamingResult to downloadResult
}

private suspend fun <T> cleanStorageOr(failure: T, action: suspend () -> T): T = try {
    action()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed active media cache")
    failure
}

private fun ActiveStreamingCleanup.Outcome.asCleanupResult(): CleanupResult = when (this) {
    ActiveStreamingCleanup.Outcome.COMPLETED -> CleanupResult.COMPLETED
    ActiveStreamingCleanup.Outcome.TARGET_CHANGED -> CleanupResult.TARGET_CHANGED
    ActiveStreamingCleanup.Outcome.BUSY, ActiveStreamingCleanup.Outcome.FAILED -> CleanupResult.FAILED
}

private fun ActiveDownloadCleanup.Outcome.asCleanupResult(keptPlaying: Boolean = false): CleanupResult = when (this) {
    ActiveDownloadCleanup.Outcome.COMPLETED -> if (keptPlaying) CleanupResult.SKIPPED else CleanupResult.COMPLETED
    ActiveDownloadCleanup.Outcome.SKIPPED -> CleanupResult.SKIPPED
    ActiveDownloadCleanup.Outcome.FAILED -> CleanupResult.FAILED
}

private val verifiedActions = setOf(
    CleanupAction.IMAGES, CleanupAction.STREAMING, CleanupAction.DOWNLOADS, CleanupAction.WAVEFORMS, CleanupAction.DIAGNOSTIC_LOGS,
    CleanupAction.TEMPORARY_FILES, CleanupAction.NETWORK, CleanupAction.LYRICS,
)

private sealed interface ConfirmedStorageTarget {
    val files: List<String>

    data class FileSet(val target: List<WaveformCleanupTarget>) : ConfirmedStorageTarget {
        override val files get() = target.flatMap { root -> root.files.map { "${root.directory.name}/${it.name}" } }
    }

    data class LiveFiles(val target: List<WaveformCleanupTarget>, val imageRevision: Long? = null) : ConfirmedStorageTarget {
        override val files get() = target.flatMap { root -> root.files.map { "${root.directory.name}/${it.name}" } }
    }

    data class Lyrics(val target: FetchedLyricsCleanup) : ConfirmedStorageTarget {
        override val files get() = listOf(target.owner.id)
    }

    data class InactiveMedia(val target: InactiveDownloadCleanup.Target) : ConfirmedStorageTarget {
        override val files get() = target.displayedFiles
    }

    data class ActiveStreaming(val target: ActiveStreamingCleanup.Target) : ConfirmedStorageTarget {
        override val files get() = target.displayedFiles
    }

    data class ActiveDownloads(
        val target: ActiveDownloadCleanup.Target,
        val includesPlaying: Boolean,
    ) : ConfirmedStorageTarget {
        override val files get() = target.confirmedEntries(includesPlaying).flatMap { entry ->
            listOf(entry.request.id) + entry.spans.map { it.file.relativeTo(target.root).invariantSeparatorsPath }
        }
    }
}

private data class CleanupPlanItem(
    val profile: ProfileStorageUsage?,
    val action: CleanupAction,
    val target: ConfirmedStorageTarget?,
    val blockedReason: Int? = null,
)

private data class StorageCleanupPlan(
    val targets: List<CleanupPlanItem>,
    val scopeLabel: String,
    val actions: Set<CleanupAction>,
    val global: Boolean,
)

private fun Result<Boolean>.asCleanupResult(): CleanupResult = fold(
    onSuccess = { if (it) CleanupResult.COMPLETED else CleanupResult.SKIPPED },
    onFailure = { error ->
        if (error is CancellationException) throw error
        Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed inactive media cache")
        CleanupResult.FAILED
    },
)

@UnstableApi
@Composable
internal fun DataStorageCleanup(
    profiles: List<ProfileStorageUsage>,
    selected: ProfileStorageUsage?,
) {
    val context = LocalContext.current.applicationContext
    val scope = if (selected == null) profiles else listOf(selected)
    val binder = LocalPlayerServiceBinder.current
    val restartPlayer = LocalSettingsPlayerRestart.current
    val planningScope = rememberCoroutineScope()
    var choosing by remember(selected?.identity) { mutableStateOf(false) }
    val eligibleActions = CleanupAction.entries.filter { it != CleanupAction.ALL && (it != CleanupAction.THEMES || selected == null) }
    val cacheActions = eligibleActions.filterNot { it == CleanupAction.DOWNLOADS || it == CleanupAction.DIAGNOSTIC_LOGS }.toSet()
    var choices by remember(selected?.identity) { mutableStateOf(emptySet<CleanupAction>()) }
    var planning by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<StorageCleanupPlan?>(null) }
    val inProgress by cleanupInProgress.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val incompleteResult by incompleteCleanupResult.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val searchRegistry = LocalSettingsTargets.current
    val searchAction = CleanupAction.entries.firstOrNull { it.searchTargetId == searchRegistry?.storageEntryTarget }
    val searchProfile = searchRegistry?.storageProfileTarget
    LaunchedEffect(searchAction, searchProfile, selected?.identity, inProgress, incompleteResult) {
        if (searchRegistry != null && !searchRegistry.storageCleanupOpened &&
            (searchAction == CleanupAction.ALL || searchAction in eligibleActions) &&
            searchRegistry.storageEntryTarget == searchAction?.searchTargetId &&
            (searchProfile == null || searchProfile == selected?.identity) && !planning &&
            !cleanupInProgress.value && incompleteCleanupResult.value == null
        ) {
            searchRegistry.storageCleanupOpened = true
            choices = emptySet()
            choosing = true
        }
    }
    SettingsCardSectionDivider()
    CardCategoryLabel(stringResource(if (selected == null) R.string.storage_cleanup_global_title else R.string.storage_cleanup_profile_title))

    fun unavailableReason(profile: ProfileStorageUsage, action: CleanupAction): Int? =
        when {
            action == CleanupAction.IMAGES && isLegacyStorageShared(context, profile.identity.id, ProfileDataItem.IMAGES) ->
                R.string.storage_cleanup_separation_pending
            action == CleanupAction.WAVEFORMS && ProfileDataItem.WAVEFORMS in profile.sharedItems ->
                R.string.storage_cleanup_separation_pending
            action == CleanupAction.DOWNLOADS && ProfileDataItem.DOWNLOADS in profile.sharedItems ->
                R.string.storage_cleanup_separation_pending
            action == CleanupAction.STREAMING && ProfileDataItem.MEDIA_CACHE in profile.sharedItems ->
                R.string.storage_cleanup_separation_pending
            action !in verifiedActions && action != CleanupAction.ALL -> R.string.storage_cleanup_unverified
            else -> null
        }

    suspend fun inspect(profile: ProfileStorageUsage, action: CleanupAction): CleanupPlanItem? {
        var reason = unavailableReason(profile, action)
        val streaming = binder?.streamingCleanupCache
        val hasData = withContext(NzikDispatchers.DATA) {
            try {
                when (action) {
                    CleanupAction.DOWNLOADS, CleanupAction.STREAMING -> {
                        val kind = if (action == CleanupAction.DOWNLOADS) InactiveDownloadCleanup.Kind.DOWNLOADS
                            else InactiveDownloadCleanup.Kind.STREAMING
                        val onDisk = InactiveDownloadCleanup.hasData(context, profile.identity, kind)
                        onDisk || (reason == null && binder != null && isProcessStorageProfile(context, profile.identity.id) &&
                            if (action == CleanupAction.DOWNLOADS) ActiveDownloadCleanup.hasEntries(context)
                            else ActiveStreamingCleanup.hasData(context, profile.identity, streaming))
                    }
                    else -> captureFiles(context, profile.identity, action, presenceOnly = true)
                        .orEmpty().any { it.files.isNotEmpty() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("DataStorageCleanup").w(error, "Could not inspect a cleanup category")
                reason = R.string.storage_cleanup_unverified
                profile.bytes.getOrDefault(action.category(), 0L) > 0L
            }
        }
        if (!hasData) {
            if (action.category() !in profile.fileCategories) return null
            return CleanupPlanItem(profile, action, null, reason ?: R.string.storage_cleanup_unverified)
        }
        return CleanupPlanItem(profile, action, null, reason)
    }

    suspend fun capture(profile: ProfileStorageUsage, action: CleanupAction): CleanupPlanItem {
        val blocked = unavailableReason(profile, action)
        if (blocked != null) return CleanupPlanItem(profile, action, null, blocked)
        return try {
            if (withContext(NzikDispatchers.DATA) { hasUnpublishedCleanupCopy(context, profile.identity, action) }) {
                return CleanupPlanItem(profile, action, null, R.string.settings_cache_location_change_pending)
            }
            val target = withContext(NzikDispatchers.DATA) {
                if (action == CleanupAction.DOWNLOADS || action == CleanupAction.STREAMING) {
                    val kind = if (action == CleanupAction.DOWNLOADS) InactiveDownloadCleanup.Kind.DOWNLOADS
                        else InactiveDownloadCleanup.Kind.STREAMING
                    val active = isProcessStorageProfile(context, profile.identity.id)
                    val live = if (active && binder != null) {
                        try {
                            val (current, canRestart) = withContext(NzikDispatchers.UI) {
                                binder.player.currentMediaItem to (restartPlayer != null && binder.canRestartFromSettings)
                            }
                            if (action == CleanupAction.DOWNLOADS) {
                                ActiveDownloadCleanup.capture(context, profile.identity, current?.mediaId)
                                    ?.let { ConfirmedStorageTarget.ActiveDownloads(it, canRestart) }
                            } else {
                                ActiveStreamingCleanup.capture(
                                    context, profile.identity, binder.streamingCleanupCache,
                                    current?.normalizedSongId, includeReading = true,
                                )
                                    ?.let { ConfirmedStorageTarget.ActiveStreaming(it) }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("DataStorageCleanup").w(error, "Live cleanup could not verify the Media3 target")
                            null
                        }
                    } else null
                    if (active) live
                    else DatabaseRestoreJournal.withProfileStorageMutation(context) {
                        InactiveDownloadCleanup.capture(context, profile.identity, kind)?.let { ConfirmedStorageTarget.InactiveMedia(it) }
                    }
                } else {
                    DatabaseRestoreJournal.withProfileStorageMutation(context) {
                        val live = action in setOf(CleanupAction.IMAGES, CleanupAction.NETWORK, CleanupAction.DIAGNOSTIC_LOGS) &&
                            isProcessStorageProfile(context, profile.identity.id)
                        if (live && action == CleanupAction.IMAGES) {
                            ImageCacheFactory.captureCleanupState { revision ->
                                captureFiles(context, profile.identity, action, allowActive = true)?.let { files ->
                                    ConfirmedStorageTarget.LiveFiles(files, revision)
                                }
                            }
                        } else if (action == CleanupAction.NETWORK) {
                            captureFiles(context, profile.identity, action, presenceOnly = true)
                                ?.let { ConfirmedStorageTarget.LiveFiles(it) }
                        } else {
                            captureFiles(context, profile.identity, action, allowActive = live)?.let { files ->
                                if (live) ConfirmedStorageTarget.LiveFiles(files) else ConfirmedStorageTarget.FileSet(files)
                            }
                        }
                    }
                }
            }
            val executable = target?.takeIf { it.files.isNotEmpty() }
            val hasProtectedDownloads = target is ConfirmedStorageTarget.ActiveDownloads &&
                !target.includesPlaying && target.target.hasProtectedEntries
            CleanupPlanItem(
                profile, action, executable,
                when {
                    hasProtectedDownloads -> R.string.storage_cleanup_download_playing
                    target == null && action in setOf(CleanupAction.STREAMING, CleanupAction.DOWNLOADS) -> R.string.storage_cleanup_active_files
                    target == null -> R.string.storage_cleanup_unverified
                    executable == null && action in setOf(CleanupAction.STREAMING, CleanupAction.DOWNLOADS) &&
                        action.category() in profile.fileCategories -> R.string.storage_cleanup_unverified
                    executable == null -> R.string.storage_cleanup_no_files
                    else -> null
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DataStorageCleanup").w(error, "Could not confirm the profile cleanup target")
            CleanupPlanItem(profile, action, null, R.string.storage_cleanup_unverified)
        }
    }

    fun planCleanup(actions: Set<CleanupAction>) {
        val profilesAtClick = scope.toList()
        val globalAtClick = selected == null
        val scopeLabel = selected?.label ?: context.getString(R.string.storage_cleanup_all_profiles)
        choosing = false
        planning = true
        planningScope.launch {
            try {
                val confirmed = profilesAtClick.flatMap { profile ->
                    actions.mapNotNull { category ->
                        if (category == CleanupAction.THEMES) return@mapNotNull null
                        if (category == CleanupAction.LYRICS) {
                            return@mapNotNull withContext(NzikDispatchers.DATA) {
                                try {
                                    captureFetchedLyrics(context, profile.identity)?.let {
                                        CleanupPlanItem(profile, category, ConfirmedStorageTarget.Lyrics(it))
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    Timber.tag("DataStorageCleanup").w(error, "Could not verify fetched lyrics")
                                    CleanupPlanItem(profile, category, null, R.string.storage_cleanup_unverified)
                                }
                            }
                        }
                        val candidate = inspect(profile, category) ?: return@mapNotNull null
                        if (candidate.blockedReason != null) candidate else capture(profile, category)
                    }
                }
                val sharedActions = if (globalAtClick) {
                    actions.intersect(setOf(CleanupAction.TEMPORARY_FILES, CleanupAction.THEMES))
                } else emptySet()
                val installation = sharedActions.mapNotNull { category ->
                    withContext(NzikDispatchers.DATA) {
                        DatabaseRestoreJournal.withProfileStorageMutation(context) {
                            runCatching { captureFiles(context, null, category) }.fold(
                                onSuccess = { files -> files?.let { ConfirmedStorageTarget.FileSet(it) }
                                    ?.takeIf { it.files.isNotEmpty() }?.let { CleanupPlanItem(null, category, it) } },
                                onFailure = { error ->
                                    Timber.tag("DataStorageCleanup").w(error, "Could not confirm installation cleanup")
                                    CleanupPlanItem(null, category, null, R.string.storage_cleanup_unverified)
                                },
                            )
                        }
                    }
                }
                val targets = confirmed + installation
                confirmation = StorageCleanupPlan(targets, scopeLabel, actions, globalAtClick)
            } finally {
                planning = false
            }
        }
    }

    val canChooseCleanup = !planning && !cleanupInProgress.value && incompleteCleanupResult.value == null
    OtherSettingsEntry(
        title = stringResource(R.string.storage_cleanup_picker_title),
        text = stringResource(R.string.storage_cleanup_picker_description),
        icon = R.drawable.trash,
        modifier = Modifier.testTag("data.storage.cleanup.all"),
        isEnabled = canChooseCleanup,
        onClick = {
            if (canChooseCleanup) {
                choices = emptySet()
                choosing = true
            }
        },
    )

    DialogPresence(visible = choosing) {
        DialogFrame(
            title = stringResource(R.string.storage_cleanup_picker_title),
            onDismiss = { choosing = false },
            footer = {
                ButtonRow(listOf(
                    DialogButton(stringResource(R.string.common_action_cancel), { choosing = false }, danger = true),
                    DialogButton(
                        text = stringResource(R.string.storage_cleanup_review_selection),
                        onClick = { planCleanup(choices) },
                        enabled = choices.isNotEmpty(), primary = true,
                    ),
                ))
            },
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                BackupContentOption(
                    R.string.storage_cleanup_select_caches, R.string.storage_cleanup_select_caches_description,
                    selected = choices.containsAll(cacheActions),
                ) {
                    choices = if (choices.containsAll(cacheActions)) choices - cacheActions else choices + cacheActions
                }
                BackupContentOption(
                    R.string.storage_cleanup_select_everything, R.string.storage_cleanup_select_everything_description,
                    selected = choices.containsAll(eligibleActions),
                    modifier = Modifier.settingsSearchTarget(CleanupAction.ALL.searchTargetId),
                ) {
                    choices = if (choices.containsAll(eligibleActions)) emptySet() else eligibleActions.toSet()
                }
                CardCategoryLabel(stringResource(R.string.storage_cleanup_cache_group))
                for (action in eligibleActions.filter { it in cacheActions }) {
                    BackupContentOption(action.selectionLabel(), action.description, action in choices,
                        modifier = Modifier.settingsSearchTarget(action.searchTargetId)) {
                        choices = if (action in choices) choices - action else choices + action
                    }
                }
                CardCategoryLabel(stringResource(R.string.storage_cleanup_delete_group))
                for (action in eligibleActions.filterNot { it in cacheActions }) {
                    BackupContentOption(action.selectionLabel(), action.description, action in choices,
                        modifier = Modifier.settingsSearchTarget(action.searchTargetId)) {
                        choices = if (action in choices) choices - action else choices + action
                    }
                }
            }
        }
    }

    DialogPresence(target = confirmation) { plan ->
        val blocked = plan.targets.isNotEmpty() && plan.targets.none { it.target != null } &&
            plan.targets.any { it.blockedReason != R.string.storage_cleanup_no_files }
        val description = when {
            blocked -> stringResource(R.string.storage_cleanup_dialog_unavailable)
            plan.targets.none { it.target != null } -> stringResource(R.string.storage_cleanup_no_files)
            else -> stringResource(R.string.storage_cleanup_selected_confirmation)
        }
        val containsDownloads = plan.targets.any { it.action == CleanupAction.DOWNLOADS && it.target != null }
        val details = buildString {
            append(context.getString(R.string.storage_cleanup_dialog_scope, plan.scopeLabel, description))
            if (plan.global) {
                val verifiedProfiles = plan.targets.filter { it.target != null }.mapNotNull { it.profile }
                    .distinctBy { it.identity }
                if (verifiedProfiles.isNotEmpty()) {
                    append('\n')
                    append(verifiedProfiles.joinToString("\n") { it.label })
                }
            }
            append("\n\n")
            append(plan.actions.joinToString("\n") { context.getString(it.selectionLabel()) })
            plan.targets.forEach { item ->
                val reason = item.blockedReason?.takeUnless { it == R.string.storage_cleanup_no_files } ?: return@forEach
                append('\n')
                append(context.getString(
                    R.string.storage_cleanup_target_detail,
                    item.profile?.label ?: context.getString(R.string.storage_breakdown_installation),
                    context.getString(item.action.selectionLabel()),
                    context.getString(reason),
                ))
            }
            val restartNotice = when {
                plan.targets.any { (it.target as? ConfirmedStorageTarget.ActiveDownloads)?.includesPlaying == true } ->
                    R.string.storage_cleanup_media_restart_notice
                plan.targets.any { it.target is ConfirmedStorageTarget.ActiveStreaming } ->
                    R.string.storage_cleanup_streaming_restart_notice
                else -> null
            }
            if (restartNotice != null) {
                append("\n\n")
                append(context.getString(restartNotice))
            }
            if (containsDownloads) {
                append(' ')
                append(context.getString(R.string.storage_cleanup_downloads_warning))
            }
        }
        if (plan.targets.none { it.target != null }) {
            DialogFrame(
                onDismiss = { confirmation = null },
                title = stringResource(R.string.storage_cleanup_picker_title),
                footer = {
                    ButtonRow(listOf(DialogButton(
                        stringResource(R.string.common_action_close), { confirmation = null }, danger = true,
                    )))
                },
            ) {
                BasicText(
                    details,
                    style = typography().s.copy(color = colorPalette().text),
                )
            }
        } else ConfirmationDialog(
            title = stringResource(R.string.storage_cleanup_picker_title),
            confirmText = stringResource(
                R.string.common_action_clear,
            ),
            text = details,
            bodyModifier = Modifier.testTag("data.storage.cleanup.confirmation"),
            onDismiss = { confirmation = null },
            onConfirm = {
                confirmation = null
                if (incompleteCleanupResult.value != null || !cleanupInProgress.compareAndSet(false, true)) {
                    return@ConfirmationDialog
                }
                NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
                    try {
                        val targets = plan.targets.filter { it.target != null || it.blockedReason != R.string.storage_cleanup_no_files }
                        val outcomes = withContext(NzikDispatchers.DATA) {
                            val pairedMediaResults = mutableMapOf<InactiveDownloadCleanup.Target, CleanupResult>()
                            val activeMediaResults = mutableMapOf<ProfileStorageIdentity, Pair<CleanupResult?, CleanupResult?>>()
                            targets.map { item ->
                                try {
                                    val inactive = item.target as? ConfirmedStorageTarget.InactiveMedia
                                    inactive?.let { pairedMediaResults[it.target] }?.let { return@map it }
                                    val owner = item.profile?.identity
                                    if (owner != null && profileStorageIdentity(context, owner.id) != owner) {
                                        return@map CleanupResult.TARGET_CHANGED
                                    }
                                    if (owner != null && hasUnpublishedCleanupCopy(context, owner, item.action)) {
                                        return@map CleanupResult.SKIPPED
                                    }
                                    when (val target = item.target) {
                                        null -> CleanupResult.SKIPPED
                                        is ConfirmedStorageTarget.FileSet -> {
                                            if (item.action == CleanupAction.TEMPORARY_FILES) {
                                                withRewindCaptures { cleanConfirmedFiles(context, target.target) }
                                            } else cleanConfirmedFiles(context, target.target)
                                        }
                                        is ConfirmedStorageTarget.LiveFiles -> {
                                            if (item.action == CleanupAction.NETWORK) cleanNetworkCaches(context, target.target)
                                            else cleanLiveFiles(context, target.target, target.imageRevision)
                                        }
                                        is ConfirmedStorageTarget.Lyrics -> clearFetchedLyrics(context, target.target)
                                        is ConfirmedStorageTarget.InactiveMedia -> DatabaseRestoreJournal.withProfileStorageMutation(context) {
                                            val other = plan.targets.firstOrNull { candidate ->
                                                candidate.action != item.action && candidate.profile?.identity == owner &&
                                                    candidate.target is ConfirmedStorageTarget.InactiveMedia
                                            }
                                            val otherMedia = other?.target as? ConfirmedStorageTarget.InactiveMedia
                                            if (other != null && otherMedia != null && owner != null &&
                                                !hasUnpublishedCleanupCopy(context, owner, other.action)
                                            ) {
                                                val (first, second) = InactiveDownloadCleanup.executeTogether(context, target.target, otherMedia.target)
                                                pairedMediaResults[otherMedia.target] = second.asCleanupResult()
                                                first.asCleanupResult()
                                            } else if (InactiveDownloadCleanup.execute(context, target.target)) CleanupResult.COMPLETED
                                            else CleanupResult.SKIPPED
                                        }
                                        is ConfirmedStorageTarget.ActiveStreaming, is ConfirmedStorageTarget.ActiveDownloads -> {
                                            val activeOwner = checkNotNull(owner)
                                            val (streaming, downloads) = activeMediaResults.getOrPut(activeOwner) {
                                                val ready = targets.filter { candidate ->
                                                    candidate.profile?.identity == activeOwner &&
                                                        (candidate.target is ConfirmedStorageTarget.ActiveStreaming ||
                                                            candidate.target is ConfirmedStorageTarget.ActiveDownloads) &&
                                                        !hasUnpublishedCleanupCopy(context, activeOwner, candidate.action)
                                                }
                                                cleanActiveMedia(
                                                    context,
                                                    ready.firstNotNullOfOrNull { it.target as? ConfirmedStorageTarget.ActiveStreaming },
                                                    ready.firstNotNullOfOrNull { it.target as? ConfirmedStorageTarget.ActiveDownloads },
                                                    binder,
                                                    restartPlayer,
                                                )
                                            }
                                            (if (target is ConfirmedStorageTarget.ActiveStreaming) streaming else downloads)
                                                ?: CleanupResult.SKIPPED
                                        }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed profile storage")
                                    CleanupResult.FAILED
                                }
                            }
                        }
                        if (outcomes.any { it == CleanupResult.SKIPPED || it == CleanupResult.FAILED || it == CleanupResult.TARGET_CHANGED }) {
                            incompleteCleanupResult.value = targets.zip(outcomes) { item, outcome ->
                                CleanupReportItem(item.profile?.label, item.action, outcome, item.blockedReason)
                            }
                        } else if (outcomes.any { it == CleanupResult.COMPLETED }) {
                            Toaster.s(R.string.storage_cleanup_completed)
                        }
                        WaveformExtractor.refreshSignal.tryEmit(System.currentTimeMillis())
                    } finally {
                        cleanupRevision.value++
                        cleanupInProgress.value = false
                    }
                }
            },
        )
    }
    DialogPresence(target = incompleteResult) { report ->
        val result = stringResource(
            R.string.storage_cleanup_result_counts,
            report.count { it.result == CleanupResult.COMPLETED },
            report.count { it.result == CleanupResult.SKIPPED || it.result == CleanupResult.TARGET_CHANGED },
            report.count { it.result == CleanupResult.FAILED },
        )
        val dismiss: () -> Unit = { incompleteCleanupResult.compareAndSet(report, null) }
        DialogFrame(
            onDismiss = dismiss,
            title = stringResource(R.string.storage_breakdown_title),
            footer = {
                ButtonRow(listOf(DialogButton(
                    stringResource(R.string.common_action_close), dismiss, danger = true,
                )))
            },
        ) {
            val style = typography().s.copy(color = colorPalette().text)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                BasicText(result, style = style)
                report.forEach { item ->
                    val reason = when (item.result) {
                        CleanupResult.FAILED -> R.string.storage_cleanup_failed
                        CleanupResult.TARGET_CHANGED -> R.string.storage_cleanup_target_changed
                        CleanupResult.SKIPPED -> item.blockedReason ?: R.string.storage_cleanup_unverified
                        else -> null
                    }
                    if (reason != null) {
                        BasicText(
                            stringResource(
                                R.string.storage_cleanup_target_detail,
                                item.profileLabel ?: stringResource(R.string.storage_breakdown_installation),
                                stringResource(item.action.selectionLabel()),
                                stringResource(reason),
                            ),
                            style = style,
                        )
                    }
                }
            }
        }
    }
}
