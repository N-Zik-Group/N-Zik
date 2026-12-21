package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import app.n_zik.android.R
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.feature.library.playlists.screen.header.OnlinePlaylistDescription

internal fun LazyListScope.onlinePlaylistStatusItems(
    description: String?,
    showSongPlaceholders: Boolean,
    showEmptyTracks: Boolean,
    emptyModifier: Modifier,
    translator: Translator,
    languageDestination: Language?,
    translateEnabledState: MutableState<Boolean>,
    showTranslateLanguageDialogState: MutableState<Boolean>,
    otherLanguageAppState: MutableState<Languages>,
) {
    description?.let { description ->
        if (description.isNotBlank()) {
            item(
                key = "playlistInfo"
            ) {
                OnlinePlaylistDescription(
                    description = description,
                    showSongPlaceholders = showSongPlaceholders,
                    translator = translator,
                    languageDestination = languageDestination,
                    translateEnabledState = translateEnabledState,
                    showTranslateLanguageDialogState = showTranslateLanguageDialogState,
                    otherLanguageAppState = otherLanguageAppState,
                )
            }
        }
    }

    if (showEmptyTracks) {
        item(key = "empty_playlist") {
            SearchNoResults(
                modifier = emptyModifier.padding(vertical = 16.dp),
                text = stringResource(R.string.playlist_empty_no_songs),
            )
        }
    }
}
