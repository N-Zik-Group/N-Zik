package app.n_zik.android.data.database.writes

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import timber.log.Timber

import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.MediaItemArtistLinks
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.isUserEditedPlaybackAlbumId
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.core.media.readMediaItemArtistLinks
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.artwork.PersistentQueueArtwork

@OptIn(UnstableApi::class)
internal suspend fun Database.insertMediaItem(
    mediaItem: MediaItem,
    autoFix: Boolean,
    preparedArtwork: Map<String?, String?>?,
    reconcileExistingIdentity: Boolean,
) {
    mergeMediaItem(
        mediaItem, songTable.findByIdDirect(mediaItem.normalizedSongId), preparedArtwork, reconcileExistingIdentity,
    ) { album ->
        if (autoFix && album.year.isNullOrBlank()) fetchMissingAlbumYear(album.id, album)
    }
}

/** Returns the final row so later entries in the same transaction see the aligned credits. */
@OptIn(UnstableApi::class)
internal suspend fun Database.mergeMediaItem(
    mediaItem: MediaItem,
    dbSong: Song?,
    preparedArtwork: Map<String?, String?>?,
    reconcileExistingIdentity: Boolean,
    onAlbum: (Album) -> Unit,
): Song {
    val cleanSongId = mediaItem.normalizedSongId
    val isLocal = cleanSongId.startsWith(LOCAL_KEY_PREFIX)
    val newSong = mediaItem.asSong
    val artwork = LibraryInsertArtwork(mediaItem, cleanSongId, newSong.thumbnailUrl, preparedArtwork)
    val mergedSong = if (dbSong != null) {
        mergeStoredSong(cleanSongId, newSong, dbSong, artwork, isLocal, reconcileExistingIdentity)
    } else newSong.copy(thumbnailUrl = artwork.songThumbnail)
    songTable.upsert(mergedSong)
    if (isLocal) return mergedSong
    // Playback snapshots may have been queued before a committed relink.
    if (!reconcileExistingIdentity && dbSong != null && dbSong.title.isNotBlank()) return mergedSong

    insertMediaAlbum(mediaItem, cleanSongId, artwork, onAlbum)

    return insertMediaArtists(mediaItem, cleanSongId, dbSong, mergedSong)
}

private fun mergeStoredSong(
    cleanSongId: String,
    newSong: Song,
    dbSong: Song,
    artwork: LibraryInsertArtwork,
    isLocal: Boolean,
    reconcileExistingIdentity: Boolean,
): Song {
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
    val finalDurationText = mergedDuration(dbSong, newSong, reconcileExistingIdentity)
    return Song(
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
}

private fun mergedDuration(dbSong: Song, newSong: Song, reconcileExistingIdentity: Boolean): String? {
    val newDurationText = newSong.durationText
    val storedDuration = dbSong.durationText?.takeIf { durationTextToMillis(it) > 0 }
    return when {
        storedDuration != null && (!reconcileExistingIdentity ||
            newDurationText == null || durationTextToMillis(newDurationText) <= 0) -> storedDuration
        else -> newDurationText
    }
}

@OptIn(UnstableApi::class)
private suspend fun Database.insertMediaAlbum(
    mediaItem: MediaItem,
    cleanSongId: String,
    artwork: LibraryInsertArtwork,
    onAlbum: (Album) -> Unit,
) {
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

        onAlbum(mergedAlbum)
        songAlbumMapTable.map(cleanSongId, albumId)
    }
}

@OptIn(UnstableApi::class)
private suspend fun Database.insertMediaArtists(
    mediaItem: MediaItem,
    cleanSongId: String,
    dbSong: Song?,
    mergedSong: Song,
): Song {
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

    val resolvedArtistNames = mutableListOf<String>()
    if (artistLinks.entries.isNotEmpty()) {
        val customLinks = if (dbSong == null) emptyList() else {
            artistTable.findBySongIdDirect(cleanSongId).filter(::isManuallyEditedArtistLink)
        }
        if (dbSong != null && artistLinks.complete) {
            logReconcileDrops(songArtistMapTable, artistTable, cleanSongId, mergedSong.title)
            val dropped = songArtistMapTable.deleteBySongId(cleanSongId)
            Timber.tag("Database").d(
                "insertIgnore RECONCILE ids song=%s dropped=%d latestList=%s",
                cleanSongId, dropped, artistLinks.entries.map { it.id }
            )
        }
        mapArtists(cleanSongId, artistLinks, customLinks, resolvedArtistNames)
    }

    return alignArtistText(cleanSongId, mergedSong, resolvedArtistNames)
}

private suspend fun Database.mapArtists(
    cleanSongId: String,
    artistLinks: MediaItemArtistLinks,
    customLinks: List<Artist>,
    resolvedArtistNames: MutableList<String>,
) {
    val mappedIds = mutableSetOf<String>()
    val linked = resolveLinkedArtists(cleanSongId, artistLinks.entries.map { it.id }, customLinks)
    for ((id, name) in artistLinks.entries) {
        if (isDeviceArtistId(id)) continue
        val artist = linked[id] ?: usableTrackArtistName(name)?.let {
            val created = Artist(id, it)
            artistTable.insertIgnore(created)
            linked[id] = created
            created
        } ?: continue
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

internal suspend fun Database.resolveLinkedArtists(
    cleanSongId: String,
    artistIds: List<String>,
    customLinks: List<Artist>,
): MutableMap<String, Artist> {
    val resolved = mutableMapOf<String, Artist>()
    val unresolved = mutableListOf<String>()
    for (id in artistIds.distinct()) {
        if (isDeviceArtistId(id)) continue
        val edited = manualArtistOverrideFor(cleanSongId, id, customLinks)
        if (edited == null) unresolved.add(id) else resolved[id] = edited
    }
    if (unresolved.size == 1) {
        artistTable.findByIdDirect(unresolved.single())?.let { resolved[it.id] = it }
    } else {
        unresolved.readInBatches(artistTable::findByIdsDirect).associateByTo(resolved, Artist::id)
    }
    return resolved
}

private suspend fun Database.alignArtistText(
    cleanSongId: String,
    mergedSong: Song,
    resolvedArtistNames: MutableList<String>,
): Song {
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
            val aligned = mergedSong.copy(artistsText = alignedArtistsText).apply { playCount = mergedSong.playCount }
            songTable.upsert(aligned)
            return aligned
        }
    }
    return mergedSong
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
