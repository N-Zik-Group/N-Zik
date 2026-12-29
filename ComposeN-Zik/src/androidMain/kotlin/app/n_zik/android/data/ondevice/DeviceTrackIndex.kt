package app.n_zik.android.data.ondevice

import java.util.Locale
import java.util.UUID

import android.provider.MediaStore

import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.media.splitArtistNames

internal data class IndexedDeviceTrack(
    val song: Song,
    val format: Format,
    val album: String?,
    val albumArtist: String?,
    val trackNumber: Int?,
    val year: String? = null,
    val hasTaggedTitle: Boolean = true,
)

internal fun deviceTag(value: String?): String? =
    value?.trim()?.takeUnless { it.isEmpty() || it == "null" || it.equals(MediaStore.UNKNOWN_STRING, ignoreCase = true) }

internal fun rememberDeviceGroupOriginalName(id: String, name: String?) {
    if (name.isNullOrBlank()) return
    val prefs = deviceGroupNamePreferences()
    val key = "deviceGroupOriginalName:$id"
    if (!prefs.contains(key)) prefs.edit().putString(key, name).apply()
}

private fun deviceGroupNamePreferences() = appContext().let { profileDataPrefs(it, getActiveProfile(it)) }

private fun deviceGroupKey(name: String?): String? = deviceTag(name)?.lowercase(Locale.ROOT)

private fun Format.hasSameSourceAs(other: Format): Boolean =
    mimeType == other.mimeType && bitrate == other.bitrate &&
        contentLength == other.contentLength && lastModified == other.lastModified

private fun String.isManuallyModified(): Boolean = startsWith(MODIFIED_PREFIX, ignoreCase = true)

private fun Song.mergeDeviceMetadata(scanned: Song, sourceChanged: Boolean, hasTaggedTitle: Boolean): Song {
    val markedTitle = title.isManuallyModified() || title.startsWith(EXPLICIT_PREFIX, ignoreCase = true) || title.hasExplicitPrefix()
    val unmarkedTitle = cleanPrefix(title)
    val refreshedTitle = when {
        markedTitle && deviceTag(unmarkedTitle) == null -> title.dropLast(unmarkedTitle.length) + scanned.title
        markedTitle -> title
        sourceChanged && hasTaggedTitle && scanned.title.isNotBlank() -> scanned.title
        else -> title.takeIf { deviceTag(it) != null } ?: scanned.title
    }
    val refreshedArtist = when {
        artistsText?.isManuallyModified() == true -> artistsText
        sourceChanged && scanned.artistsText != null -> scanned.artistsText
        else -> artistsText?.takeIf { deviceTag(it) != null } ?: scanned.artistsText
    }
    return copy(
        title = refreshedTitle,
        artistsText = refreshedArtist,
        durationText = if (sourceChanged) scanned.durationText else durationText,
        thumbnailUrl = if (sourceChanged && thumbnailUrl?.isManuallyModified() != true) scanned.thumbnailUrl else thumbnailUrl,
    ).also { it.playCount = playCount }
}

