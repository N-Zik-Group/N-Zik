package app.n_zik.android.data.database.writes

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.artwork.PersistentQueueArtwork
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.isUserEditedPlaybackAlbumId
import app.n_zik.android.core.media.readMediaItemArtistLinks
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.albumPage

@OptIn(UnstableApi::class)
internal suspend fun Database.insertMediaItem(
    mediaItem: MediaItem,
    autoFix: Boolean,
    preparedArtwork: Map<String?, String?>?,
    reconcileExistingIdentity: Boolean,
) {
    val cleanSongId = mediaItem.mediaId.split("/").lastOrNull() ?: mediaItem.mediaId
    val isLocal = cleanSongId.startsWith(LOCAL_KEY_PREFIX)
    val newSong = mediaItem.asSong
    val dbSong = songTable.findByIdDirect(cleanSongId)
    val artwork = LibraryInsertArtwork(mediaItem, cleanSongId, newSong.thumbnailUrl, preparedArtwork)
    val mergedSong = if (dbSong != null) {
        val newTitle = newSong.title
        val finalTitle = when {
            !reconcileExistingIdentity && dbSong.title.isNotBlank() -> dbSong.title
            newTitle.isNullOrBlank() && !dbSong.title.isNullOrBlank() -> dbSong.title
            else -> PropUtils.retainIfModified(dbSong.title, newTitle)
        }
        val newArtistsText = newSong.artistsText
        val finalArtistsText = when {
            usableTrackArtistName(dbSong.artistsText, isLocal = isLocal) != null -> dbSong.artistsText
            else -> PropUtils.retainIfModified(dbSong.artistsText, usableTrackArtistName(newArtistsText, isLocal = isLocal))
        }
        val newDurationText = newSong.durationText
        val storedDuration = dbSong.durationText?.takeIf { durationTextToMillis(it) > 0 }
        val finalDurationText = when {
            storedDuration != null && (!reconcileExistingIdentity ||
                newDurationText == null || durationTextToMillis(newDurationText) <= 0) -> storedDuration
            else -> newDurationText
        }

        Song(
            id = cleanSongId,
            title = finalTitle.orEmpty(),
            artistsText = finalArtistsText ?: "",
            durationText = finalDurationText,
            thumbnailUrl = artwork.songThumbnailWithExisting(dbSong.thumbnailUrl),
            likedAt = dbSong.likedAt,
            totalPlayTimeMs = dbSong.totalPlayTimeMs,
            position = dbSong.position,
            isYoutubeSong = dbSong.isYoutubeSong,
            podcastBrowseId = dbSong.podcastBrowseId ?: newSong.podcastBrowseId,
        ).apply { playCount = dbSong.playCount }
    } else newSong.copy(thumbnailUrl = artwork.songThumbnail)
    songTable.upsert(mergedSong)
    if (isLocal) return
    // Playback snapshots may have been queued before a committed relink.
    if (!reconcileExistingIdentity && dbSong != null && dbSong.title.isNotBlank()) return

    val albumId = mediaItem.mediaMetadata.extras?.getString("albumId")?.takeUnless(::isDeviceAlbumId)
    if (albumId != null && findEditedAlbumLink(cleanSongId, albumId) == null) {
        val albumArtwork = artwork.albumThumbnail()
        val albumTitle = mediaItem.mediaMetadata.albumTitle?.toString()
        val artist = mediaItem.mediaMetadata.artist?.toString()
        val year = mediaItem.mediaMetadata.releaseYear?.toString()

        val dbAlbum = albumTable.findByIdDirect(albumId)
        val mergedAlbum = if (dbAlbum != null) {
            dbAlbum.copy(
                title = PropUtils.retainIfModified(dbAlbum.title, albumTitle?.takeIf { it.isNotBlank() }) ?: dbAlbum.title,
                thumbnailUrl = artwork.albumThumbnailWithExisting(albumArtwork, dbAlbum.thumbnailUrl),
                year = year.takeIf { !it.isNullOrBlank() } ?: dbAlbum.year,
                authorsText = albumCreditWithTrackFallback(dbAlbum.authorsText, artist)
            )
        } else {
            Album(
                id = albumId,
                title = albumTitle,
                thumbnailUrl = albumArtwork,
                year = year,
                authorsText = artist?.takeIf { it.isNotBlank() }
            )
        }
        if (dbAlbum != mergedAlbum) albumTable.upsert(mergedAlbum)

        // Background fetch album page metadata if year is missing online
        if (autoFix && mergedAlbum.year.isNullOrBlank()) {
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                try {
                    Innertube.albumPage(browseId = albumId)
                        ?.getOrNull()
                        ?.let { albumPage ->
                            if (!albumPage.year.isNullOrBlank()) {
                                val updatedAlbum = mergedAlbum.copy(
                                    title = PropUtils.retainIfModified(mergedAlbum.title, albumPage.title.takeIf { !it.isNullOrBlank() }) ?: mergedAlbum.title,
                                    thumbnailUrl = PropUtils.retainIfModified(mergedAlbum.thumbnailUrl, albumPage.thumbnail?.url.takeIf { !it.isNullOrBlank() }) ?: mergedAlbum.thumbnailUrl,
                                    year = albumPage.year,
                                    authorsText = PropUtils.retainIfModified(mergedAlbum.authorsText, albumPage.authors.artistEntryNames().joinToString(", ").takeIf { it.isNotBlank() }) ?: mergedAlbum.authorsText,
                                    shareUrl = PropUtils.retainIfModified(mergedAlbum.shareUrl, albumPage.url) ?: mergedAlbum.shareUrl,
                                    timestamp = System.currentTimeMillis()
                                )
                                albumTable.upsert(updatedAlbum)
                            }
                        }
                } catch (e: Exception) {
                    Timber.tag("Database").e(e, "Failed to fetch album page for year update")
                }
            }
        }

        songAlbumMapTable.map( cleanSongId, albumId )
    }

    // Insert artist
    val extras = mediaItem.mediaMetadata.extras
    val artistsNames = extras?.getStringArrayList("artistNames").orEmpty()
    val parsedCredits = readMediaItemArtistLinks(
        extras?.getStringArrayList("artistIds").orEmpty(),
        artistsNames,
        extras?.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA),
    )
    val artistLinks = parsedCredits.copy(
        complete = parsedCredits.complete && parsedCredits.entries.all { usableTrackArtistName(it.name) != null },
    )

    // Names of the artist rows the mapping below actually points to - the alignment
    // target for artistsText (see the alignment block at the end of this function).
    val resolvedArtistNames = mutableListOf<String>()
    val customLinks = if (dbSong == null || (artistLinks.entries.isEmpty() && artistsNames.isEmpty())) emptyList() else {
        artistTable.findBySongIdDirect(cleanSongId).filter(::isManuallyEditedArtistLink)
    }

    if (artistLinks.entries.isNotEmpty()) {
        if (dbSong != null && artistLinks.complete) {
            logReconcileDrops(songArtistMapTable, artistTable, cleanSongId, mergedSong.title)
            val dropped = songArtistMapTable.deleteBySongId(cleanSongId)
            Timber.tag("Database").d(
                "insertIgnore RECONCILE ids song=%s dropped=%d latestList=%s",
                cleanSongId, dropped, artistLinks.entries.map { it.id }
            )
        }
        val mappedIds = mutableSetOf<String>()
        for ((id, name) in artistLinks.entries) {
            if (isDeviceArtistId(id)) continue
            val artist = manualArtistOverrideFor(cleanSongId, id, customLinks)
                ?: artistTable.findByIdDirect(id)
                ?: usableTrackArtistName(name)?.let {
                    Artist(id, it).also { newArtist -> artistTable.insertIgnore(newArtist) }
                }
                ?: continue
            if (mappedIds.add(artist.id)) {
                songArtistMapTable.insertIgnore(SongArtistMap(cleanSongId, artist.id))
                if (artistLinks.complete) {
                    (usableTrackArtistName(artist.name) ?: usableTrackArtistName(name))?.let(resolvedArtistNames::add)
                }
            }
        }
        if (artistLinks.complete) {
            for (artist in customLinks) {
                if (mappedIds.add(artist.id)) {
                    songArtistMapTable.insertIgnore(SongArtistMap(cleanSongId, artist.id))
                    usableTrackArtistName(artist.name)?.let(resolvedArtistNames::add)
                }
            }
        }
    }

    // Complete endpoint credits can replace a stale copy. Partial entries only
    // repair a missing name, retaining the byline and the surviving associations.
    if (resolvedArtistNames.isEmpty() && usableTrackArtistName(mergedSong.artistsText) == null) {
        songArtistMapTable.findArtistsOfDirect(cleanSongId)
            .filterNot { isDeviceArtistId(it.id) }
            .mapNotNullTo(resolvedArtistNames) { usableTrackArtistName(it.name) }
    }
    if (resolvedArtistNames.isNotEmpty()) {
        val alignedJoin = resolvedArtistNames
            .map { cleanPrefix(it).trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")
        val alignedArtistsText = alignedJoin
            .takeIf { it.isNotBlank() }
            ?.let { PropUtils.retainIfModified(mergedSong.artistsText, it) }
        if (alignedArtistsText != null && alignedArtistsText != mergedSong.artistsText) {
            songTable.upsert(mergedSong.copy(artistsText = alignedArtistsText).apply { playCount = mergedSong.playCount })
        }
    }
}

