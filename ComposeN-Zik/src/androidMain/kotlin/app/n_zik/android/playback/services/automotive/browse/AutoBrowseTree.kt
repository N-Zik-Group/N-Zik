package app.n_zik.android.playback.services.automotive.browse

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.artwork.AutoCardArtwork
import app.n_zik.android.playback.services.automotive.browse.cache.AutoBrowseCache
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.collections.autoCollectionActionParent
import app.n_zik.android.playback.services.automotive.browse.collections.filterCollectionActions
import app.n_zik.android.playback.services.automotive.browse.collections.hasPlayableCollectionTrack
import app.n_zik.android.playback.services.automotive.browse.collections.loadAutoCollectionQueue
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.AutoDeviceGroupsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.QuickPicksBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.RootBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SearchBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SongsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.autoOriginParent
import app.n_zik.android.playback.services.automotive.browse.home.AutoSuggestedQueueLoader
import app.n_zik.android.playback.services.automotive.browse.home.HOME_GROUP
import app.n_zik.android.playback.services.automotive.browse.home.HOME_MOOD
import app.n_zik.android.playback.services.automotive.browse.home.autoHomeGrid
import app.n_zik.android.playback.services.automotive.browse.home.autoMoodGrid
import app.n_zik.android.playback.services.automotive.browse.home.homeRailActions
import app.n_zik.android.playback.services.automotive.browse.pagination.PaginationHelper
import app.n_zik.android.playback.services.automotive.browse.playlist.isAutoSavedPlaylistParent
import app.n_zik.android.playback.services.automotive.browse.playlist.showsUnavailableLibraryTracks
import app.n_zik.android.playback.services.automotive.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

