package app.n_zik.android.components.tab.import

import java.io.InputStream
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMap
import com.github.doyaaaaaken.kotlincsv.dsl.csvReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.import.ImportFromFile
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.csvYouTubePlaylistSource
import app.n_zik.android.core.database.podcastSourceBrowseId
import app.n_zik.android.core.metadata.withoutUntrustedExplicitClearPrefix
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.utils.formatting.DurationUtils
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.utils.csv.SongCSV
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.formatting.formatAsDuration
import app.n_zik.android.utils.playlist.importCsvSongs
import app.n_zik.android.utils.playlist.importSongsToPlaylist
import app.n_zik.android.utils.playlist.playlistYouTubeAccount
import app.n_zik.android.utils.playlist.saveImportedPlaylistSort
import app.n_zik.android.utils.playlist.youtubePlaylistPushId
import app.n_zik.android.core.settings.preferences

/** Imports valid CSV rows into their source playlists or one selected destination. */
class ImportSongsFromCSV(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
) : ImportFromFile(launcher), MenuIcon, Descriptive {

    companion object {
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
                 .groupBy { if (singleTarget) "" to "" else it.playlistName to it.playlistBrowseId }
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

        internal suspend fun importFile(
            input: InputStream,
            targetPlaylistId: Long = 0L,
            sourceSuffix: String = "",
            likeImported: Boolean = false,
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
                val (name, sourceId) = identity
                if (name.isBlank()) {
                    straySongs.addAll(songs)
                } else {
                    val importedSource = csvYouTubePlaylistSource(sourceId).orEmpty()
                    val browseId = if (sourceSuffix.isEmpty()) importedSource else "${importedSource}_$sourceSuffix"
                    val playlist = Playlist(name = appContext().portablePlaylistName(name), browseId = browseId)
                    playlists[playlist] = playlists[playlist].orEmpty() + songs
                }
            }
            if (straySongs.isEmpty() && playlists.isEmpty()) {
                Toaster.w(R.string.player_no_song_found)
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

        @Composable
        operator fun invoke(targetPlaylistId: Long = 0L, sourceSuffix: String = "", likeImported: Boolean = false, onImportComplete: (() -> Unit)? = null) = ImportSongsFromCSV(
            rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                uri ?: return@rememberLauncherForActivityResult

                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    try {
                        val imported = checkNotNull(appContext().contentResolver.openInputStream(uri)).use { input ->
                            importFile(input, targetPlaylistId, sourceSuffix, likeImported)
                        }
                        if (!imported) {
                            return@launch
                        }
                        Toaster.done()
                        onImportComplete?.invoke()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch ( e: Exception ) {
                        Timber.tag("Import").w(e, "N-Zik CSV import failed")
                        when( e ) {
                            is InvalidHeaderException   -> Toaster.e( R.string.playlist_import_unsupported_format )
                            else                        -> Toaster.e( R.string.playlist_import_failed )
                        }
                    }
                }
            }
        )
    }

    override val supportedMimes: Array<String> = arrayOf("text/csv", "text/comma-separated-values")
    override val iconId: Int = R.drawable.import_outline
    override val messageId: Int = R.string.playlist_action_import
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
}

private class InvalidHeaderException(message: String) : Exception(message)
