package app.n_zik.android.feature.home.screen.album

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import app.n_zik.android.models.Album
import app.n_zik.android.design.items.AlbumItemPlaceholder

@Composable
internal fun HomeAlbumGridPlaceholder(itemSize: Dp, album: Album? = null) {
    if (album == null) {
        AlbumItemPlaceholder(itemSize, alternative = true, metadataLines = 2)
        return
    }

    val year = album.year?.takeIf { it.isNotBlank() }
    val metadata = listOfNotNull(album.authorsText?.takeIf { it.isNotBlank() }, year)
    AlbumItemPlaceholder(
        itemSize, alternative = true,
        title = album.title, metadataLines = metadata.size,
        metadata = metadata, finalMetadataIsYear = year != null,
    )
}
