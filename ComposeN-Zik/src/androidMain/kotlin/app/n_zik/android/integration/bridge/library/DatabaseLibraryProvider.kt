package app.n_zik.android.integration.bridge.library

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import timber.log.Timber
import app.n_zik.android.bridge.library.AlbumDto
import app.n_zik.android.bridge.library.AlbumLike
import app.n_zik.android.bridge.library.ArtistDto
import app.n_zik.android.bridge.library.ArtistFollow
import app.n_zik.android.bridge.library.CacheSpaceDto
import app.n_zik.android.bridge.library.DislikeModeDto
import app.n_zik.android.bridge.library.LibraryCacheDto
import app.n_zik.android.bridge.library.PlaylistDto
import app.n_zik.android.bridge.library.RewindStateDto
import app.n_zik.android.bridge.state.TrackDownloadState
import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.state.TrackLike
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.cacheDatabaseProvider
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.settingsProfileFor
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.recommendations.eligibleTopSongs
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.includeLocalSongsKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.home.screen.library.YouTubeLibraryFilter
import app.n_zik.android.feature.home.screen.library.matchesYouTubeLibraryFilter
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.feature.podcast.components.PodcastBookmarkOperation
import app.n_zik.android.feature.podcast.components.removeSavedPodcastBookmark
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.cache.hasCompleteStreamingEntry
import app.n_zik.android.playback.services.cache.mediaCacheLocation

private const val TAG = "BridgeLibrary"