internal fun manualArtistOverrideFor(songId: String, id: String, linkedOverrides: List<Artist>): Artist? =
    linkedOverrides.singleOrNull { artist ->
        (artist.id != id && artist.youtubeChannelId == id) || ArtistMappingReconcile.isOverrideOf(artist.id, id) {
            trackBrowseIdOrigin(songId, artist.id)
        }
    }

internal fun isManuallyEditedArtistLink(artist: Artist): Boolean =
    !isDeviceArtistId(artist.id) && (
        artist.id.startsWith(MODIFIED_PREFIX) ||
            artist.id.startsWith("LOCAL_ARTIST_") ||
            artist.name?.startsWith(MODIFIED_PREFIX) == true
        )

// A track's artist can fill missing album credits until that album's own page is read.
internal fun albumCreditWithTrackFallback(albumCredit: String?, trackCredit: String?): String? =
    albumCredit?.takeIf { it.isNotBlank() } ?: trackCredit?.takeIf { it.isNotBlank() }

@OptIn(UnstableApi::class)
internal suspend fun Database.collectInsertArtwork(mediaItem: MediaItem): Map<String?, String?> {
    val songId = mediaItem.mediaId.substringAfterLast('/')
    val albumId = mediaItem.mediaMetadata.extras?.getString("albumId")
    return listOf(
        mediaItem.asSong.thumbnailUrl,
        PersistentQueueArtwork.originalSource(mediaItem),
        songTable.findByIdDirect(songId)?.thumbnailUrl,
        albumId?.let { albumTable.findByIdDirect(it)?.thumbnailUrl },
    ).distinct().associateWith { validateLibraryArtwork(it, songId) }
}

