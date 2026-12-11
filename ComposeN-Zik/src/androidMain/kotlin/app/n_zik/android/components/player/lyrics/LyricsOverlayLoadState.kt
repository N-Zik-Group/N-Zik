package app.n_zik.android.components.player.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsType

@Composable
internal fun BoxScope.LyricsOverlayLoadState(
    text: String?,
    allSyncedSourcesChecked: () -> Boolean,
    noSyncedSourcesChecked: () -> Boolean,
    forceShimmer: Boolean,
    isError: () -> Boolean,
    invalidSyncedLyrics: () -> Boolean,
    isFetching: () -> Boolean,
    statusType: LyricsType,
    lyricsOnCover: Boolean,
    fontSize: () -> LyricsFontSize,
    customSize: Float,
    alignment: () -> LyricsAlignment,
    onEmptyUnchecked: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    renderLyrics: @Composable BoxScope.(String) -> Unit,
) {
    val syncedSourcesChecked = allSyncedSourcesChecked()
    val noLyricsFound = text == null && syncedSourcesChecked

    Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
        LyricsFetchErrorBanner(
            visible = ((!forceShimmer && isError() && text == null) || invalidSyncedLyrics()) &&
                !noLyricsFound && !isFetching(),
            showlyricsthumbnail = lyricsOnCover,
        )

        if (text?.isEmpty() == true && noSyncedSourcesChecked()) {
            onEmptyUnchecked()
        }

        if (text?.isNotEmpty() == true) {
            renderLyrics(text)
        }

        LyricsStatusContent(
            showMissing = !forceShimmer && noLyricsFound && !isFetching(),
            showLoading = text.isNullOrEmpty() && (forceShimmer || isFetching() || text == null && !isError() && !noLyricsFound),
            type = statusType,
            fontSize = fontSize(),
            customSize = customSize,
            alignment = alignment(),
            onRetry = onRetry,
            onEdit = onEdit,
        )
    }
}
