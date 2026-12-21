package app.n_zik.android.playback.services.metadata

import java.util.Collections

import android.database.sqlite.SQLiteConstraintException
import app.n_zik.android.playback.services.streaming.scope
import app.n_zik.android.playback.services.streaming.STREAM_RESOLVER_TAG
import app.n_zik.android.playback.services.video.resolveVideoArtistFallback
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.artist.artistPage
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.playback.song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import timber.log.Timber

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.library.songs.components.isArtistIdForSong
import app.n_zik.android.feature.library.songs.components.searchExactTrackSongs
import app.n_zik.android.data.database.writes.ArtistMappingReconcile
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.queries.storeAlbumSourceMembership
import app.n_zik.android.data.migration.NameConvergence
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.isGenericReleaseChannel
import app.n_zik.android.core.media.selectOnlinePlaybackAlbumId
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.android.core.media.usableTrackArtistName

private val fetchingSongInfos = Collections.synchronizedSet(mutableSetOf<String>())
private val fetchingArtists = Collections.synchronizedSet(mutableSetOf<String>())
private val fetchingAlbums = Collections.synchronizedSet(mutableSetOf<String>())

/** Retains manual edits and keeps stored values when the page supplies no data. */
internal fun mergePageValue(stored: String?, fetched: String?): String? =
    if (fetched.isNullOrBlank()) stored
    else PropUtils.retainIfModified(stored, fetched) ?: fetched

/** Allows JVM tests to exercise catalogue enrichment without a device context. */
internal var upsertSongInfoNetworkCheck: () -> Boolean =
    { NetworkQualityHelper.isNetworkConnected(appContext()) }

