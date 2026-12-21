package app.n_zik.android.design.items

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.playlistThumbnailProfile
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.core.coroutines.NzikDispatchers

val HTTP_REGEX = Regex("^https?://.*")
val FOUR_CORNERS = listOf( Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart, Alignment.BottomEnd )

@Composable
internal fun rememberPlaylistThumbnail(playlistId: Long): String? {
    val context = LocalContext.current
    val profile = playlistThumbnailProfile(context)
    val thumbnail by remember(context, profile, playlistId) {
        ArtworkRevisions.changes
            .map {
                runCatching { ownedPlaylistThumbnail(context, profile, "playlist_$playlistId") }
                    .getOrNull()?.let { ArtworkRevisions.current(it.absolutePath) }
            }
            .distinctUntilChanged()
            .map { findPlaylistThumbnail(context, playlistId, profile)?.toURI()?.toString() }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
    return thumbnail
}

/** Uses the network thumbnail pipeline for HTTP URLs and the image loader for local artwork. */
@Composable
fun RenderThumbnail(
    thumbnailUrl: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    if( thumbnailUrl.matches( HTTP_REGEX ) )
        ImageCacheFactory.Thumbnail( thumbnailUrl, contentDescription, contentScale, modifier, shape = null )
    else
        ImageCacheFactory.AsyncImage(
            shape = null,
            thumbnailUrl = thumbnailUrl,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
}

@Composable
internal fun BoxWithConstraintsScope.ThumbnailRenderer(
    thumbnailUrls: List<String>,
    contentScale: ContentScale = ContentScale.Crop
) {
    if( thumbnailUrls.size >= 4 ) {
        val halfWidth = maxWidth / 2
        val halfHeight = maxHeight / 2

        FOUR_CORNERS.forEachIndexed { index, corner ->
            RenderThumbnail(
                thumbnailUrl = thumbnailUrls[index],
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.size( halfWidth, halfHeight )
                                   .align( corner )
            )
        }
    }
    else if( thumbnailUrls.isNotEmpty() )
        RenderThumbnail( thumbnailUrls.first(), null, contentScale )
}

/** Null while Room is loading. An empty emission means the playlist has no covers. */
@Composable
internal fun rememberPlaylistSongThumbnails(
    playlistId: Long,
    thumbnailSizePx: Int? = null,
): List<String>? = key(playlistId, thumbnailSizePx) {
    val thumbnails by remember(playlistId, thumbnailSizePx) {
        Database.songPlaylistMapTable.coverThumbnailUrls(playlistId)
            .map { covers ->
                if (thumbnailSizePx == null) covers else covers.mapNotNull { it.thumbnail(thumbnailSizePx) }
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
    thumbnails
}
