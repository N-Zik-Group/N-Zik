package app.n_zik.android.feature.library.albums.screen.tracks

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.SongItemPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.align
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun BoxScope.AlbumTrackNumber(trackNumber: Int, thumbnailSizeDp: Dp) {
    BasicText(
        text = trackNumber.toString(),
        style = typography().s
            .semiBold
            .center
            .color(
                colorPalette().textDisabled
            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(thumbnailSizeDp)
            .align(Alignment.Center)
    )
}

@Composable
internal fun AlbumTrackPlaceholder(trackNumber: Int, song: Song) {
    SongItemPlaceholder(trackNumber = trackNumber, title = song.cleanTitle(), artist = song.cleanArtistsText())
}
