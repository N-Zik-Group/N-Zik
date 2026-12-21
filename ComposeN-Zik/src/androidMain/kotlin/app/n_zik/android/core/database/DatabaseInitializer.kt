package app.n_zik.android.core.database

import androidx.room.AutoMigration
import androidx.room.InvalidationTracker
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.database.migration.v10to19.From10To11Migration
import app.n_zik.android.data.database.migration.v10to19.From11To12Migration
import app.n_zik.android.data.database.migration.v10to19.From14To15Migration
import app.n_zik.android.data.database.migration.v20to29.From20To21Migration
import app.n_zik.android.data.database.migration.v20to29.From21To22Migration
import app.n_zik.android.data.database.migration.v20to29.From22To23Migration
import app.n_zik.android.data.database.migration.v20to29.From23To24Migration
import app.n_zik.android.data.database.migration.v20to29.From24To25Migration
import app.n_zik.android.data.database.migration.v20to29.From25To26Migration
import app.n_zik.android.data.database.migration.v20to29.From26To27Migration
import app.n_zik.android.data.database.migration.v20to29.From27To28Migration
import app.n_zik.android.data.database.migration.v20to29.From29To30Migration
import app.n_zik.android.data.database.migration.v30to39.From30To31Migration
import app.n_zik.android.data.database.migration.v30to39.From31To32Migration
import app.n_zik.android.data.database.migration.v30to39.From32To33Migration
import app.n_zik.android.data.database.migration.v30to39.From33To34Migration
import app.n_zik.android.data.database.migration.v30to39.From34To35Migration
import app.n_zik.android.data.database.migration.v30to39.From35To36Migration
import app.n_zik.android.data.database.migration.v30to39.From36To37Migration
import app.n_zik.android.data.database.migration.v30to39.From37To38Migration
import app.n_zik.android.data.database.migration.v30to39.From38To39Migration
import app.n_zik.android.data.database.migration.v30to39.From39To40Migration
import app.n_zik.android.data.database.migration.v0to9.From3To4Migration
import app.n_zik.android.data.database.migration.v40to49.From40To41Migration
import app.n_zik.android.data.database.migration.v40to49.From41To42Migration
import app.n_zik.android.data.database.migration.v40to49.From42To43Migration
import app.n_zik.android.data.database.migration.v40to49.From43To44Migration
import app.n_zik.android.data.database.migration.v40to49.From44To45Migration
import app.n_zik.android.data.database.migration.v40to49.From45To46Migration
import app.n_zik.android.data.database.migration.v0to9.From7To8Migration
import app.n_zik.android.data.database.migration.v0to9.From8To9Migration
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Event
import app.n_zik.android.models.HistoryAddition
import app.n_zik.android.models.Format
import app.n_zik.android.models.Lyrics
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.QueuedMediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.android.models.SortedSongPlaylistMap
import app.n_zik.android.requireLibraryAccess
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.tables.EventTable
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.database.tables.LyricsTable
import app.n_zik.android.data.database.tables.PlaylistTable
import app.n_zik.android.data.database.tables.QueuedMediaItemTable
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongPlaylistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.database.writes.LIBRARY_SCHEMA_VERSION
import app.n_zik.android.data.database.Converters
import app.n_zik.android.data.database.Database

@androidx.room.Database(
    entities = [
        Song::class,
        SongPlaylistMap::class,
        Playlist::class,
        PlaylistSourceState::class,
        Artist::class,
        SongArtistMap::class,
        Album::class,
        SongAlbumMap::class,
        QueuedMediaItem::class,
        Format::class,
        Event::class,
        HistoryAddition::class,
        Lyrics::class,
        ImportSong::class,
    ],
    views = [
        SortedSongPlaylistMap::class
    ],
    version = LIBRARY_SCHEMA_VERSION,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4, spec = From3To4Migration::class),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8, spec = From7To8Migration::class),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 11, to = 12, spec = From11To12Migration::class),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
        AutoMigration(from = 20, to = 21, spec = From20To21Migration::class),
        AutoMigration(from = 21, to = 22, spec = From21To22Migration::class),
        AutoMigration(from = 28, to = 29),
        AutoMigration(from = 46, to = 47),
        AutoMigration(from = 47, to = 48),
    ],
)
@TypeConverters(Converters::class)
abstract class DatabaseInitializer protected constructor() : RoomDatabase() {
    abstract val albumTable: AlbumTable
    abstract val artistTable: ArtistTable
    abstract val eventTable: EventTable
    abstract val formatTable: FormatTable
    abstract val lyricsTable: LyricsTable
    abstract val playlistTable: PlaylistTable
    abstract val playlistSourceStateTable: PlaylistSourceStateTable
    abstract val queueTable: QueuedMediaItemTable
    abstract val songAlbumMapTable: SongAlbumMapTable
    abstract val songArtistMapTable: SongArtistMapTable
    abstract val songPlaylistMapTable: SongPlaylistMapTable
    abstract val songTable: SongTable
    abstract val importSongTable: ImportSongTable

    companion object {
        val Instance: DatabaseInitializer by lazy {
            val context = appContext()
            context.requireLibraryAccess()
            val db = Room.databaseBuilder(
                    context = context,
                    klass = DatabaseInitializer::class.java,
                    name = Database.FILE_NAME
                )
                .setQueryExecutor(NzikDispatchers.ROOM_QUERY_EXECUTOR)
                .setTransactionExecutor(NzikDispatchers.ROOM_TX_EXECUTOR)
                .addMigrations(
                    From8To9Migration(),
                    From10To11Migration(),
                    From14To15Migration(),
                    From22To23Migration(),
                    From23To24Migration(),
                    From24To25Migration(),
                    From25To26Migration(),
                    From26To27Migration(),
                    From27To28Migration(),
                    From29To30Migration(),
                    From30To31Migration(),
                    From31To32Migration(),
                    From32To33Migration(),
                    From33To34Migration(),
                    From34To35Migration(),
                    From35To36Migration,
                    From36To37Migration,
                    From37To38Migration,
                    From38To39Migration,
                    From39To40Migration,
                    From40To41Migration,
                    From41To42Migration,
                    From42To43Migration,
                    From43To44Migration,
                    From44To45Migration,
                    From45To46Migration,
                )
                .fallbackToDestructiveMigration()
                .build()

            db.invalidationTracker.addObserver(object : InvalidationTracker.Observer(
                "Song", "Playlist", "SongPlaylistMap", "Album", "Artist", "SongArtistMap", "SongAlbumMap"
            ) {
                override fun onInvalidated(tables: Set<String>) {
                    BackupManager.triggerOnChangeBackup(appContext())
                }
            })

            db
        }
    }
}
