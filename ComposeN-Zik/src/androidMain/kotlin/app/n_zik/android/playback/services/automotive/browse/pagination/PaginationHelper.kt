package app.n_zik.android.playback.services.automotive.browse.pagination

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.R
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.browse.home.HOME_GROUP

/** Pages content without counting playback actions as songs. */
object PaginationHelper {
    private const val ITEMS_PER_PAGE = 200

    /** Applies the browser contract after the legacy page-folder presentation. */
    fun slice(items: List<MediaItem>, page: Int, pageSize: Int): List<MediaItem> {
        require(page >= 0 && pageSize > 0)
        val offset = page.toLong() * pageSize.toLong()
        if (offset >= items.size) return emptyList()
        return items.subList(offset.toInt(), minOf(items.size.toLong(), offset + pageSize).toInt())
    }

    fun paginate(context: Context, filteredList: List<MediaItem>, actualParentId: String, pageIndex: Int): List<MediaItem> {
        // The browser slices the flat Home feed. Synthetic page folders would hide every
        // heading beyond 200 items and move the first shuffle out of its section.
        if (actualParentId == AutoSessionConstants.ID_QUICK_PICKS &&
            filteredList.firstOrNull()?.mediaMetadata?.extras?.containsKey(HOME_GROUP) == true
        ) return filteredList
        val shuffle = filteredList.firstOrNull { AutoMediaIdContract.isShuffle(it.mediaId) }
        val navigation = filteredList.filter { AutoMediaIdContract.parseSearchContinuation(it.mediaId) != null }
        val content = filteredList.filterNot { AutoMediaIdContract.isQueueAction(it.mediaId) || AutoMediaIdContract.parseSearchContinuation(it.mediaId) != null }
        val playAll = shuffle?.takeUnless {
            it.mediaId == AutoSessionConstants.ID_LUCKY_SHUFFLE || actualParentId == AutoSessionConstants.ID_QUICK_PICKS
        }
            ?.let { AutoSessionConstants.playAllItem(context, AutoMediaIdContract.playAllFor(it.mediaId)) }
        val actions = listOfNotNull(playAll, shuffle)
        if (pageIndex >= 0) {
            val offset = pageIndex.toLong() * ITEMS_PER_PAGE
            if (offset >= content.size) return emptyList()
            return actions + content.drop(offset.toInt()).take(ITEMS_PER_PAGE) + navigation
        }
        if (content.size <= ITEMS_PER_PAGE) return actions + content + navigation
        val folders = content.chunked(ITEMS_PER_PAGE).mapIndexed { index, chunk ->
            val start = index * ITEMS_PER_PAGE + 1
            val end = start + chunk.size - 1
            browsableMediaItem(
                AutoMediaIdContract.page(actualParentId, index),
                context.getString(R.string.automotive_page_range, index + 1, start, end),
                null,
                drawableUri(context, R.drawable.library),
                MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
            )
        }
        return actions + folders + navigation
    }
}