internal suspend fun Database.indexDeviceTracks(
    tracks: List<IndexedDeviceTrack>,
    isCurrentOwner: () -> Boolean,
): Pair<DeviceLibrarySnapshot, List<Format>> {
    if (tracks.isEmpty()) return DeviceLibrarySnapshot() to emptyList()

    val songs = tracks.mapTo(linkedSetOf()) { it.song.id }
    val albumSongs = mutableMapOf<String, MutableSet<String>>()
    val artistSongs = mutableMapOf<String, MutableSet<String>>()
    val toProbe = mutableListOf<Format>()
    transaction {
        check(isCurrentOwner()) { "The storage profile changed during the on-device scan" }
        val originalNames by lazy { deviceGroupNamePreferences() }
        fun originalName(id: String, name: String?): String? =
            if (name?.isManuallyModified() == true) {
                originalNames.getString("deviceGroupOriginalName:$id", name)
            } else name
        val storedAlbums = albumTable.deviceAlbumsDirect()
        val albums = deviceAlbumLookup(storedAlbums, ::originalName)
        val storedArtists = artistTable.deviceArtistsDirect()
        val artists = storedArtists.asReversed().associateByTo(mutableMapOf()) {
            deviceGroupKey(originalName(it.id, it.name))
        }
        val knownAlbumIds = storedAlbums.asSequence()
            .filter { deviceTag(it.title?.let(::cleanPrefix)) != null }
            .mapTo(hashSetOf(), Album::id)
        val knownArtistIds = storedArtists.asSequence()
            .filter { deviceTag(it.name?.let(::cleanPrefix)) != null }
            .mapTo(hashSetOf(), Artist::id)
        val storedAlbumLinks = validDeviceAlbumLinks(storedAlbums, knownAlbumIds, songs)
        val indexedAlbumLinksBySong = storedAlbumLinks.filter { it.albumId.startsWith(DEVICE_ALBUM_PREFIX) }
            .groupBy { it.songId }
        val albumPairs = storedAlbumLinks.mapTo(hashSetOf()) { it.albumId to it.songId }
        val artistPairs = songArtistMapTable.deviceArtistPairsDirect().toHashSet()
        val indexedArtistLinksBySong = artistPairs.filter { it.artistId.startsWith(DEVICE_ARTIST_PREFIX) }
            .groupBy(SongArtistMap::songId)
        val albumIndex = DeviceAlbums(albums, albumPairs, albumSongs, indexedAlbumLinksBySong, knownAlbumIds)
        val artistIndex = DeviceArtists(artists, artistPairs, artistSongs, indexedArtistLinksBySong, knownArtistIds)
        val storedSongs = buildMap {
            for (batch in songs.chunked(500)) {
                songTable.findByIdsDirect(batch).forEach { put(it.id, it) }
            }
        }

        val formats =
            songs
                .readInBatches(formatTable::findBySongIdsDirect)
                .associateByTo(mutableMapOf(), Format::songId)
        for (track in tracks) {
            val song = track.song.copy(
                title = track.song.title.takeIf { deviceTag(it) != null }.orEmpty(),
                artistsText = deviceTag(track.song.artistsText),
            )
            val stored = storedSongs[song.id]
            indexDeviceFormat(track, song, stored, formats, toProbe)

            val albumTitle = deviceTag(track.album)
            val albumArtist = deviceTag(track.albumArtist)
            albumIndex.add(track, song, stored, albumTitle, albumArtist)
            artistIndex.add(song, albumArtist)
        }

        preserveManualGroups(songs, albumPairs, artistPairs, albumSongs, artistSongs)
        check(isCurrentOwner()) { "The storage profile changed during the on-device scan" }
    }
    return DeviceLibrarySnapshot(songs, albumSongs, artistSongs) to toProbe
}

private suspend fun Database.validDeviceAlbumLinks(
    storedAlbums: List<Album>,
    knownAlbumIds: Set<String>,
    songs: Set<String>,
): List<SongAlbumMap> {
    val invalidAlbumIds = storedAlbums.asSequence()
        .filter { it.id.startsWith(DEVICE_ALBUM_PREFIX) && it.id !in knownAlbumIds && it.title?.isManuallyModified() != true }
        .mapTo(hashSetOf(), Album::id)
    return songAlbumMapTable.deviceAlbumPairsDirect().filterNot {
        if (it.songId in songs && it.albumId in invalidAlbumIds) {
            songAlbumMapTable.deletePairDirect(it.songId, it.albumId)
            true
        } else false
    }
}

private suspend fun Database.indexDeviceFormat(
    track: IndexedDeviceTrack,
    song: Song,
    stored: Song?,
    formats: MutableMap<String, Format>,
    toProbe: MutableList<Format>,
) {
    val existing = formats[song.id]
    val sourceChanged = existing == null || !existing.hasSameSourceAs(track.format)
    if (stored == null) {
        songTable.insertIgnore(song)
    } else {
        val updated = stored.mergeDeviceMetadata(song, sourceChanged, track.hasTaggedTitle)
        if (updated != stored) songTable.upsert(updated)
    }
    if (sourceChanged) {
        formatTable.upsert(track.format)
        formats[track.format.songId] = track.format
        toProbe.add(track.format)
    } else if (existing.codecs == null) {
        toProbe.add(track.format)
    }
}

