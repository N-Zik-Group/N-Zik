package app.n_zik.android.feature.home.screen.album

import androidx.compose.runtime.Composable
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.models.Album
import app.n_zik.android.design.items.AlbumItemPlaceholder

@Composable
internal fun HomeAlbumGridPlaceholder(itemSize: ItemSize, album: Album? = null) {
    if (album == null) {
        AlbumItemPlaceholder(itemSize.artworkSize, alternative = itemSize.isGrid, metadataLines = 2)
        return
    }

    val year = album.year?.takeIf { it.isNotBlank() }
    val metadata = listOfNotNull(album.authorsText?.takeIf { it.isNotBlank() }, year)
    AlbumItemPlaceholder(
        itemSize.artworkSize, alternative = itemSize.isGrid,
        title = album.title, metadataLines = metadata.size,
        metadata = metadata, finalMetadataIsYear = year != null,
    )
}
