package app.n_zik.android.app.navigation.tabs.import

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.github.doyaaaaaken.kotlincsv.dsl.csvReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.backup.importing.components.ImportFromFile
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.withoutUntrustedExplicitClearPrefix
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.formatAsDuration
import app.n_zik.android.feature.library.playlists.actions.importServiceSongsToPlaylist
import app.n_zik.android.feature.library.playlists.actions.importSongsToPlaylist
import app.n_zik.android.feature.library.playlists.actions.playlistYouTubeAccount
import app.n_zik.android.feature.library.playlists.actions.recordServiceImportPositions
import app.n_zik.android.core.media.splitArtistNames

class ImportSongsFromServices private constructor(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
): ImportFromFile(launcher), Descriptive, MenuIcon {

    companion object {
        private data class ImportedRow(val song: Song, val album: Album, val artists: List<Artist>)

        internal suspend fun openFile(
            uri: Uri,
            targetPlaylistId: Long = 0L,
            source: String? = null,
            likeImported: Boolean = false,
            beforeTransaction: (Int, Map<String, String>, String?) -> Unit = { _,_,_ -> },
            afterTransaction: ( Int, Song, Album, List<Artist> ) -> Unit = { _,_,_,_ -> },
            onImportComplete: ((Long) -> Unit)? = null,
        ): Boolean {
            val context = appContext()
            val owner = ProfileWorkOwner.capture(context) ?: return false
            val account = playlistYouTubeAccount()
            val confirmedDestination = if (targetPlaylistId > 0L) {
                Database.playlistTable.findById(targetPlaylistId).first() ?: return false
            } else null
            var fileName = uri.lastPathSegment ?: context.getString(R.string.playlist_import_default_name)
            context.applicationContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex != -1) {
                    fileName = cursor.getString(nameIndex)
                }
            }
            var activePlaylistId = targetPlaylistId
            var createPlaylist = false
            val importedRows = mutableListOf<ImportedRow>()
            val beforeActions = mutableListOf<() -> Unit>()

            checkNotNull(context.contentResolver.openInputStream(uri))
                .use { inputStream ->

                    csvReader().open(inputStream) {
                        readAllWithHeaderAsSequence().forEachIndexed { index, row: Map<String, String> ->
                            
                            val isSpotifyFormat = row.containsKey("Track URI")
                            val isRiplayFormat = row.containsKey("AlbumId") || row.containsKey("ArtistIds")
                            val formatMatches = when (source?.removeSuffix("_HOMESONGS")) {
                                "SPOTIFY_IMPORT" -> isSpotifyFormat
                                "RIPLAY_IMPORT" -> isRiplayFormat && !isSpotifyFormat
                                else -> true
                            }
                            require(formatMatches) { "CSV headers do not match the selected import source" }
                            if (targetPlaylistId == 0L && (isSpotifyFormat || isRiplayFormat)) {
                                createPlaylist = true
                            }

                            beforeActions += { beforeTransaction(index, row, fileName) }
                            runCatching parseRow@{

                                val song: Song
                                val album: Album
                                val artists: List<Artist>

                                if (isSpotifyFormat) {
                                    val explicitPrefix = if (row["Explicit"] == "true") EXPLICIT_PREFIX else ""
                                    val mediaId = row["Track URI"]?.takeIf(String::isNotBlank) ?: return@parseRow
                                    val title = row["Track Name"]?.takeIf(String::isNotBlank) ?: return@parseRow
                                    val artistsText = row["Artist Name(s)"] ?: ""
                                    val durationText = row["Duration (ms)"]?.trim()?.toLongOrNull()
                                        ?.takeIf { it >= 0L }?.let(::formatAsDuration)

                                    val thumbnailUrl = row["Album Image URL"] ?: row["Image URL"] ?: row["Track Preview URL"]

                                    song = Song(
                                        id = mediaId,
                                        title = explicitPrefix + title.withoutUntrustedExplicitClearPrefix(),
                                        artistsText = artistsText,
                                        durationText = durationText,
                                        thumbnailUrl = thumbnailUrl,
                                        totalPlayTimeMs = 1L,
                                        likedAt = if (likeImported) System.currentTimeMillis() else null
                                    )

                                    val albumTitle = row["Album Name"]
                                    album = Album(
                                        id = "",
                                        title = albumTitle
                                    )

                                    val artistNames = row["Artist Name(s)"]?.splitArtistNames()
                                    artists = artistNames?.map { name ->
                                        Artist(
                                            id = "",
                                            name = name.trim()
                                        )
                                    } ?: mutableListOf()

                                } else {
                                    val explicitPrefix = if (row["Explicit"] == "true") "e:" else ""
                                    val pseudoMediaId = (row["Track Name"].orEmpty()+row["Artist Name(s)"].orEmpty()).filter { it.isLetterOrDigit() }
                                    val mediaId = row["MediaId"] ?: pseudoMediaId
                                    if (mediaId.isBlank()) return@parseRow
                                    
                                    val title = (row["Title"] ?: row["Track Name"])?.takeIf(String::isNotBlank)
                                        ?: return@parseRow
                                    val artistsText = row["Artists"] ?: row["Artist Name(s)"] ?: ""

                                    val durationText = row["Duration"]?.takeIf { it.isNotBlank() } ?: "00:00"

                                    song = Song(
                                        id = mediaId,
                                        title = explicitPrefix + title.withoutUntrustedExplicitClearPrefix(),
                                        artistsText = artistsText,
                                        durationText = durationText,
                                        thumbnailUrl = row["ThumbnailUrl"] ?: "",
                                        totalPlayTimeMs = 1L,
                                        likedAt = if (likeImported) System.currentTimeMillis() else null
                                    )

                                    val albumId = row["AlbumId"] ?: ""
                                    val albumTitle = row["AlbumTitle"]
                                    album = Album(
                                        id = albumId,
                                        title = albumTitle
                                    )

                                    val artistNames = row["Artists"]?.splitArtistNames()
                                    val artistIds = row["ArtistIds"]?.split(",")
                                    val mutableArtists = mutableListOf<Artist>()
                                    if (artistIds != null && (artistNames?.size == artistIds.size)) {
                                        for(idx in artistIds.indices){
                                            val artistName = artistNames.getOrNull(idx)
                                            val artistId = artistIds.getOrNull(idx)
                                            if(artistId!=null){
                                                mutableArtists.add(Artist(id = artistId, name = artistName))
                                            }
                                        }
                                    }
                                    artists = mutableArtists
                                }

                                importedRows += ImportedRow(song, album, artists)
                            }.onFailure { Timber.tag("Import").w(it, "Skipping invalid service import row %d", index) }
                        }
                        
                    }
                }
            if (importedRows.isEmpty()) return false
            val songs = importedRows.map { it.song }
            val onRecorded = { index: Int, position: Int ->
                val row = importedRows[index]
                afterTransaction(position, row.song, row.album, row.artists)
            }
            fun ownsDestination() = ProfileWorkOwner.isBound(context, owner) &&
                (confirmedDestination == null || playlistYouTubeAccount() == account)
            if (confirmedDestination != null &&
                !importSongsToPlaylist(confirmedDestination, songs, owner, likeImported, ::ownsDestination)
            ) {
                return false
            }
            Database.awaitWriteBatch {
                transaction {
                    check(ownsDestination()) { "Import no longer owns the library" }
                    if (createPlaylist) {
                        val newPlaylist = Playlist(
                            name = context.portablePlaylistName(fileName.substringBeforeLast(".")),
                            browseId = source,
                        )
                        activePlaylistId = playlistTable.insert(newPlaylist)
                    }
                    beforeActions.forEach { it() }
                    if (confirmedDestination != null) recordServiceImportPositions(confirmedDestination.id, songs, onRecorded)
                    else importServiceSongsToPlaylist(
                        activePlaylistId.takeIf { it > 0L }, songs, likeImported, onRecorded,
                    )
                }
            }
            onImportComplete?.invoke(activePlaylistId)
            return true
        }

        @JvmStatic
        @Composable
        fun init(
            beforeTransaction: (Int, Map<String, String>, String?) -> Unit = { _,_,_ ->},
            afterTransaction: ( Int, Song, Album, List<Artist> ) -> Unit = { _,_,_,_ -> },
            playlistIdForMatch: Long = 0L,
            playlistName: String = "",
            source: String? = null,
            likeImported: Boolean = false,
            onImportComplete: ((Long) -> Unit)? = null
        ): ImportSongsFromServices {
            val coroutineScope = rememberCoroutineScope()
            return ImportSongsFromServices(
                rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if( uri == null ) return@rememberLauncherForActivityResult
                    
                    coroutineScope.launch(NzikDispatchers.DATA) {
                        try {
                            val imported = openFile(uri, playlistIdForMatch, source, likeImported, beforeTransaction,
                                afterTransaction, onImportComplete)
                            if (imported) Toaster.done()
                            else Toaster.w(R.string.player_no_song_found)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("Import").w(error, "Service CSV import failed")
                            Toaster.e(R.string.playlist_import_failed)
                        }
                    }
                }
            )
        }
    }

    override val supportedMimes: Array<String> = arrayOf("text/csv", "text/comma-separated-values")
    override val messageId: Int = R.string.playlist_action_import
    override val iconId: Int = R.drawable.import_outline
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

}