/** Reads and writes the local library on [NzikDispatchers.DATA]; [ArtworkRelay] can fetch online artwork. */
internal class DatabaseLibraryProvider(
    context: Context,
    private val httpClient: () -> OkHttpClient = NetworkClientFactory::getClient,
    /** The bound player service's live streaming-cache size (contract §10, since 1.7.1); `null` while the service is not yet bound; the phone's own indicator shows `0` then too. */
    private val mediaCacheSpace: () -> Long? = { null },
) : LibraryProvider {
    private val appContext = context.applicationContext
    private val artworkRelay = ArtworkRelay(httpClient, ::openLocal)

    /** Applies the phone's tab sort rules and its local-song, duration, and parental-control settings. */
    override suspend fun songs(filter: SongFilter, sort: SongSort, reverse: Boolean, period: TopPeriod?): List<TrackDto> = withContext(NzikDispatchers.DATA) {
        val support = trackSupport()
        val downloaded = support.downloaded
        val sortBy = sort.songSortBy()
        val prefs = appContext.preferences
        val includeLocal = prefs.getBoolean(includeLocalSongsKey, true)
        val durationLimit = prefs.getString(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled.name)
            ?.let { runCatching { DurationInMinutes.valueOf(it) }.getOrNull() } ?: DurationInMinutes.Disabled
        val parentalControl = prefs.getBoolean(parentalControlEnabledKey, false)
        val top = if (filter == SongFilter.TOP) topPlaylist(period) else null
        var filteredCache: Set<String>? = null
        val shown = when (filter) {
            SongFilter.ALL -> when (sortBy) {
                // The phone's tabs use the title order as the base of the "Downloaded" sort
                SongSortBy.Downloaded -> Database.songTable.sortAll(SongSortBy.Title, SortOrder.Ascending, excludeHidden = true).first()
                    .downloadedOrdered(downloaded, reverse)
                else -> Database.songTable.sortAll(sortBy, reverse.sortOrder(), excludeHidden = true).first()
            }

            SongFilter.LIKED -> when (sortBy) {
                SongSortBy.Downloaded -> Database.songTable.sortFavorites(SongSortBy.Title, SortOrder.Ascending).first()
                    .downloadedOrdered(downloaded, reverse)
                else -> Database.songTable.sortFavorites(sortBy, reverse.sortOrder()).first()
            }

            SongFilter.DISLIKED -> if (sortBy == SongSortBy.Downloaded) {
                Database.songTable.sortAll(SongSortBy.Title, SortOrder.Ascending, dislikedOnly = true).first()
                    .downloadedOrdered(downloaded, reverse)
            } else Database.songTable.sortAll(sortBy, reverse.sortOrder(), dislikedOnly = true).first()

            // The bridge's `local`: the phone's local songs, in the All tab's sort
            // (the phone's own "On device" tab is empty)
            SongFilter.LOCAL -> Database.songTable.sortAll(sortBy, reverse.sortOrder(), excludeHidden = true).first()
                .filter { it.id.startsWith(LOCAL_KEY_PREFIX, true) }

            // The phone's Downloaded tab (no hidden exclusion, like there)
            SongFilter.DOWNLOADED -> Database.songTable.sortAll(sortBy, reverse.sortOrder()).first()
                .filter { it.id in downloaded }

            SongFilter.OFFLINE -> {
                val candidates = Database.songTable.cachedCandidates(sortBy, reverse.sortOrder(), excludeHidden = true).first()
                val cached = readCachedSongIds { cache ->
                    candidates.mapNotNullTo(HashSet()) { song -> song.id.takeIf(cache::hasCompleteStreamingEntry) }
                }
                filteredCache = cached
                candidates.filter { it.id in cached }
            }

            SongFilter.TOP -> Database.eventTable.findSongsMostPlayedBetween(from = requireNotNull(top).first).first()
        }
        val deviceIds = availableDeviceIds(shown)
        val visible = LibraryMapping.homeTabSongs(shown, filter, includeLocal, durationLimit, parentalControl, deviceIds)
        val ranked = if (top == null) visible else visible.eligibleTopSongs(top.second, durationLimit, parentalControl)
        val tabSongs = if (top != null && sortBy == SongSortBy.Downloaded) ranked.downloadedOrdered(downloaded, reverse) else ranked
        LibraryMapping.librarySongs(filter, tabSongs, support.withMembership(tabSongs, filteredCache))
    }

    /** Lists the phone's saved playlists and persists an explicitly requested Rewind period. */
    override suspend fun playlists(filter: PlaylistsFilter, sort: PlaylistSort, reverse: Boolean, rewindFilter: RewindPlaylists.Filter?): List<PlaylistDto> = withContext(NzikDispatchers.DATA) {
        val prefs = appContext.preferences
        val rewind = RewindPlaylists.visibility(appContext)
        val previews = Database.playlistTable.sortPreviews(sort.playlistSortBy(), reverse.sortOrder()).first()
            .filter { rewind.visibleInLibrary(it.playlist.name) }
        val rewindFilterToApply = rewindFilter ?: prefs.getEnum(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, RewindPlaylists.Filter.All)
        // A present wire filter is persisted exactly like the phone's own chip tap
        if (rewindFilter != null) prefs.edit { putEnum(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, rewindFilter) }
        val shown = when (filter) {
            PlaylistsFilter.ALL -> previews

            PlaylistsFilter.PINNED -> previews.filter { it.playlist.name.startsWith(PINNED_PREFIX, true) }

            PlaylistsFilter.REWIND -> previews.filter {
                RewindPlaylists.isShown(
                    it.playlist.cleanName(),
                    rewind.monthlyEnabled,
                    rewind.yearlyEnabled,
                    rewindFilterToApply,
                )
            }

            PlaylistsFilter.YOUTUBE -> previews.filter { matchesYouTubeLibraryFilter(it.playlist, YouTubeLibraryFilter.All) }
        }
        val artworkTracks = if (MediaVisibility.hidden) emptyMap() else
            LibraryMapping.artworkTracks(Database.songPlaylistMapTable.songsWithThumbnailDirect())
        val listening = Database.eventTable.getPlaylistListeningTotals().first()
            .associate { it.playlistId to CollectionListening(it.playCount, it.totalPlayTimeMs) }
        LibraryMapping.playlists(shown, artworkTracks, listening) { name -> appContext.rewindDisplayName(name) }
    }

    /** Matches the phone's playlist sort, including position by default and downloaded tracks grouped in title order. */
    override suspend fun playlistSongs(playlistId: Long, sort: PlaylistSongSort, reverse: Boolean): List<TrackDto>? = withContext(NzikDispatchers.DATA) {
        val playlist = Database.playlistTable.findById(playlistId).first() ?: return@withContext null
        if (!RewindPlaylists.visibility(appContext).visibleInLibrary(playlist.name)) return@withContext null
        val support = trackSupport()
        val downloaded = support.downloaded
        val songs = if (sort == PlaylistSongSort.DOWNLOADED) {
            val base = Database.songPlaylistMapTable.sortSongs(playlistId, PlaylistSongSortBy.Title, SortOrder.Ascending).first()
            if (reverse) base.sortedBy { it.id in downloaded } else base.sortedByDescending { it.id in downloaded }
        } else {
            Database.songPlaylistMapTable.sortSongs(playlistId, sort.playlistSongSortBy(), reverse.sortOrder()).first()
        }
        val shown = visibleDetailSongs(songs)
        val shownSupport = support.withMembership(shown)
        shown.map { LibraryMapping.track(it, shownSupport) }
    }

    override suspend fun albums(filter: CollectionFilter, sort: AlbumSort, reverse: Boolean): List<AlbumDto> = withContext(NzikDispatchers.DATA) {
        val albums = when (filter) {
            CollectionFilter.LIBRARY -> Database.albumTable.sortInLibrary(sort.albumSortBy(), reverse.sortOrder()).first()
            CollectionFilter.BOOKMARKED -> Database.albumTable.sortBookmarked(sort.albumSortBy(), reverse.sortOrder()).first()
            // The phone's Disliked tab lists its albums as-is (no sort of its own)
            CollectionFilter.DISLIKED -> Database.albumTable.allDisliked().first()
        }
        val listening = Database.eventTable.getAlbumListeningTotals().first()
            .associate { it.albumId to CollectionListening(it.playCount, it.totalPlayTimeMs) }
        LibraryMapping.albums(
            filter,
            albums,
            Database.songAlbumMapTable.songCountsDirect().associate { it.id to it.count },
            listening,
        )
    }

    /** As on the phone's own screen, the parental control hides the explicit `e:` rows (`AlbumScreen.kt` 453-455). */
    override suspend fun albumSongs(albumId: String): List<TrackDto>? = withContext(NzikDispatchers.DATA) {
        Database.albumTable.findByIdDirect(albumId) ?: return@withContext null
        val shown = visibleDetailSongs(Database.songAlbumMapTable.allSongsOfDirect(albumId))
        val support = trackSupport().withMembership(shown)
        shown.map { LibraryMapping.track(it, support) }
    }

    override suspend fun artists(filter: CollectionFilter, sort: ArtistSort, reverse: Boolean): List<ArtistDto> = withContext(NzikDispatchers.DATA) {
        val artists = when (filter) {
            CollectionFilter.LIBRARY -> Database.artistTable.sortInLibrary(sort.artistSortBy(), reverse.sortOrder()).first()
            CollectionFilter.BOOKMARKED -> Database.artistTable.sortFollowing(sort.artistSortBy(), reverse.sortOrder()).first()
            // The phone's Disliked tab lists its artists as-is (no sort of its own)
            CollectionFilter.DISLIKED -> Database.artistTable.allDisliked().first()
        }
        val listening = Database.eventTable.getArtistListeningTotals().first()
            .associate { it.artistId to CollectionListening(it.playCount, it.totalPlayTimeMs) }
        LibraryMapping.artists(
            filter,
            artists,
            Database.songArtistMapTable.songCountsDirect().associate { it.id to it.count },
            listening,
            showYouTubeOrigin = YouTubeArtistProvenance.canShowOrigin(),
        )
    }

    /** As on the phone's own screen, the parental control hides the explicit `e:` rows (`ArtistScreen.kt` 345). */
    override suspend fun artistSongs(artistId: String): List<TrackDto>? = withContext(NzikDispatchers.DATA) {
        Database.artistTable.findByIdDirect(artistId) ?: return@withContext null
        val shown = visibleDetailSongs(Database.songArtistMapTable.allSongsByDirect(artistId))
        val support = trackSupport().withMembership(shown)
        shown.map { LibraryMapping.track(it, support) }
    }

    private suspend fun availableDeviceIds(songs: List<Song>): Set<String> =
        if (songs.any { it.id.startsWith(LOCAL_KEY_PREFIX, true) }) appContext.scanDeviceLibrary().songIds else emptySet()

    private suspend fun visibleDetailSongs(songs: List<Song>): List<Song> =
        LibraryMapping.detailSongs(songs, parentalControl(), availableDeviceIds(songs))

    /** The phone's parental-control display switch, off by default (its `parentalControlEnabledKey`). */
    private fun parentalControl(): Boolean = appContext.preferences.getBoolean(parentalControlEnabledKey, false)

    override suspend fun trackArtwork(trackId: String, size: Int): ArtworkResult =
        artwork(size) { Database.songTable.findByIdDirect(trackId)?.thumbnailUrl }

    override suspend fun albumArtwork(albumId: String, size: Int): ArtworkResult =
        artwork(size) { Database.albumTable.findByIdDirect(albumId)?.thumbnailUrl }

    override suspend fun artistArtwork(artistId: String, size: Int): ArtworkResult =
        artwork(size) { Database.artistTable.findByIdDirect(artistId)?.thumbnailUrl }

    override suspend fun playlistArtwork(playlistId: Long): ArtworkResult = withContext(NzikDispatchers.DATA) {
        val visibility = MediaVisibility.current
        if (visibility.hidden) return@withContext ArtworkResult.NotFound
        val file = findPlaylistThumbnail(appContext, playlistId) ?: return@withContext ArtworkResult.NotFound
        if (Database.playlistTable.findById(playlistId).first() == null) return@withContext ArtworkResult.NotFound
        if (!visibility.permitsMedia()) return@withContext ArtworkResult.NotFound
        val bytes = runCatching { file.readBytes() }
            .onFailure { Timber.tag(TAG).w(it, "Could not read the playlist cover") }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }
            ?: return@withContext ArtworkResult.NotFound
        // Only jpeg / png / webp are ever served (the phone's own image formats)
        val contentType = ImageTypes.contentTypeOf(bytes, null) ?: return@withContext ArtworkResult.NotFound
        if (visibility.permitsMedia()) ArtworkResult.Image(bytes, contentType) else ArtworkResult.NotFound
    }

    /** Contract §10 (since 1.7.1): the phone's disk caches, used vs configured cap (its Songs-tab bar). */
    override suspend fun cacheSpace(): LibraryCacheDto = withContext(NzikDispatchers.DATA) {
        LibraryCacheDto(
            cached = CacheSpaceDto(
                usedBytes = mediaCacheUsedBytes(),
                maxBytes = mediaCacheMaxBytes(),
            ),
            downloaded = CacheSpaceDto(
                usedBytes = downloadCacheUsedBytes(),
                maxBytes = downloadCacheMaxBytes(),
            ),
        )
    }

    /** Contract §10 (since 1.7.2): effective Rewind playlist availability and the current Month/Year/All filter. */
    override suspend fun rewindState(): RewindStateDto = withContext(NzikDispatchers.DATA) {
        val rewind = RewindPlaylists.visibility(appContext)
        RewindStateDto(
            monthlyEnabled = rewind.monthlyEnabled,
            yearlyEnabled = rewind.yearlyEnabled,
            filter = appContext.preferences
                .getEnum(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY, RewindPlaylists.Filter.All).wire,
        )
    }

    /** Contract §10 (since 1.7.2): the phone's `DislikeMode` per collection (`Enabled` → `true`, default). */
    override suspend fun dislikeMode(): DislikeModeDto = withContext(NzikDispatchers.DATA) {
        DislikeModeDto(
            songs = appContext.preferences.getEnum(excludeDislikedSongsKey, DislikeMode.Enabled).isEnabled,
            albums = appContext.preferences.getEnum(excludeDislikedAlbumsKey, DislikeMode.Enabled).isEnabled,
            artists = appContext.preferences.getEnum(excludeDislikedArtistsKey, DislikeMode.Enabled).isEnabled,
        )
    }

    // --- Contract §10.2 (since 1.7): the explicit writes, local Room only ---

    override suspend fun setSongLike(songId: String, state: TrackLike): TrackLike? =
        withContext(NzikDispatchers.DATA) {
            if (Database.songTable.findByIdDirect(songId) == null) return@withContext null
            Database.songTable.likeState(songId, TrackLike.toColumnValue(state))
            state
        }

    override suspend fun setAlbumBookmark(albumId: String, bookmarked: Boolean): Boolean? =
        withContext(NzikDispatchers.DATA) {
            if (Database.albumTable.findByIdDirect(albumId) == null) return@withContext null
            Database.albumTable.bookmarkState(albumId, bookmarked)
            bookmarked
        }

    override suspend fun setAlbumLike(albumId: String, state: AlbumLike): AlbumLike? =
        withContext(NzikDispatchers.DATA) {
            if (Database.albumTable.findByIdDirect(albumId) == null) return@withContext null
            Database.albumTable.likeState(
                albumId,
                bookmarked = state == AlbumLike.BOOKMARKED,
                disliked = state == AlbumLike.DISLIKED,
            )
            state
        }

    override suspend fun setArtistFollow(artistId: String, state: ArtistFollow): ArtistFollow? =
        withContext(NzikDispatchers.DATA) {
            if (Database.artistTable.findByIdDirect(artistId) == null) return@withContext null
            Database.artistTable.followState(
                artistId,
                when (state) {
                    ArtistFollow.FOLLOWED -> true
                    ArtistFollow.DISLIKED -> false
                    ArtistFollow.NEUTRAL -> null
                },
            )
            state
        }

    override suspend fun setPlaylistPin(playlistId: Long, pinned: Boolean): Boolean? =
        withContext(NzikDispatchers.DATA) {
            var result: Boolean? = null
            Database.transaction {
                val playlist = playlistTable.findById(playlistId).first() ?: return@transaction
                if (pinned && (RewindPlaylists.isReservedName(playlist.name) || RewindPlaylists.isGeneratedSourceId(playlist.browseId))) {
                    return@transaction
                }
                if (playlistTable.pinState(playlistId, pinned) > 0) result = pinned
            }
            result
        }

    override suspend fun setPlaylistBookmark(playlistId: Long, bookmarked: Boolean): Boolean? =
        withContext(NzikDispatchers.DATA) {
            val playlist = Database.playlistTable.findById(playlistId).first() ?: return@withContext null
            if (!canBookmarkPlaylist(playlist)) return@withContext null
            if (isPodcastBrowseId(playlist.browseId)) {
                if (bookmarked) return@withContext true
                val owner = ProfileWorkOwner.capture(appContext) ?: return@withContext null
                return@withContext when (removeSavedPodcastBookmark(playlistId, playlist.browseId) {
                    ProfileWorkOwner.isBound(appContext, owner)
                }) {
                    PodcastBookmarkOperation.Remove -> false
                    PodcastBookmarkOperation.ExistingImport -> true
                    else -> null
                }
            }
            var result: Boolean? = null
            Database.transaction {
                val current = playlistTable.findById(playlistId).first() ?: return@transaction
                if (current.browseId == playlist.browseId && canBookmarkPlaylist(current) &&
                    playlistTable.update(current.copy(isYoutubePlaylist = bookmarked)) > 0
                ) result = bookmarked
            }
            result
        }

    private suspend fun artwork(size: Int, thumbnailUrl: suspend () -> String?): ArtworkResult =
        withContext(NzikDispatchers.DATA) {
            val visibility = MediaVisibility.current
            if (visibility.hidden) return@withContext ArtworkResult.NotFound
            val url = thumbnailUrl()
            if (visibility.permitsMedia()) artworkRelay.relay(url, size) else ArtworkResult.NotFound
        }

    /** Local file artwork (`content://…/albumart/…`), opened through the ContentResolver; the relay bounds the read. */
    private fun openLocal(url: String): LocalSource? {
        val uri = Uri.parse(url)
        val resolver = appContext.contentResolver
        return resolver.openInputStream(uri)?.let { LocalSource(it, resolver.getType(uri)) }
    }

    /** The phone's "Downloaded" sort on top of a tab's base list (`HomeSongs.kt`): the downloaded songs come first when the order is ascending, last when descending; the stable sort keeps the base order. */
    private fun List<Song>.downloadedOrdered(downloaded: Set<String>, reverse: Boolean): List<Song> =
        if (reverse) sortedBy { it.id in downloaded } else sortedByDescending { it.id in downloaded }

    /** The window and the cap of the phone's Top tab (its own settings: the period and the item count); a wire [period] overrides the phone's period, exactly like the phone's own period selector. */
    private fun topPlaylist(period: TopPeriod?): Pair<Long, Int> =
        bridgeTopPlaylist(appContext, period)

    private suspend fun readCachedSongIds(read: suspend (Cache) -> Set<String>): Set<String> =
        runCatching { openMediaCache(read).orEmpty() }
            .onFailure { Timber.tag(TAG).w(it, "Cache read unavailable") }.getOrDefault(emptySet())

    /** Opens the profile's streaming cache read-only and waits for initialization by reading its keys. */
    private suspend fun <T> openMediaCache(block: suspend (Cache) -> T): T? {
        val profile = getActiveProfile(appContext)
        LegacyMediaAccess.reader(appContext, profile, ProfileDataItem.MEDIA_CACHE)?.let { return block(it) }
        val location = mediaCacheLocation(appContext)
        val dir = location.dir ?: return null
        if (!dir.exists()) return null
        val cache = SimpleCache(dir, NoOpCacheEvictor(), cacheDatabaseProvider(appContext, location.indexDbName))
        try {
            cache.keys
            return block(cache)
        } finally {
            cache.release()
        }
    }

    /** The per-track download and cache states of the phone's rows (contract §1.1, since 1.7.1): the completed downloads, the active download states and their progress (from the download manager), and the streaming-cache membership. */
    private suspend fun trackSupport(): TrackSupport = runCatching {
        // The downloads map is only filled once the download manager exists
        MyDownloadHelper.getDownloadManager(appContext)
        val downloads = MyDownloadHelper.downloads.value
        TrackSupport(
            downloaded = downloads.filterValues { it.state == Download.STATE_COMPLETED }.keys,
            states = downloads.entries
                .mapNotNull { (id, download) ->
                    when (download.state) {
                        Download.STATE_DOWNLOADING -> id to TrackDownloadState.DOWNLOADING
                        Download.STATE_QUEUED, Download.STATE_RESTARTING -> id to TrackDownloadState.QUEUED
                        else -> null
                    }
                }
                .toMap(),
            progresses = MyDownloadHelper.progresses.value,
        )
    }.onFailure { Timber.tag(TAG).w(it, "Download states unavailable") }.getOrDefault(TrackSupport())

    /** Load cache and playlist membership for the response rows, in bounded batches. */
    private suspend fun TrackSupport.withMembership(songs: List<Song>, knownCached: Set<String>? = null): TrackSupport {
        val ids = songs.map { it.id }
        val cached = knownCached ?: if (ids.isEmpty()) emptySet() else readCachedSongIds { cache ->
            ids.filterTo(HashSet(), cache::hasCompleteStreamingEntry)
        }
        return copy(cached = cached, inPlaylist = PlaylistMembership.readFromDatabase(ids))
    }

    /** The used space of the player's streaming cache, exactly as the phone's own `CacheSpaceIndicator` reads it: the bound service's live cache, `0` while the service is not bound (the phone shows `0` then too). */
    private fun mediaCacheUsedBytes(): Long = runCatching {
        mediaCacheSpace()?.coerceAtLeast(0L) ?: 0L
    }.onFailure { Timber.tag(TAG).w(it, "Media cache size unavailable") }.getOrDefault(0L)

    /** The used space of the phone's download cache (the download manager's live cache). */
    private fun downloadCacheUsedBytes(): Long = runCatching {
        MyDownloadHelper.getDownloadManager(appContext)
        MyDownloadHelper.downloadCache.cacheSpace
    }.onFailure { Timber.tag(TAG).w(it, "Download cache size unavailable") }.getOrDefault(0L)

    /** The configured streaming-cache cap (`null` when unlimited; the phone hides its bar then); `Custom` sends the actual custom value, as the player's own evictor uses it. */
    private fun mediaCacheMaxBytes(): Long? {
        val size = appContext.preferences.getEnum(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`)
        return when (size) {
            ExoPlayerDiskCacheMaxSize.Unlimited -> null
            ExoPlayerDiskCacheMaxSize.Custom -> appContext.preferences.getInt(exoPlayerCustomCacheKey, 32) * 1_000_000L
            else -> size.bytes
        }
    }

    /** The configured download-cache cap (`null` when unlimited; the phone hides its bar then); read exactly the way the download cache is built (`MyDownloadHelper.initDownloadCache`). */
    internal fun downloadCacheMaxBytes(): Long? {
        val owner = settingsProfileFor(appContext, getActiveProfile(appContext), ProfileDataItem.DOWNLOADS)
        return profileDataPrefs(appContext, owner)
            .getEnum(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.`2GB`)
            .persistentMaxBytes
    }
}
