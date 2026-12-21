package app.n_zik.android.feature.library.playlists.import

import java.io.InputStream
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMap
import com.github.doyaaaaaken.kotlincsv.dsl.csvReader
import kotlinx.coroutines.flow.first
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.csvYouTubePlaylistSource
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.metadata.withoutUntrustedExplicitClearPrefix
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.formatting.DurationUtils
import app.n_zik.android.core.csv.SongCSV
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.feature.library.playlists.actions.importCsvSongs
import app.n_zik.android.feature.library.playlists.actions.importSongsToPlaylist
import app.n_zik.android.data.sync.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.saveImportedPlaylistSort
import app.n_zik.android.feature.library.playlists.actions.youtubePlaylistPushId
import app.n_zik.android.data.settings.preferences

private fun parseFromCsvFile( inputStream: InputStream ): List<SongCSV> =
    csvReader { skipEmptyLine = true }
              .readAllWithHeader(inputStream)
              .also { rows ->
                  val validHeaders = setOf( "PlaylistBrowseId", "Duration", "PlaylistName", "MediaId", "Title", "Artists", "ThumbnailUrl" )
                  if( !rows.firstOrNull()?.keys.orEmpty().containsAll( validHeaders ) )
                      throw InvalidHeaderException( "Unsupported format" )
              }
              .fastMap { row ->

                  // Legacy exports used numeric local IDs here.
                  var browseId = row["PlaylistBrowseId"].orEmpty()
                  if( browseId.toLongOrNull() != null )
                      browseId = ""

                  // Legacy durations can be formatted or expressed in seconds.
                  val rawDuration = row["Duration"].orEmpty()
                  val convertedDuration =
                      if( rawDuration.isBlank() )
                          "0"
                      else if( !DurationUtils.isHumanReadable( rawDuration ) )
                          formatAsDuration( rawDuration.toLong().times( 1000 ) )
                      else
                          rawDuration

                  SongCSV(
                      playlistBrowseId = browseId,
                      playlistName = row["PlaylistName"].orEmpty(),
                      songId = row["MediaId"].orEmpty(),
                      title = row["Title"].orEmpty(),
                      artists = row["Artists"].orEmpty(),
                      thumbnailUrl = row["ThumbnailUrl"].orEmpty(),
                      duration = convertedDuration,
                      podcastBrowseId = podcastSourceBrowseId(row["PodcastBrowseId"]),
                  )
              }

internal fun processSongs(
    songs: List<SongCSV>,
    singleTarget: Boolean,
    likeImported: Boolean = false,
): Map<Pair<String, String>, List<Song>> =
    songs.fastFilter { it.songId.isNotBlank() }
         .groupBy {
             if (singleTarget) "" to ""
             else it.playlistName to csvYouTubePlaylistSource(it.playlistBrowseId).orEmpty()
         }
         .mapValues { (_, songs) ->
             songs.fastMap {
                 Song(
                     id = it.songId,
                     title = it.title.withoutUntrustedExplicitClearPrefix(),
                     artistsText = it.artists,
                     thumbnailUrl = it.thumbnailUrl,
                     durationText = it.duration,
                     totalPlayTimeMs = 1L,       // Bypass hidden song checker
                     likedAt = if (likeImported) System.currentTimeMillis() else null,
                     podcastBrowseId = it.podcastBrowseId,
                 )
             }
         }

internal suspend fun importPlaylistCsv(
    input: InputStream,
    targetPlaylistId: Long = 0L,
    sourceSuffix: String = "",
    likeImported: Boolean = false,
    onEmpty: () -> Unit = {},
): Boolean {
    val context = appContext()
    val owner = ProfileWorkOwner.capture(context) ?: return false
    val account = playlistYouTubeAccount()
    val target = targetPlaylistId.takeIf { it > 0 }?.let {
        checkNotNull(Database.playlistTable.findById(it).first()) { "Import target playlist no longer exists" }
    }
    val straySongs = mutableListOf<Song>()
    val playlists = linkedMapOf<Playlist, List<Song>>()
    processSongs(parseFromCsvFile(input), target != null, likeImported).forEach { (identity, songs) ->
        val (name, importedSource) = identity
        if (name.isBlank()) {
            straySongs.addAll(songs)
        } else {
            val browseId = if (sourceSuffix.isEmpty()) importedSource else "${importedSource}_$sourceSuffix"
            val playlist = Playlist(name = appContext().portablePlaylistName(name), browseId = browseId)
            playlists[playlist] = playlists[playlist].orEmpty() + songs
        }
    }
    if (straySongs.isEmpty() && playlists.isEmpty()) {
        onEmpty()
        return false
    }
    if (!ProfileWorkOwner.isBound(context, owner)) return false
    if (target != null) {
        return importSongsToPlaylist(target, straySongs, owner, likeImported) {
            target.youtubePlaylistPushId() == null || playlistYouTubeAccount() == account
        }
    }
    val preferences = context.preferences
    val createdPlaylists = Database.awaitWriteBatch {
        check(ProfileWorkOwner.isBound(context, owner)) { "Import profile changed" }
        importCsvSongs(straySongs, playlists, likeImported)
    }
    if (ProfileWorkOwner.isBound(context, owner)) preferences.saveImportedPlaylistSort(createdPlaylists)
    return true
}

internal class InvalidHeaderException(message: String) : Exception(message)