private class DeviceAlbums(
    private val albums: MutableMap<Pair<String?, String?>, Album>,
    private val albumPairs: MutableSet<Pair<String, String>>,
    private val albumSongs: MutableMap<String, MutableSet<String>>,
    private val indexedAlbumLinksBySong: Map<String, List<SongAlbumMap>>,
    private val knownAlbumIds: Set<String>,
) {
    suspend fun add(
        track: IndexedDeviceTrack,
        song: Song,
        stored: Song?,
        albumTitle: String?,
        albumArtist: String?,
    ) {
        if (albumTitle != null) {
            val albumAuthors = albumArtist ?: song.artistsText
                ?: deviceTag(stored?.artistsText?.takeUnless { it.isManuallyModified() })
            val key = deviceGroupKey(albumTitle) to deviceGroupKey(albumAuthors)
            val existingAlbum = albums[key] ?: albums[key.first to null]?.takeUnless {
                it.id.startsWith(DEVICE_ALBUM_PREFIX)
            } ?: Album(
                id = DEVICE_ALBUM_PREFIX + UUID.randomUUID(),
                title = albumTitle,
                year = track.year,
                thumbnailUrl = song.thumbnailUrl,
                authorsText = albumAuthors,
                timestamp = System.currentTimeMillis(),
            ).also { Database.albumTable.insertIgnore(it) }
            val album = if (existingAlbum.id.startsWith(DEVICE_ALBUM_PREFIX) &&
                existingAlbum.year.isNullOrBlank() && track.year != null
            ) {
                existingAlbum.copy(year = track.year).also { Database.albumTable.updateReplace(it) }
            } else existingAlbum
            albums[key] = album
            if (albumPairs.add(album.id to song.id)) {
                Database.songAlbumMapTable.map(song.id, album.id, track.trackNumber ?: -1)
            }
            albumSongs.getOrPut(album.id, ::linkedSetOf).add(song.id)
        } else {
            indexedAlbumLinksBySong[song.id].orEmpty().filter { it.albumId in knownAlbumIds }.forEach { link ->
                albumSongs.getOrPut(link.albumId, ::linkedSetOf).add(song.id)
            }
        }
    }
}

private class DeviceArtists(
    private val artists: MutableMap<String?, Artist>,
    private val artistPairs: MutableSet<SongArtistMap>,
    private val artistSongs: MutableMap<String, MutableSet<String>>,
    private val indexedArtistLinksBySong: Map<String, List<SongArtistMap>>,
    private val knownArtistIds: Set<String>,
) {
    suspend fun add(
        song: Song,
        albumArtist: String?,
    ) {
        val artistNames = listOfNotNull(song.artistsText, albumArtist)
            .flatMap { it.splitArtistNames() }
            .mapNotNull(::deviceTag)
            .distinctBy(::deviceGroupKey)
        val activeArtistIds = artistNames.mapTo(hashSetOf()) { name ->
            val artist = artists.getOrPut(deviceGroupKey(name)) {
                Artist(
                    id = DEVICE_ARTIST_PREFIX + UUID.randomUUID(),
                    name = name,
                    thumbnailUrl = song.thumbnailUrl,
                    timestamp = System.currentTimeMillis(),
                ).also { Database.artistTable.insertIgnore(it) }
            }
            val pair = SongArtistMap(song.id, artist.id)
            if (artistPairs.add(pair)) Database.songArtistMapTable.insertIgnore(pair)
            artistSongs.getOrPut(artist.id, ::linkedSetOf).add(song.id)
            artist.id
        }
        indexedArtistLinksBySong[song.id].orEmpty().forEach { link ->
            when {
                link.artistId in activeArtistIds -> Unit
                song.artistsText == null && link.artistId in knownArtistIds ->
                    artistSongs.getOrPut(link.artistId, ::linkedSetOf).add(song.id)
                else -> Database.songArtistMapTable.deletePairDirect(link.songId, link.artistId)
            }
        }
    }
}

private fun preserveManualGroups(
    songs: Set<String>,
    albumPairs: Set<Pair<String, String>>,
    artistPairs: Set<SongArtistMap>,
    albumSongs: MutableMap<String, MutableSet<String>>,
    artistSongs: MutableMap<String, MutableSet<String>>,
) {
    albumPairs.forEach { (album, song) ->
        if (!album.startsWith(DEVICE_ALBUM_PREFIX) && song in songs) {
            albumSongs.getOrPut(album, ::linkedSetOf).add(song)
        }
    }
    artistPairs.forEach { (song, artist) ->
        if (!artist.startsWith(DEVICE_ARTIST_PREFIX) && song in songs) {
            artistSongs.getOrPut(artist, ::linkedSetOf).add(song)
        }
    }
}

private fun deviceAlbumLookup(albums: List<Album>, originalName: (String, String?) -> String?): MutableMap<Pair<String?, String?>, Album> =
    albums.sortedWith(compareBy<Album> { !it.id.startsWith(DEVICE_ALBUM_PREFIX) }.thenByDescending { it.id })
        .associateByTo(mutableMapOf()) {
            deviceGroupKey(originalName(it.id, it.title)) to deviceGroupKey(it.authorsText)
        }