internal suspend fun enrichPlaybackCatalogue(videoId: String, preferredAlbumId: String?): Album? {
    // The legacy prefetch caller also needs the offline guard.
    if (!upsertSongInfoNetworkCheck()) {
        Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo skipped for $videoId: no network")
        return null
    }
    if (!fetchingSongInfos.add(videoId)) {
        Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo already in progress for $videoId, skipping duplicate.")
        return null
    }

    var exactTrackAlbum: Album? = null
    val owner = boundProcessStorageIdentity()
    try {
        Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo: calling Innertube.nextPage for $videoId")
        val next = Innertube.nextPage(videoId = videoId)?.onFailure { error ->
            if (error is CancellationException) throw error
            Timber.tag(STREAM_RESOLVER_TAG).w(error, "upsertSongInfo: nextPage failed for %s", videoId)
        }?.getOrNull()
        if (boundProcessStorageIdentity() != owner) return null
        val songItem = next?.itemsPage?.items?.firstOrNull { it.info?.endpoint?.videoId == videoId }
        if (songItem != null) {
            exactTrackAlbum = songItem.album?.let { album ->
                album.endpoint?.browseId?.takeIf(String::isNotBlank)?.let { Album(id = it, title = album.name) }
            }
            Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo: got songItem '%s' for %s", songItem.info?.name, videoId)
            Database.upsert(songItem)
            yield()
        } else {
            Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo: nextPage did not contain %s", videoId)
        }

        // Read IDs from DB (retry up to 3 times if empty)
        var artistIdsFromDb = emptyList<Artist>()
        var storedAlbums = emptyList<Album>()
        for (attempt in 1..3) {
            delay(3000L * attempt)
            artistIdsFromDb = Database.songArtistMapTable.findArtistsOf(videoId).firstOrNull().orEmpty()
                .filterNot { isGenericReleaseChannel(it.name) }
            storedAlbums = Database.songAlbumMapTable.findAlbumsOf(videoId).firstOrNull().orEmpty()
            val needsAlbum = preferredAlbumId == null && exactTrackAlbum == null && storedAlbums.isEmpty()
            if (attempt == 1 && (artistIdsFromDb.isEmpty() || needsAlbum) &&
                boundProcessStorageIdentity() == owner
            ) {
                val storedSong = Database.songTable.findByIdDirect(videoId)
                if (storedSong != null) {
                    val matches = searchExactTrackSongs(storedSong)
                    Timber.tag(STREAM_RESOLVER_TAG).d("[Track credits] %s: %d exact title-search results", videoId, matches.size)
                    val storedByline = usableTrackArtistName(storedSong.artistsText).splitArtistNames()
                    val needsArtist = artistIdsFromDb.isEmpty()
                    val titleCredits = if (needsArtist) {
                        matchingPlaybackArtists(matches.flatMap { it.authors.orEmpty() }, storedByline)
                    } else emptyList()
                    val details = if (needsArtist && titleCredits.isEmpty() || needsAlbum && matches.none { it.album != null }) {
                        Innertube.song(videoId)?.onFailure { error ->
                            if (error is CancellationException) throw error
                        }?.getOrNull()?.takeIf { it.key == videoId }
                    } else null
                    val detailNames = ArtistMappingReconcile.parseAuthorEntries(details?.authors)
                        .mapNotNull { usableTrackArtistName(it.first) }.distinct()
                    val byline = storedByline.ifEmpty { detailNames }
                    val exactCredits = titleCredits.ifEmpty { matchingPlaybackArtists(details?.authors.orEmpty(), byline) }
                    val artists = if (needsArtist && exactCredits.isEmpty()) {
                        val albumId = selectOnlinePlaybackAlbumId(preferredAlbumId, exactTrackAlbum?.id, storedAlbums.map(Album::id))
                            ?.takeIf { it.startsWith("MPRE") }
                        val page = albumId?.let {
                            YtMusic.getAlbum(it).onFailure { error ->
                                if (error is CancellationException) throw error
                            }.getOrNull()
                        }
                        val track = page?.songs?.firstOrNull { it.key == videoId }
                        if (track == null) emptyList()
                        else matchingPlaybackArtists(track.authors.orEmpty(), byline).ifEmpty {
                            if (byline.isEmpty()) emptyList()
                            else matchingPlaybackArtists(page.album.authors.orEmpty(), byline)
                        }
                    } else exactCredits
                    val album = (matches + listOfNotNull(details)).mapNotNull { match ->
                        val credit = match.album ?: return@mapNotNull null
                        val id = credit.endpoint?.browseId?.takeIf { it.startsWith("MPRE") }
                        id?.let { Album(it, credit.name) }
                    }.distinctBy(Album::id).singleOrNull()
                    Database.transaction {
                        if (boundProcessStorageIdentity() != owner) return@transaction
                        val current = songTable.findByIdDirect(videoId) ?: return@transaction
                        if (current.artistsText == storedSong.artistsText) {
                            if (artists.isNotEmpty()) {
                                val linked = artistTable.findBySongIdDirect(videoId)
                                if (linked.all { isGenericReleaseChannel(it.name) && !it.id.startsWith(MODIFIED_PREFIX) }) {
                                    artists.forEach { mapIgnore(it, current) }
                                    linked.forEach { songArtistMapTable.deletePairDirect(videoId, it.id) }
                                }
                            }
                            val refreshedNames = detailNames.ifEmpty { artists.mapNotNull(Artist::name) }
                            if (refreshedNames.isNotEmpty() && usableTrackArtistName(current.artistsText) == null) {
                                songTable.updateArtists(videoId, refreshedNames.joinToString(", "))
                            }
                        }
                        if (needsAlbum && album != null && songAlbumMapTable.findAlbumsOfDirect(videoId).isEmpty()) {
                            mapIgnore(album, current)
                        }
                    }
                }
                artistIdsFromDb = Database.songArtistMapTable.findArtistsOf(videoId).firstOrNull().orEmpty()
                    .filterNot { isGenericReleaseChannel(it.name) }
                storedAlbums = Database.songAlbumMapTable.findAlbumsOf(videoId).firstOrNull().orEmpty()
                if (artistIdsFromDb.isEmpty() && boundProcessStorageIdentity() == owner) {
                    resolveVideoArtistFallback(
                        videoId = videoId,
                        queueTitle = songItem?.info?.name,
                        dbTitle = storedSong?.title,
                        stillCurrent = { boundProcessStorageIdentity() == owner },
                    )
                    artistIdsFromDb = Database.songArtistMapTable.findArtistsOf(videoId).firstOrNull().orEmpty()
                        .filterNot { isGenericReleaseChannel(it.name) }
                }
            }
            if (artistIdsFromDb.isNotEmpty() || storedAlbums.isNotEmpty()) break
            Timber.tag(STREAM_RESOLVER_TAG).d("[IDs] attempt $attempt/3: no artist/album IDs for $videoId, retrying...")
        }
        if (artistIdsFromDb.isEmpty() && storedAlbums.isEmpty() && exactTrackAlbum == null) {
            Timber.tag(STREAM_RESOLVER_TAG).w("[IDs] No artist/album IDs for $videoId after 3 retries, skipping.")
        }

        artistIdsFromDb.forEach { artist ->
            val artistId = artist.id
            if (!artistId.isNullOrBlank()) {
                val dbArtist = Database.artistTable.findByIdDirect(artistId)
                val currentTime = System.currentTimeMillis()
                val lastFetchTime = dbArtist?.lastFetch
                val isArtistRecentlyFetched = lastFetchTime?.let { currentTime - it < 2592000000L } == true

                if (isArtistRecentlyFetched) {
                    val msAgo = currentTime - (lastFetchTime ?: currentTime)
                    val daysAgo = msAgo / 86400000L
                    Timber.tag(STREAM_RESOLVER_TAG).d("[Artist Cache] $artistId was fetched $daysAgo days ago ($msAgo ms), skipping.")
                } else if (fetchingArtists.add(artistId)) {
                    Timber.tag(STREAM_RESOLVER_TAG).d("[Artist Cache] $artistId outdated, fetching in background.")
                    scope.launch(NzikDispatchers.PLAYBACK) {
                        try {
                            Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo: fetching artist page for $artistId")
                            val artistPage = Innertube.artistPage(browseId = artistId)?.getOrNull()
                            if (artistPage != null) {
                                Timber.tag(STREAM_RESOLVER_TAG).d("upsertSongInfo: got artist page '${artistPage.name}' for $artistId")
                                Database.asyncTransaction {
                                    transaction {
                                        if (boundProcessStorageIdentity() != owner) return@transaction
                                        val existing = artistTable.findByIdDirect(artistId)
                                        if (existing != null) {
                                            if (artistPage.name.isNullOrBlank()) {
                                                // Advance the TTL even for channel pages without a music header.
                                                Timber.tag(STREAM_RESOLVER_TAG).d("[Artist Cache] $artistId page empty \u2014 keeping stored name/thumbnail, lastFetch updated")
                                            }
                                            val name = mergePageValue(existing.name, artistPage.name)
                                            artistTable.upsert(existing.copy(
                                                name = name,
                                                thumbnailUrl = mergePageValue(existing.thumbnailUrl, artistPage.thumbnail?.url),
                                                lastFetch = System.currentTimeMillis()
                                            ))
                                            if (name != null && existing.name != null && name != existing.name) {
                                                NameConvergence.propagateRename(this, artistId, existing.name, name)
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Timber.tag(STREAM_RESOLVER_TAG).w(e, "Failed to fetch artist $artistId")
                        } finally {
                            fetchingArtists.remove(artistId)
                        }
                    }
                }
            }
        }

        val albumId = selectOnlinePlaybackAlbumId(preferredAlbumId, exactTrackAlbum?.id, storedAlbums.map(Album::id))
            ?.takeUnless { it.startsWith("LOCAL_ALBUM_") }

        if (!albumId.isNullOrBlank()) {
            val dbAlbum = Database.albumTable.findByIdDirect(albumId)
            val currentTime = System.currentTimeMillis()
            val lastFetchTime = dbAlbum?.lastFetch
            val isRecentlyFetched = lastFetchTime?.let { currentTime - it < 2592000000L } == true

            if (isRecentlyFetched) {
                val msAgo = currentTime - (lastFetchTime ?: currentTime)
                val daysAgo = msAgo / 86400000L
                Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] $albumId fetched $daysAgo days ago ($msAgo ms), skipping.")
            } else if (fetchingAlbums.add(albumId)) {
                Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] $albumId outdated, fetching songs.")
                scope.launch(NzikDispatchers.PLAYBACK) {
                    try {
                        val savedCount = fetchAndSaveAlbumSongs(albumId, owner)
                        if (savedCount < 2) {
                            Timber.tag(STREAM_RESOLVER_TAG).w("[Album Cache] $albumId: only $savedCount songs saved")
                        }
                    } finally {
                        fetchingAlbums.remove(albumId)
                    }
                }
            }
        } else {
            Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] No album found for $videoId, skipping album fetch")
        }
    } finally {
        fetchingSongInfos.remove(videoId)
    }
    return exactTrackAlbum
}

internal fun matchingPlaybackArtists(
    credits: List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>,
    byline: List<String>,
): List<Artist> = credits.mapNotNull { author ->
    val id = author.endpoint?.browseId?.takeIf { isArtistIdForSong(it, false) }
    val name = usableTrackArtistName(author.name)
    if (id != null && name != null && (byline.isEmpty() || byline.any { it.equals(name, ignoreCase = true) })) {
        Artist(id, name)
    } else null
}.distinctBy(Artist::id).groupBy { it.name.orEmpty().lowercase() }.values.mapNotNull { it.singleOrNull() }

private suspend fun fetchAndSaveAlbumSongs(albumId: String, owner: ProfileStorageIdentity?): Int {
    try {
        Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] Fetching album page from network for $albumId")
        val onlineAlbum = YtMusic.getAlbum(albumId.removePrefix(MODIFIED_PREFIX), true).getOrNull()
        if (onlineAlbum == null) {
            Timber.tag(STREAM_RESOLVER_TAG).w("Album page is null for $albumId")
            return 0
        }
        val albumPage = onlineAlbum.album
        val songs = onlineAlbum.songs
        if (songs.isEmpty() && !onlineAlbum.songsComplete) {
            Timber.tag(STREAM_RESOLVER_TAG).d("No songs found in album $albumId")
            return 0
        }

        Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] Saving ${songs.size} songs from album $albumId to database")
        for (song in songs) {
            if (boundProcessStorageIdentity() != owner) return 0
            Database.upsert(song)
        }
        val ids = songs.map { it.key.removePrefix(MODIFIED_PREFIX) }
        suspend fun saveAlbumCache() = Database.transaction {
            if (boundProcessStorageIdentity() != owner) return@transaction
            albumTable.findByIdDirect(albumId)?.let { existingAlbum ->
                albumTable.upsert(existingAlbum.copy(
                    title = mergePageValue(existingAlbum.title, albumPage.title),
                    thumbnailUrl = mergePageValue(existingAlbum.thumbnailUrl, albumPage.thumbnail?.url),
                    authorsText = mergePageValue(existingAlbum.authorsText, albumPage.authors.artistEntryNames().joinToString(", ")),
                    year = mergePageValue(existingAlbum.year, albumPage.year),
                    shareUrl = mergePageValue(existingAlbum.shareUrl, onlineAlbum.url),
                    lastFetch = if (onlineAlbum.songsComplete) System.currentTimeMillis() else existingAlbum.lastFetch,
                ))
            }
            storeAlbumSourceMembership(albumId, ids, onlineAlbum.songsComplete)
        }

        Database.asyncTransaction {
            try {
                saveAlbumCache()
            } catch (error: SQLiteConstraintException) {
                Timber.tag(STREAM_RESOLVER_TAG).w(error, "Album tracks are not ready, retrying in 5s")
                scope.launch(NzikDispatchers.DATA) {
                    delay(5000)
                    Database.asyncTransaction { saveAlbumCache() }
                }
            }
        }
        Timber.tag(STREAM_RESOLVER_TAG).d("[Album Cache] Finished saving ${songs.size} songs from album $albumId with correct ordering")
        return songs.size
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag(STREAM_RESOLVER_TAG).w(e, "[Album Cache] Failed to fetch and save album songs for $albumId")
        return 0
    }
}
