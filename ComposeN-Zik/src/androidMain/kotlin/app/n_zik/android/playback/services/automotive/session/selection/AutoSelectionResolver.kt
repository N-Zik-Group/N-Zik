package app.n_zik.android.playback.services.automotive.session.selection

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.android.core.media.withPodcastSourceFallback
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.isExcludedByDuration
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.collections.autoCollectionActionParent
import app.n_zik.android.playback.services.automotive.browse.collections.loadAutoCollectionQueue
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.browse.handlers.canBrowseAutoDeviceFolder
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoDeviceFolderParent
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoDeviceFolder
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeSongs
import app.n_zik.android.playback.services.automotive.browse.home.HOME_GROUP
import app.n_zik.android.playback.services.automotive.browse.home.resolveHomeRail
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants.ID_QUICK_PICKS
import app.n_zik.android.playback.services.automotive.session.queue.savedPlaylistPlaybackId
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube

/** Resolves the selected browse item without owning its publication or application. */
@UnstableApi
internal class AutoSelectionResolver(
    private val context: Context,
    private val database: Database,
    private val downloadHelper: MyDownloadHelper,
    private val autoBrowseTree: AutoBrowseTree,
    private val playlistPlaybackSource: AutoPlaylistPlaybackSource,
    private val accessPolicy: () -> AutoAccessPolicy,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
) {
    /** Resolves a selection or queue action against the current browse session. */
    suspend fun resolve(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val generation = Innertube.browseSessionGeneration.value
        val requestedIndex = if (startIndex == -1) 0 else startIndex
        val selectedId = mediaItems.getOrNull(requestedIndex)?.mediaId
            ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
        if (selectedId == MediaItem.DEFAULT_MEDIA_ID) {
            val resolved = AutoPlaybackRequestResolver(context, database, accessPolicy())
                .resolve(mediaItems[requestedIndex].requestMetadata)
            return MediaSession.MediaItemsWithStartPosition(resolved, 0, startPositionMs)
        }
        val scopedAction = AutoMediaIdContract.isScopedAction(selectedId)
        if (AutoMediaIdContract.isScopedSelection(selectedId) || scopedAction) {
            return resolveScopedSelection(selectedId, scopedAction, startPositionMs)
        }
        val playlistShuffle = AutoMediaIdContract.parsePlaylistShuffle(selectedId)
        val playlistPlayAll = AutoMediaIdContract.parsePlaylistPlayAll(selectedId)
        if (AutoMediaIdContract.isDeviceGroupCategoryAction(selectedId)) {
            return resolveDeviceGroup(selectedId, playlistPlayAll, playlistShuffle)
        }
        val collectionCategory = autoCollectionActionParent(selectedId)
        val actionParent = actionParent(selectedId, playlistShuffle, playlistPlayAll)
        if (actionParent != null && collectionCategory == null) {
            resolveDisplayed(selectedId, actionParent, playlistShuffle)?.let { return it }
            resolveSongCategory(selectedId, actionParent)?.let { return it }
        }
        if (playlistPlayAll != null) {
            val parentalControl = AutoParentalControl(context)
            val songs = playlistPlaybackSource.songs(playlistPlayAll).filter { parentalControl.allowsTitle(it.title) }
            return MediaSession.MediaItemsWithStartPosition(playlistPlaybackSource.queueItems(playlistPlayAll, songs), 0, 0)
        }
        val excludedIds = DislikedExclusion.excludedSongIds(context, database)
        resolveQueueAction(selectedId, collectionCategory, playlistShuffle, excludedIds, generation)?.let { return it }
        return resolveSong(selectedId, startPositionMs, excludedIds, generation)
    }

    private fun actionParent(selectedId: String, playlistShuffle: String?, playlistPlayAll: String?): String? = when {
        playlistShuffle != null -> "${PlayerServiceModern.PLAYLIST}/$playlistShuffle"
        playlistPlayAll != null -> "${PlayerServiceModern.PLAYLIST}/$playlistPlayAll"
        selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE -> AutoSessionConstants.ID_QUICK_PICKS
        selectedId.endsWith("_SHUFFLE") -> selectedId.removeSuffix("_SHUFFLE")
        selectedId.endsWith("_PLAY_ALL") -> selectedId.removeSuffix("_PLAY_ALL")
        else -> null
    }

    private suspend fun resolveDisplayed(
        selectedId: String,
        actionParent: String,
        playlistShuffle: String?,
    ): MediaSession.MediaItemsWithStartPosition? {
        if (isAutoDeviceFolderParent(actionParent) && !canBrowseAutoDeviceFolder(context, actionParent)) {
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        }
        val displayed = autoBrowseTree.selectionStore.itemsForParent(actionParent)
        if (displayed.isNullOrEmpty()) return null
        val eligibleItems = accessPolicy().eligible(displayed, actionParent)
        val allowedItems = if (actionParent == ID_QUICK_PICKS) retainScannedAutoTracks(context, eligibleItems)
            else eligibleItems
        val source = autoCollectionSource(database, actionParent)
        val online = accessPolicy().online
        val allowed = allowedItems.map { source?.tag(it.value) ?: it.value.withAutoOrigin(actionParent, online) }.let { eligible ->
            if (playlistShuffle == null) eligible else {
                val excluded = DislikedExclusion.excludedSongIds(context, database)
                eligible.filter { AutoAccessPolicy.canonicalId(it) !in excluded }
            }
        }
        val queue = if (AutoMediaIdContract.isShuffle(selectedId)) allowed.shuffled() else allowed
        return MediaSession.MediaItemsWithStartPosition(queue, 0, 0)
    }

    private suspend fun resolveDeviceGroup(
        selectedId: String,
        playlistPlayAll: String?,
        playlistShuffle: String?,
    ): MediaSession.MediaItemsWithStartPosition {
        val token = playlistPlayAll ?: playlistShuffle ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        val group = AutoMediaIdContract.deviceGroupFromAction(token)
            ?: return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        val songs = autoBrowseTree.deviceGroupsHandler.playableSongs(group, context, database)
        val playable = playlistPlaybackSource.queueItems(token, songs)
        val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) playable.shuffled() else playable
        return MediaSession.MediaItemsWithStartPosition(ordered, 0, 0)
    }

    private suspend fun resolveQueueAction(
        selectedId: String,
        collectionCategory: String?,
        playlistShuffle: String?,
        excludedIds: Set<String>,
        generation: Long,
    ): MediaSession.MediaItemsWithStartPosition? {
        if (selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE || selectedId == AutoSessionConstants.ID_LUCKY_SHUFFLE.replace("_SHUFFLE", "_PLAY_ALL")) {
            return resolveQuickPicks(selectedId, excludedIds, generation)
        }
        if (collectionCategory != null) {
            return resolveCollection(selectedId, collectionCategory, excludedIds)
        }
        if (playlistShuffle != null) {
            val parentalControl = AutoParentalControl(context)
            val songs = playlistPlaybackSource.songs(playlistShuffle).filter { it.id !in excludedIds && parentalControl.allowsTitle(it.title) }
            if (songs.isNotEmpty()) {
                return MediaSession.MediaItemsWithStartPosition(playlistPlaybackSource.queueItems(playlistShuffle, songs.shuffled()), 0, 0)
            }
            Timber.tag("AutoSessionCallback").w("Empty playlist shuffle queue: mediaId=%s", selectedId)
        }
        return null
    }

    private suspend fun resolveSongCategory(
        selectedId: String,
        actionParent: String,
    ): MediaSession.MediaItemsWithStartPosition? {
        if ('/' in selectedId) return null
        val category = when (actionParent) {
            AutoSessionConstants.ID_SONG_SHUFFLE.removeSuffix("_SHUFFLE") -> AutoSessionConstants.ID_SONGS_ALL
            else -> actionParent
        }
        if (!category.startsWith("SONGS_")) return null
        // The browse loader rejects hidden categories and unknown origins before any library lookup.
        val queue = loadAutoHomeSongs(context, database, downloadHelper, currentBinder(), category, queueAction = true)
        if (queue.isEmpty()) return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) queue.shuffled() else queue
        val items = ordered.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, loadArtwork = it.isLocal) }
        val online = accessPolicy().online
        val eligible = accessPolicy().eligible(items, category).map { it.value.withAutoOrigin(category, online) }
        return MediaSession.MediaItemsWithStartPosition(eligible, 0, 0)
    }

    private fun scopedSelection(selectedId: String, action: Boolean): AutoSelectionStore.Selection? =
        if (action) autoBrowseTree.selectionStore.resolveAction(selectedId)
        else autoBrowseTree.selectionStore.resolve(selectedId)

    private suspend fun resolveScopedSelection(
        selectedId: String,
        scopedAction: Boolean,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val selection = scopedSelection(selectedId, scopedAction)
        if (selection == null) {
            Timber.tag("AutoSessionCallback").w("Expired or invalid automotive selection: %s", selectedId)
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
        }
        val deviceGroupDetail = autoBrowseTree.deviceGroupsHandler.detailParent(selection.parentId) != null
        val allowed = eligibleScopedTracks(selection, scopedAction, deviceGroupDetail)
        val currentSelection = scopedSelection(selectedId, scopedAction)
        if (currentSelection == null || currentSelection.items !== selection.items || currentSelection.startIndex != selection.startIndex) {
            Timber.tag("AutoSessionCallback").w("Automotive selection invalidated during queue resolution")
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
        }
        val shuffle = scopedAction && AutoMediaIdContract.isShuffle(selectedId)
        val playable = filterScopedQueue(selection.parentId, deviceGroupDetail, shuffle, allowed)
        val selectedIndex = if (scopedAction && playable.isNotEmpty()) 0
            else playable.indexOfFirst { it.index == selection.startIndex }
        if (selectedIndex < 0) {
            Timber.tag("AutoSessionCallback").w("Selected song excluded from automotive queue")
            return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
        }
        val queue = scopedQueue(selection, playable, shuffle)
        return MediaSession.MediaItemsWithStartPosition(queue, selectedIndex, if (scopedAction) 0 else startPositionMs)
    }

    private suspend fun eligibleScopedTracks(
        selection: AutoSelectionStore.Selection,
        scopedAction: Boolean,
        deviceGroupDetail: Boolean,
    ): List<IndexedValue<MediaItem>> {
        val parentId = selection.parentId
        val deviceFolder = isAutoDeviceFolderParent(parentId)
        if (deviceFolder && !canBrowseAutoDeviceFolder(context, parentId)) return emptyList()
        val source = if (scopedAction && parentId == ID_QUICK_PICKS &&
            selection.items.any { it.mediaMetadata.isBrowsable == true }
        ) resolveHomeRail(selection.items, currentBinder()) else selection.items
        return retainScopedTracks(parentId, accessPolicy().eligible(source, parentId), deviceFolder, deviceGroupDetail)
    }

    private suspend fun filterScopedQueue(
        parentId: String,
        deviceGroupDetail: Boolean,
        shuffle: Boolean,
        allowed: List<IndexedValue<MediaItem>>,
    ): List<IndexedValue<MediaItem>> {
        val detailCollection = deviceGroupDetail || when (parentId.substringBefore('/', missingDelimiterValue = "")) {
            PlayerServiceModern.PLAYLIST, PlayerServiceModern.ALBUM, PlayerServiceModern.ARTIST -> true
            else -> false
        }
        return if (deviceGroupDetail || (shuffle && detailCollection)) {
            val excluded = DislikedExclusion.excludedSongIds(context, database)
            allowed.filter { (_, item) ->
                AutoAccessPolicy.canonicalId(item) !in excluded &&
                    (!deviceGroupDetail || isWithinDeviceGroupDurationLimit(item))
            }
        } else allowed
    }

    private suspend fun scopedQueue(
        selection: AutoSelectionStore.Selection,
        playable: List<IndexedValue<MediaItem>>,
        shuffle: Boolean,
    ): List<MediaItem> {
        val sourceCollection = autoCollectionSource(database, selection.parentId)
        val online = accessPolicy().online
        val homeGroup = selection.items.firstOrNull()?.mediaMetadata?.extras?.getString(HOME_GROUP)
        val ordered = playable.map {
            sourceCollection?.tag(it.value) ?: it.value.withAutoOrigin(selection.parentId, online, homeGroup)
        }
        return if (shuffle) ordered.shuffled() else ordered
    }

    private suspend fun retainScopedTracks(
        parentId: String,
        eligible: List<IndexedValue<MediaItem>>,
        deviceFolder: Boolean,
        deviceGroupDetail: Boolean,
    ): List<IndexedValue<MediaItem>> {
        if (usesScannedAutoTracks(parentId)) return retainScannedAutoTracks(context, eligible)
        val parentParts = parentId.split('/')
        val playlistId = savedPlaylistPlaybackId(parentId)
        val devicePlaylist = AutoMediaIdContract.isDevicePlaylistSection(parentParts.getOrNull(2))
        val currentIds = when {
            deviceFolder -> {
                val folder = loadAutoDeviceFolder(context, database, parentId)
                folder?.let { (path, songs) ->
                    songs.asSequence().filter { it.value == path }.mapTo(HashSet()) { it.key.id }
                }.orEmpty()
            }
            deviceGroupDetail ->
                autoBrowseTree.deviceGroupsHandler.songs(parentId, context, database)
                    .mapTo(HashSet(), Song::id)
            playlistId != null -> playlistPlaybackSource.currentSavedSongIds(parentId, playlistId)
            else -> null
        }
        val retained = if (currentIds == null) eligible else eligible.filter { (_, item) ->
            AutoAccessPolicy.canonicalId(item) in currentIds
        }
        val ordinaryPlaylist = playlistId != null && !devicePlaylist
        return if (ordinaryPlaylist || parentParts.first() == PlayerServiceModern.ALBUM) {
            retainAvailableLocalTracks(context, retained)
        } else retained
    }

    private suspend fun resolveQuickPicks(
        selectedId: String,
        excludedIds: Set<String>,
        generation: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val parentalControl = AutoParentalControl(context)
        val quickPicks = QuickPicksRepository.currentSongs(accessPolicy().online)
        val allowed = retainScannedAutoSongs(context, quickPicks).distinctBy { it.id }.filter {
            !it.isUnmatchedPlaylistImport() && parentalControl.allowsTitle(it.title)
        }
        val songs = allowed.ifEmpty {
            retainScannedAutoSongs(context,
                database.songTable.sortAll(SongSortBy.DateAdded, SortOrder.Descending, excludeHidden = true).first())
                .filter { !it.isUnmatchedPlaylistImport() && it.id !in excludedIds && parentalControl.allowsTitle(it.title) }
        }
        val ordered = if (AutoMediaIdContract.isShuffle(selectedId)) songs.shuffled() else songs
        val items = ordered.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, loadArtwork = it.isLocal) }
        if (generation != Innertube.browseSessionGeneration.value) return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        val online = accessPolicy().online
        return MediaSession.MediaItemsWithStartPosition(items.map { it.withAutoOrigin(ID_QUICK_PICKS, online) }, 0, 0)
    }

    private suspend fun resolveCollection(
        selectedId: String,
        collectionCategory: String,
        excludedIds: Set<String>,
    ): MediaSession.MediaItemsWithStartPosition {
        val tracks = loadAutoCollectionQueue(context, database, collectionCategory, excludedIds)
        val items = tracks.map { (song, history, podcast, playbackAlbum) ->
            val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal)
                .withPodcastSourceFallback(podcast)
            history.tag(if (playbackAlbum) item.withPlaybackAlbum(history.id, history.title) else item)
        }
        val allowed = accessPolicy().eligible(items, collectionCategory).map { it.value }
        val queue = if (AutoMediaIdContract.isShuffle(selectedId)) allowed.shuffled() else allowed
        return MediaSession.MediaItemsWithStartPosition(queue, 0, 0)
    }

    private suspend fun resolveSong(
        selectedId: String,
        startPositionMs: Long,
        excludedIds: Set<String>,
        generation: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val query = runCatching { songQuery(selectedId, excludedIds, generation) }.getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("AutoSessionCallback").w("Unable to resolve automotive selection (%s)", error.javaClass.simpleName)
            SongQuery()
        }
        val queryList = query.songs
        val albumId = query.albumId
        val source = if (queryList.isEmpty()) null else autoCollectionSource(database, selectedId)
        val playlistSource = query.playlistToken?.takeIf { queryList.isNotEmpty() }
            ?.let { playlistPlaybackSource.episodeFallback(it) }
        val online = accessPolicy().online
        val queue = queryList.map { song ->
            val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal)
            val tagged = source?.tag(item) ?: item.withAutoOrigin(selectedId, online)
            if (albumId != null) tagged.withPlaybackAlbum(albumId, source?.title) else tagged.withPodcastSourceFallback(playlistSource)
        }
        if (autoOriginParent(selectedId.substringBefore('/')) == ID_QUICK_PICKS &&
            generation != Innertube.browseSessionGeneration.value
        ) return MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0)
        return MediaSession.MediaItemsWithStartPosition(queue, query.index, startPositionMs)
    }

    private data class SongQuery(
        val songId: String = "",
        val songs: List<Song> = emptyList(),
        val albumId: String? = null,
        val playlistToken: String? = null,
        val index: Int = 0,
    )

    private suspend fun songQuery(mediaId: String, excludedIds: Set<String>, generation: Long): SongQuery {
        val paths = mediaId.split("/")
        val result = when (autoOriginParent(paths.first())) {
            AutoSessionConstants.ID_QUICK_PICKS -> SongQuery(
                paths[1],
                if (generation == Innertube.browseSessionGeneration.value && accessPolicy().online) {
                    QuickPicksRepository.browseSongs(context, database)
                } else emptyList(),
            )
            // Search can include songs from disliked artists or albums.
            AutoSessionConstants.ID_SEARCH_SONGS -> SongQuery(
                AutoMediaIdContract.parseSearchSelection(mediaId).orEmpty(),
                AutoSearchState.searchedSongs.filter { it.id !in excludedIds },
            )
            AutoSessionConstants.ID_SEARCH_VIDEOS -> SongQuery(
                AutoMediaIdContract.parseSearchSelection(mediaId).orEmpty(),
                AutoSearchState.searchedVideos.map { it.asSong },
            )
            PlayerServiceModern.SEARCHED -> SongQuery(paths[1], AutoSearchState.searchedSongs.filter { it.id !in excludedIds })
            PlayerServiceModern.SONG -> SongQuery(paths[1], database.songTable.all().first().filter { it.id !in excludedIds })
            AutoSessionConstants.ID_SONGS_ALL,
            AutoSessionConstants.ID_SONGS_FAVORITES,
            AutoSessionConstants.ID_SONGS_DOWNLOADED,
            AutoSessionConstants.ID_SONGS_ONDEVICE,
            AutoSessionConstants.ID_SONGS_CACHED,
            AutoSessionConstants.ID_SONGS_TOP,
            AutoSessionConstants.ID_SONGS_HISTORY,
            AutoSessionConstants.ID_SONGS_DISLIKED -> SongQuery(
                paths[1], loadAutoHomeSongs(context, database, downloadHelper, currentBinder(), paths.first(), excludedIds),
            )
            else -> containerQuery(mediaId, paths.first())
        }
        val index = result.songs.indexOfFirst { it.id == result.songId }
        if (index >= 0) return result.copy(index = index)
        Timber.tag("AutoSessionCallback").w("Selected song absent from queue")
        return SongQuery()
    }

    private suspend fun containerQuery(mediaId: String, parent: String): SongQuery {
        return when (autoOriginParent(parent)) {
            AutoSessionConstants.ID_ALBUMS_ONDEVICE, AutoSessionConstants.ID_ARTISTS_ONDEVICE -> {
                val selection = AutoMediaIdContract.parseSongSelection(mediaId, parent) ?: return SongQuery()
                if (selection.section != null) return SongQuery()
                val tracks = autoBrowseTree.deviceGroupsHandler.playableSongs(
                    "$parent/${selection.containerId}", context, database,
                )
                SongQuery(selection.songId, tracks)
            }
            PlayerServiceModern.ARTIST -> {
                val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.ARTIST)
                    ?: return invalidSelection("artist")
                val songs = if (selection.section != null) emptyList()
                    else database.songArtistMapTable.allSongsBy(selection.containerId).first()
                SongQuery(selection.songId, songs)
            }
            PlayerServiceModern.ALBUM -> {
                val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.ALBUM)
                    ?: return invalidSelection("album")
                val songs = database.songAlbumMapTable.allSongsOf(selection.containerId).first()
                SongQuery(selection.songId, songs, albumId = selection.containerId)
            }
            PlayerServiceModern.PLAYLIST -> {
                val selection = AutoMediaIdContract.parseSongSelection(mediaId, PlayerServiceModern.PLAYLIST)
                    ?: return invalidSelection("playlist")
                val playlistId = selection.containerId
                val token = if (AutoMediaIdContract.isDevicePlaylistSection(selection.section)) {
                    playlistId.toLongOrNull()?.let(AutoMediaIdContract::devicePlaylistAction)
                } else playlistId
                SongQuery(selection.songId, token?.let { playlistPlaybackSource.songs(it) }.orEmpty(), playlistToken = token)
            }
            else -> SongQuery()
        }
    }

    private fun invalidSelection(kind: String): SongQuery {
        Timber.tag("AutoSessionCallback").w("Unresolvable %s selection", kind)
        return SongQuery()
    }

    private fun isWithinDeviceGroupDurationLimit(item: MediaItem): Boolean {
        val limit = context.preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
        return limit == DurationInMinutes.Disabled || !item.isExcludedByDuration(limit)
    }
}
