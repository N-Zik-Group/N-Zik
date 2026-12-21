@file:JvmName("OnlineAlbumItemMenuKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.albums.menu

import app.n_zik.android.models.Album
import app.n_zik.android.data.metadata.PropUtils

internal fun onlineAlbumMenuDisplay(
    stored: Album,
    title: String?,
    thumbnailUrl: String?,
    year: String?,
    credits: String?,
): Album = stored.copy(
    title = PropUtils.retainIfModified(stored.title, title ?: stored.title),
    thumbnailUrl = PropUtils.retainIfModified(stored.thumbnailUrl, thumbnailUrl ?: stored.thumbnailUrl),
    year = year ?: stored.year,
    authorsText = credits,
)

internal fun onlineAlbumBookmarkChange(likeState: Boolean?, dislikesEnabled: Boolean): Boolean? =
    when (likeState) {
        true -> false
        false -> if (dislikesEnabled) null else true
        null -> true
    }
