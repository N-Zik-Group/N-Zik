package app.n_zik.android.data.database.writes

import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.models.Album
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.albumPage

internal fun Database.fetchMissingAlbumYear(albumId: String, mergedAlbum: Album) {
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
