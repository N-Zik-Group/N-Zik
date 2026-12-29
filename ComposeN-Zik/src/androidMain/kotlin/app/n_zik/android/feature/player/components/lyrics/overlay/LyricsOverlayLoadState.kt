package app.n_zik.android.feature.player.components.lyrics.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsType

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
    requiresParsing: Boolean,
    lyricsOnCover: Boolean,
    fontSize: () -> LyricsFontSize,
    customSize: Float,
    alignment: () -> LyricsAlignment,
    onEmptyUnchecked: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    renderLyrics: @Composable BoxScope.(String, () -> Unit) -> Unit,
) {
    val syncedSourcesChecked = allSyncedSourcesChecked()
    val noLyricsFound = text == null && syncedSourcesChecked

    val fetching = isFetching()
    val missing = !forceShimmer && noLyricsFound && !fetching
    val hasText = !text.isNullOrEmpty()
    // Keep previously parsed lines visible while the renderer refreshes its text.
    var parsed by remember(hasText, requiresParsing) { mutableStateOf(false) }
    val loading = lyricsLoading(text, requiresParsing, parsed, forceShimmer, fetching, isError, noLyricsFound)
    val transition = rememberShimmerTransition(loading)

    if (text?.isEmpty() == true && noSyncedSourcesChecked()) {
        onEmptyUnchecked()
    }

    Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
        transition.Content {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LyricsFetchErrorBanner(
                    visible = showLyricsError(text, forceShimmer, isError, invalidSyncedLyrics, noLyricsFound, fetching),
                    showlyricsthumbnail = lyricsOnCover,
                )
                if (!text.isNullOrEmpty()) {
                    renderLyrics(text) { parsed = true }
                }
                if (missing) LyricsStatusContent(onRetry, onEdit)
            }
        }
        transition.Placeholder {
            LyricsLoadingShimmer(statusType, fontSize(), customSize, alignment())
        }
    }
}

private fun lyricsLoading(
    text: String?,
    requiresParsing: Boolean,
    parsed: Boolean,
    forceShimmer: Boolean,
    fetching: Boolean,
    isError: () -> Boolean,
    noLyricsFound: Boolean,
): Boolean = if (!text.isNullOrEmpty()) {
    requiresParsing && !parsed
} else {
    forceShimmer || fetching || text == null && !isError() && !noLyricsFound
}

private fun showLyricsError(
    text: String?,
    forceShimmer: Boolean,
    isError: () -> Boolean,
    invalidSyncedLyrics: () -> Boolean,
    noLyricsFound: Boolean,
    fetching: Boolean,
): Boolean = (!forceShimmer && isError() && text == null || invalidSyncedLyrics()) && !noLyricsFound && !fetching
