package app.n_zik.android.playback.services.automotive.session.selection

import androidx.media3.common.MediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.playback.services.automotive.models.mapping.SessionMediaItemMapper
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

internal object AutoBrowseSnapshotTestFixtures {
    fun clearDatabase() {
        // JUnit setup is synchronous; Room requires its DAO work off the main thread.
        runBlocking { withContext(NzikDispatchers.DATA) { DatabaseInitializer.Instance.clearAllTables() } }
    }

    fun mapped(parent: String, ids: List<String>): List<MediaItem> = ids.map { id ->
        SessionMediaItemMapper.mapSongToMediaItem(Song.makePlaceholder(id), parent)
    }
}