internal suspend fun Database.findUniqueEditedAlbumLink(songId: String, incomingAlbumId: String): Album? {
    if (!canOverrideAlbum(incomingAlbumId)) return null
    return songAlbumMapTable.findAlbumsOfDirect(songId).singleOrNull {
        overridesAlbum(songId, it.id, incomingAlbumId)
    }
}

internal suspend fun Database.songsWithEditedAlbum(
    songIds: List<String>,
    incomingAlbumId: String,
): Set<String> {
    if (!canOverrideAlbum(incomingAlbumId)) return emptySet()
    return songIds
        .readInBatches(songAlbumMapTable::existingAlbumLinks)
        .filter { overridesAlbum(it.songId, it.albumId, incomingAlbumId) }
        .groupingBy { it.songId }
        .eachCount()
        .filterValues { it == 1 }
        .keys
}

private fun canOverrideAlbum(id: String) = id.isNotBlank() && !isDeviceAlbumId(id) && !isUserEditedPlaybackAlbumId(id)

private fun overridesAlbum(
    songId: String,
    linkedId: String,
    incomingId: String,
) = isUserEditedPlaybackAlbumId(linkedId) &&
    (linkedId == "$MODIFIED_PREFIX$incomingId" || trackBrowseIdOrigin(songId, linkedId) == incomingId)
