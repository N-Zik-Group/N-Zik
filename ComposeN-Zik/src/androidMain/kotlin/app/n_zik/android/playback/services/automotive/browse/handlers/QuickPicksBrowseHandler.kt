package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.innertube.Innertube

class QuickPicksBrowseHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == AutoSessionConstants.ID_QUICK_PICKS

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        val generation = Innertube.browseSessionGeneration.value
        fun current() = generation == Innertube.browseSessionGeneration.value && access.online
        if (!current()) return emptyList()
        val candidateList = QuickPicksRepository.browseSongs(context, database)
        if (!current()) return emptyList()
        val items = candidateList.map { song -> CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal) }
        if (!current()) return emptyList()
        return items.distinctBy { it.mediaId }
    }
}