class AutoBrowseTree(
    private val context: Context,
    private val database: Database,
    private val downloadHelper: MyDownloadHelper
) {
    private val cache = AutoBrowseCache()
    internal val selectionStore = AutoSelectionStore(maxEntries = 128)
    private val publicationLock = Any()
    private var cacheProfile: String? = null
    private var profileGeneration = 0L
    private var playlistRevision = 0L
    private val emittedFolders = linkedMapOf<String, MediaItem>()
    private data class BrowseKey(val browser: Any, val parentId: String, val searchOwner: String?)
    internal data class ArtworkChange(val browser: Any, val parentId: String, val itemCount: Int)
    private val visibleLists = linkedMapOf<BrowseKey, List<MediaItem>>()

    private val searchHandler = SearchBrowseHandler()
    internal val deviceGroupsHandler = AutoDeviceGroupsBrowseHandler()
    private val handlers: List<BrowseHandler> = listOf(
        RootBrowseHandler(),
        QuickPicksBrowseHandler(),
        SongsBrowseHandler(),
        deviceGroupsHandler,
        ArtistsBrowseHandler(deviceGroupsHandler),
        AlbumsBrowseHandler(deviceGroupsHandler),
        PlaylistsBrowseHandler(),
        searchHandler,
        ArtistDetailHandler(),
        AlbumDetailHandler(),
        PlaylistDetailHandler()
    )

    suspend fun getChildren(
        parentId: String,
        pageIndex: Int,
        binder: PlayerServiceModern.Binder?,
        browser: Any = Unit,
        retainVisible: Boolean = true,
    ): List<MediaItem> {
        val requestProfile = getActiveProfile(context)
        val generation = beginBrowse(requestProfile) ?: return emptyList()
        val page = AutoMediaIdContract.parsePage(parentId)
        val actualParentId = page?.parentId ?: parentId
        val searchOwner = searchOwnerForParent(actualParentId)
        val (revision, cached) = synchronized(publicationLock) {
            if (!ownsPublication(requestProfile, generation)) return emptyList()
            // Ordinary navigation reloads its source; page requests reuse their parent.
            if (page == null) cache.clear()
            val revision = playlistRevision.takeIf { isAutoSavedPlaylistParent(actualParentId) }
            revision to cache.get(cacheKey(requestProfile, generation, actualParentId, revision, searchOwner))
        }
        val labelContext = ContextCompat.getContextForLanguage(context)
        val loaded = cached ?: if (actualParentId == AutoSuggestedQueueLoader.ROOT_ID) {
            loadSuggestions(labelContext, binder, requestProfile, generation, actualParentId, revision)
        } else {
            loadBrowseRows(labelContext, binder, requestProfile, generation, actualParentId, revision, searchOwner)
        }
        val list = loaded ?: return emptyList()
        return synchronized(publicationLock) {
            if (!ownsPublication(requestProfile, generation) || (revision != null && revision != playlistRevision)) return emptyList()
            if (searchOwner != searchOwnerForParent(actualParentId)) return emptyList()
            val pageRows = (if (actualParentId == AutoSuggestedQueueLoader.ROOT_ID) list
                else PaginationHelper.paginate(labelContext, list, actualParentId, page?.index ?: pageIndex))
                .map { withCurrentArtwork(it, requestProfile, includeLocal = true) }
            val visible = AutoCardArtwork.decorate(labelContext, requestProfile, actualParentId, pageRows)
            if (retainVisible) storeVisibleChildren(parentId, browser, searchOwner, visible)
            visible
        }
    }

    private fun beginBrowse(requestProfile: String): Long? = synchronized(publicationLock) {
        if (getActiveProfile(context) != requestProfile) return@synchronized null
        if (cacheProfile != requestProfile) {
            cache.clear()
            handlers.forEach(BrowseHandler::invalidateAccess)
            selectionStore.clear()
            emittedFolders.clear()
            visibleLists.clear()
            cacheProfile = requestProfile
            profileGeneration++
        }
        profileGeneration
    }

    private suspend fun loadSuggestions(
        labelContext: Context,
        binder: PlayerServiceModern.Binder?,
        requestProfile: String,
        generation: Long,
        actualParentId: String,
        revision: Long?,
    ): List<MediaItem>? {
        val suggestions = AutoSuggestedQueueLoader.load(labelContext, database, downloadHelper, binder)
        return synchronized(publicationLock) {
            if (!ownsPublication(requestProfile, generation)) return@synchronized null
            val captured = suggestions.mapNotNull { suggestion ->
                val browsable = suggestion.items.isEmpty()
                val id = if (browsable) suggestion.browseId ?: return@mapNotNull null
                    else AutoMediaIdContract.playlistPlayAll("suggested")
                val action = withRemoteArtwork(MediaItem.Builder()
                    .setMediaId(id)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(suggestion.title)
                        .setArtworkUri(suggestion.artworkUri).setMediaType(suggestion.mediaType)
                        .setIsPlayable(!browsable).setIsBrowsable(browsable).build()).build(), requestProfile)
                if (browsable) action else selectionStore.capture(suggestion.parentId, listOf(action) + suggestion.items,
                    expectedProfile = requestProfile).firstOrNull()
            }.filter { it.mediaMetadata.isBrowsable == true || selectionStore.resolveAction(it.mediaId) != null }
            if (!publishCached(requestProfile, generation, actualParentId, captured, revision)) return@synchronized null
            captured
        }
    }

    private suspend fun loadBrowseRows(
        labelContext: Context,
        binder: PlayerServiceModern.Binder?,
        requestProfile: String,
        generation: Long,
        actualParentId: String,
        revision: Long?,
        searchOwner: String?,
    ): List<MediaItem>? {
        val loadedRows = handlerRows(actualParentId, labelContext, binder, requestProfile)
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        val captureParent = searchHandler.canonicalParent(actualParentId, context) ?: return null
        val publishedRows = visibleTracks(access, captureParent, loadedRows)
        val loaded = publishedRows.filterCollectionActions { collection ->
            access.hasPlayableCollectionTrack(
                loadAutoCollectionQueue(context, database, collection, DislikedExclusion.excludedSongIds(context, database)),
                collection,
            )
        }
        return synchronized(publicationLock) {
            // Rejected generations must not mutate retention or legacy parent lookups.
            if (!ownsPublication(requestProfile, generation)) return@synchronized null
            if (searchOwner != searchOwnerForParent(actualParentId)) return@synchronized null
            if (revision != null && revision != playlistRevision) return@synchronized null
            val captured = if (captureParent == AutoSessionConstants.ID_QUICK_PICKS) {
                // A car tap queues its rail, never songs from unrelated recommendations.
                val sections = loaded.groupBy { it.mediaMetadata.extras?.getString(HOME_GROUP) }.values.map { rail ->
                    homeRailActions(labelContext, rail)
                }
                selectionStore.captureSections(captureParent, sections, requestProfile, searchOwner?.toLongOrNull())
            } else selectionStore.capture(captureParent, loaded, expectedProfile = requestProfile)
            if (!publishCached(requestProfile, generation, actualParentId, captured, revision, searchOwner)) return@synchronized null
            captured
        }
    }

    private suspend fun handlerRows(
        actualParentId: String,
        labelContext: Context,
        binder: PlayerServiceModern.Binder?,
        requestProfile: String,
    ): List<MediaItem> {
        val handler = handlers.firstOrNull { it.handles(actualParentId) }
        val children = handler?.getChildren(actualParentId, labelContext, database, downloadHelper, binder).orEmpty()
        val rows = when {
            actualParentId == AutoSessionConstants.ID_QUICK_PICKS -> autoHomeGrid(labelContext, children)
            actualParentId.startsWith(HOME_MOOD) && synchronized(publicationLock) {
                actualParentId in emittedFolders
            } -> autoMoodGrid(labelContext, actualParentId)
            else -> children
        }
        val browseRows = rows.map { item ->
            val canRemoveDislike = when (autoOriginParent(actualParentId)) {
                AutoSessionConstants.ID_ALBUMS_DISLIKED -> item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_ALBUM
                AutoSessionConstants.ID_ARTISTS_DISLIKED -> item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_ARTIST
                else -> false
            }
            val row = if (canRemoveDislike) item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
                .setSupportedCommands(listOf(AutoSessionConstants.ACTION_REMOVE_CONTAINER_DISLIKE)).build()).build() else item
            withRemoteArtwork(row, requestProfile)
        }
        return if (
            (handler is AlbumDetailHandler || handler is ArtistDetailHandler) &&
            browseRows.isNotEmpty() && browseRows.all { it.mediaMetadata.isPlayable == true }
        ) {
            val action = AutoMediaIdContract.playlistShuffle("detail")
            listOf(AutoSessionConstants.shuffleItem(labelContext, action)) + browseRows
        } else browseRows
    }

    private suspend fun visibleTracks(
        access: AutoAccessPolicy,
        captureParent: String,
        loadedRows: List<MediaItem>,
    ): List<MediaItem> {
        val searchParent = captureParent.takeIf { it.substringBefore('/') == AutoSessionConstants.ID_SEARCH_SONGS }
        return if (access.online && !AutoParentalControl(context).enabled && searchParent == null) loadedRows else {
            val songs = loadedRows.filter { it.mediaMetadata.isPlayable == true && !AutoMediaIdContract.isQueueAction(it.mediaId) }
            val allTracks = if (showsUnavailableLibraryTracks(captureParent)) access.permitted(songs, captureParent) else null
            val available = if (allTracks == null) access.eligible(songs, searchParent) else access.availableForPlayback(allTracks)
            val visible = (allTracks ?: available).map { it.value }.toSet()
            loadedRows.filter { it.mediaMetadata.isPlayable != true || it in visible ||
                autoCollectionActionParent(it.mediaId) != null ||
                AutoMediaIdContract.isDeviceGroupCategoryAction(it.mediaId) ||
                (AutoMediaIdContract.isQueueAction(it.mediaId) && available.isNotEmpty()) }
        }
    }

    internal fun savedPlaylistRevision(parentId: String): Long? = synchronized(publicationLock) {
        playlistRevision.takeIf { isAutoSavedPlaylistParent(parentId) }
    }

    /** Keep a first page only after the callback has accepted its profile, access and source revision. */
    internal fun <T> publishChildren(
        parentId: String,
        browser: Any,
        revision: Long?,
        newSnapshot: List<MediaItem>?,
        searchOwner: String? = searchOwnerForParent(parentId),
        publish: () -> T,
    ): T? = synchronized(publicationLock) {
        if (revision != null && revision != playlistRevision) return@synchronized null
        if (searchOwner != searchOwnerForParent(parentId)) return@synchronized null
        if (newSnapshot != null) storeVisibleChildren(parentId, browser, searchOwner, newSnapshot)
        publish()
    }

    private fun storeVisibleChildren(parentId: String, browser: Any, searchOwner: String?, items: List<MediaItem>) {
        visibleLists[BrowseKey(browser, parentId, searchOwner)] = items
        while (visibleLists.size > 32) visibleLists.remove(visibleLists.keys.first())
    }

    /** Later standard pages retain the exact rows captured by the first request. */
    fun retainedChildren(parentId: String, browser: Any = Unit): List<MediaItem>? = synchronized(publicationLock) {
        if (cacheProfile != getActiveProfile(context)) null
        else visibleLists[BrowseKey(browser, parentId, searchOwnerForParent(parentId))]
    }

    internal fun isSearchParent(parentId: String): Boolean =
        searchHandler.handles(AutoMediaIdContract.parsePage(parentId)?.parentId ?: parentId)

    internal fun searchOwnerForParent(parentId: String): String? =
        if (isSearchParent(parentId)) searchHandler.searchOwner(context)
        else selectionStore.quickPicksGeneration(AutoMediaIdContract.parsePage(parentId)?.parentId ?: parentId)?.toString()

    /** Releases page captures when their controller disconnects. */
    fun releaseBrowser(browser: Any) = synchronized(publicationLock) {
        visibleLists.keys.removeAll { it.browser == browser }
    }

    /** Item commands may target only a row offered to this controller in the active profile. */
    internal fun dislikedContainerType(browser: Any, mediaId: String): Int? = synchronized(publicationLock) {
        if (cacheProfile != getActiveProfile(context)) return@synchronized null
        visibleLists.asSequence().filter { it.key.browser == browser }.flatMap { it.value.asSequence() }
            .firstOrNull { it.mediaId == mediaId && AutoSessionConstants.ACTION_REMOVE_CONTAINER_DISLIKE in it.mediaMetadata.supportedCommands }
            ?.mediaMetadata?.mediaType
    }

    /** Keeps a displayed queue's own title and artwork when the host asks for its item. */
    fun retainedAction(mediaId: String): MediaItem? = synchronized(publicationLock) {
        if (cacheProfile != getActiveProfile(context)) return@synchronized null
        visibleLists.values.asSequence().flatten().firstOrNull { it.mediaId == mediaId }
            ?.takeIf { AutoMediaIdContract.isScopedAction(mediaId) && selectionStore.retains(listOf(it)) }
    }

    /** Retains only real browsable rows, never a broad handler prefix match. */
    fun retainFolders(items: List<MediaItem>, profile: String) = synchronized(publicationLock) {
        if (getActiveProfile(context) != profile) return@synchronized
        if (cacheProfile != profile) {
            invalidateAccess()
            cacheProfile = profile
        }
        retainFoldersLocked(items)
    }

    private fun retainFoldersLocked(items: List<MediaItem>) {
        items.filter { it.mediaMetadata.isBrowsable == true }.forEach {
            emittedFolders.remove(it.mediaId)
            emittedFolders[it.mediaId] = it
        }
        while (emittedFolders.size > 512) emittedFolders.remove(emittedFolders.keys.first())
    }

    suspend fun folder(mediaId: String, binder: PlayerServiceModern.Binder?): MediaItem? {
        synchronized(publicationLock) {
            if (cacheProfile == getActiveProfile(context)) emittedFolders[mediaId]?.let { return it }
        }
        if (mediaId == PlayerServiceModern.ROOT) return rootItem()
        if (mediaId == AutoSuggestedQueueLoader.ROOT_ID) return rootItem(suggested = true)
        RootBrowseHandler().getChildren(PlayerServiceModern.ROOT, context, database, downloadHelper, binder)
            .firstOrNull { it.mediaId == mediaId }?.let { return it }
        val parts = mediaId.split('/')
        val playlistParent = if (parts.size == 3 && parts[0] == PlayerServiceModern.PLAYLIST &&
            parts[1].toLongOrNull() != null && AutoMediaIdContract.isPlaylistSection(parts[2])
        ) {
            if (parts[2] == AutoMediaIdContract.ON_DEVICE_PLAYLIST_ROW) AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE
            else parts.take(2).joinToString("/")
        } else null
        val parent = STATIC_PARENTS[mediaId] ?: deviceGroupsHandler.detailParent(mediaId) ?: playlistParent ?: return null
        return handlers.firstOrNull { it.handles(parent) }
            ?.getChildren(parent, context, database, downloadHelper, binder)
            ?.firstOrNull { it.mediaId == mediaId && it.mediaMetadata.isBrowsable == true }
    }

    fun rootItem(suggested: Boolean = false): MediaItem = MediaItem.Builder()
        .setMediaId(if (suggested) AutoSuggestedQueueLoader.ROOT_ID else PlayerServiceModern.ROOT)
        .setMediaMetadata(MediaMetadata.Builder().setIsPlayable(false)
            .setIsBrowsable(true).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build())
        .build()

    private companion object {
        val STATIC_PARENTS = buildMap {
            listOf(AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_FAVORITES,
                AutoSessionConstants.ID_SONGS_DISLIKED, AutoSessionConstants.ID_SONGS_DOWNLOADED,
                AutoSessionConstants.ID_SONGS_CACHED, AutoSessionConstants.ID_SONGS_HISTORY, AutoSessionConstants.ID_SONGS_TOP,
                AutoSessionConstants.ID_SONGS_ONDEVICE).forEach { put(it, PlayerServiceModern.SONG) }
            listOf(AutoSessionConstants.ID_ARTISTS_LIBRARY, AutoSessionConstants.ID_ARTISTS_HISTORY, AutoSessionConstants.ID_ARTISTS_FAVORITES,
                AutoSessionConstants.ID_ARTISTS_DISLIKED, AutoSessionConstants.ID_ARTISTS_ONDEVICE).forEach { put(it, PlayerServiceModern.ARTIST) }
            listOf(AutoSessionConstants.ID_ALBUMS_LIBRARY, AutoSessionConstants.ID_ALBUMS_HISTORY, AutoSessionConstants.ID_ALBUMS_FAVORITES,
                AutoSessionConstants.ID_ALBUMS_DISLIKED, AutoSessionConstants.ID_ALBUMS_ONDEVICE).forEach { put(it, PlayerServiceModern.ALBUM) }
            listOf(AutoSessionConstants.ID_PLAYLISTS_LOCAL, AutoSessionConstants.ID_PLAYLISTS_HISTORY, AutoSessionConstants.ID_PLAYLISTS_PINNED, AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE,
                AutoSessionConstants.ID_PLAYLISTS_REWIND, AutoSessionConstants.ID_PLAYLISTS_YT)
                .forEach { put(it, PlayerServiceModern.PLAYLIST) }
            listOf(AutoSessionConstants.ID_PLAYLISTS_YT_ALL, AutoSessionConstants.ID_PLAYLISTS_YT_PLAYLISTS,
                AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS).forEach { put(it, AutoSessionConstants.ID_PLAYLISTS_YT) }
            listOf(AutoSessionConstants.ID_PLAYLISTS_REWIND_ALL, AutoSessionConstants.ID_PLAYLISTS_REWIND_MONTH,
                AutoSessionConstants.ID_PLAYLISTS_REWIND_YEAR).forEach { put(it, AutoSessionConstants.ID_PLAYLISTS_REWIND) }
        }
    }

    /** A late result must never enter the namespace of a newer profile generation. */
    internal fun publishCached(
        profile: String,
        generation: Long,
        parentId: String,
        items: List<MediaItem>,
        revision: Long? = null,
        searchOwner: String? = searchOwnerForParent(parentId),
    ): Boolean = synchronized(publicationLock) {
        if (!ownsPublication(profile, generation) || (revision != null && revision != playlistRevision)) {
            return@synchronized false
        }
        if (searchOwner != searchOwnerForParent(parentId)) return@synchronized false
        cache.put(cacheKey(profile, generation, parentId, revision, searchOwner), items)
        true
    }

    /** Invalidates future playlist loads while preserving already published selections and pages. */
    internal fun invalidateSavedPlaylistContent() = synchronized(publicationLock) {
        playlistRevision++
    }

    private fun ownsPublication(profile: String, generation: Long): Boolean =
        cacheProfile == profile && profileGeneration == generation && getActiveProfile(context) == profile

    private fun cacheKey(profile: String, generation: Long, parentId: String, revision: Long?, searchOwner: String?): String =
        "$generation:$profile:$parentId:${revision ?: 0L}:$searchOwner"

    private fun withRemoteArtwork(item: MediaItem, profile: String): MediaItem =
        withCurrentArtwork(item, profile, includeLocal = false)

    private fun withCurrentArtwork(item: MediaItem, profile: String, includeLocal: Boolean): MediaItem {
        val uri = item.mediaMetadata.artworkUri ?: return item
        val remote = when {
            uri.scheme in setOf("http", "https") -> uri.toString()
            else -> ArtworkContentProvider.retainedRemoteSource(uri, profile)
        }
        val nextUri = if (remote != null) {
            val crop = context.preferences.getBoolean(cropVideoThumbnailsKey, true)
            val revision = ImageCacheFactory.artworkSourceRevision(remote, profile)
            if (uri.authority == ArtworkContentProvider.AUTHORITY &&
                uri.getQueryParameter("r")?.toLongOrNull() == revision &&
                uri.getQueryParameter("c")?.toBooleanStrictOrNull() == crop &&
                (uri.getQueryParameter("e")?.toLongOrNull() ?: 0L) > System.currentTimeMillis()
            ) return item
            ArtworkContentProvider.uriForRemote(remote, profile, crop, revision)
        } else if (includeLocal) ArtworkContentProvider.refreshLocalUri(context, profile, uri) else uri
        if (nextUri == null || nextUri == uri) return item
        val metadata = item.mediaMetadata.buildUpon().setArtworkUri(nextUri)
        // Media3 consumers can prefer embedded bytes over the newly versioned local URI.
        if (remote == null) metadata.setArtworkData(null, null)
        return item.buildUpon().setMediaMetadata(metadata.build()).build()
    }

    /** Pending loads lose publication ownership even if connectivity later returns. */
    fun invalidateAccess() = synchronized(publicationLock) {
        clearCache()
        handlers.forEach(BrowseHandler::invalidateAccess)
        selectionStore.clear()
        emittedFolders.clear()
        visibleLists.clear()
    }

    fun refreshArtwork() {
        refreshChangedArtwork(includeLocal = false)
    }

    internal fun refreshChangedArtwork(includeLocal: Boolean = true): List<ArtworkChange> =
        synchronized(publicationLock) {
            val profile = getActiveProfile(context)
            if (cacheProfile != profile) return@synchronized emptyList()
            val refreshed = mutableMapOf<MediaItem, MediaItem>()
            fun refresh(item: MediaItem): MediaItem =
                refreshed.getOrPut(item) { withCurrentArtwork(item, profile, includeLocal) }

            fun refreshRows(rows: List<MediaItem>): List<MediaItem> {
                val updated = rows.map(::refresh)
                return if (updated == rows) rows else updated
            }

            cache.refreshArtwork(::refreshRows)
            emittedFolders.replaceAll { _, item -> refresh(item) }
            AutoCardArtwork.refreshFolders(context, profile, emittedFolders)
            val changes = mutableListOf<ArtworkChange>()
            visibleLists.replaceAll { key, items ->
                val rows = refreshRows(items)
                val updated = if (rows.any { it.mediaMetadata.artworkUri?.let(AutoCardArtwork::handles) == true }) {
                    AutoCardArtwork.decorate(context, profile, key.parentId, rows).takeUnless { it == rows } ?: rows
                } else rows
                if (updated !== items) changes += ArtworkChange(key.browser, key.parentId, updated.size)
                updated
            }
            changes
        }

    /** Resets search ownership without dropping already displayed playback snapshots. */
    fun clearCache() = synchronized(publicationLock) {
        profileGeneration++
        cache.clear()
        invalidateSearch()
        AutoSearchState.clear()
    }

    internal fun invalidateSearch() = synchronized(publicationLock) {
        visibleLists.keys.removeAll { isSearchParent(it.parentId) }
        searchHandler.windows.clear()
        emittedFolders.keys.removeAll { id ->
            AutoMediaIdContract.parseSearchContinuation(AutoMediaIdContract.parsePage(id)?.parentId ?: id) != null
        }
    }
}
