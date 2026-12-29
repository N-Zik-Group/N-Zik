package app.n_zik.android.data.database.writes

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.models.Album
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.albumPage

internal fun Database.fetchMissingAlbumYear(
    albumId: String,
    mergedAlbum: Album,
    isCurrent: () -> Boolean = { !isClosed },
) {
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        try {
            if (!isCurrent()) return@launch
            val page = Innertube.albumPage(browseId = albumId)?.getOrNull() ?: return@launch
            ensureActive()
            applyMissingAlbumYear(mergedAlbum, page, isCurrent)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Timber.tag("Database").e(e, "Failed to fetch album page for year update")
        }
    }
}

/** Apply a late lookup only to an existing album that still needs a year. */
internal suspend fun Database.applyMissingAlbumYear(
    requested: Album,
    page: Innertube.PlaylistOrAlbumPage,
    isCurrent: () -> Boolean,
) {
    val year = page.year?.takeIf(String::isNotBlank) ?: return
    if (!isCurrent()) return
    val authors = page.authors.artistEntryNames().joinToString(", ")
    transaction {
        val current = albumTable.findByIdDirect(requested.id) ?: return@transaction
        if (!current.year.isNullOrBlank() || !isCurrent()) return@transaction

        // A bookmark or edit can arrive while the network request is in flight.
        fun merge(stored: String?, original: String?, fetched: String?): String? =
            if (stored != original || fetched.isNullOrBlank()) stored else PropUtils.retainIfModified(stored, fetched)

        albumTable.updateReplace(
            current.copy(
                title = merge(current.title, requested.title, page.title),
                thumbnailUrl = merge(current.thumbnailUrl, requested.thumbnailUrl, page.thumbnail?.url),
                year = year,
                authorsText = merge(current.authorsText, requested.authorsText, authors),
                shareUrl = merge(current.shareUrl, requested.shareUrl, page.url),
                timestamp = System.currentTimeMillis(),
            ),
        )
    }
}
