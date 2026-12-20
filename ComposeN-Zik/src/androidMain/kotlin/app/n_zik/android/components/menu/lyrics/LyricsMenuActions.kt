package app.n_zik.android.components.menu.lyrics

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.entries.ActionSettingEntry
import app.n_zik.android.components.menu.entries.AnimatedMenuContent
import app.n_zik.android.components.menu.entries.MenuSectionTitle
import app.n_zik.android.components.menu.entries.animatedMenuItem
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.enums.lyrics.LyricsType

@Composable
internal fun LyricsSettingsMenu.LyricsListActions(
    menuState: MenuState,
    isOffline: () -> Boolean,
    renderedType: LyricsType,
    lyricsType: () -> LyricsType,
    onEditLyrics: () -> Unit,
    canCopyLyrics: () -> Boolean,
    onCopyLyrics: () -> Unit,
    onSearchLyricsOnline: () -> Unit,
    canRefetchLyrics: () -> Boolean,
    onFetchLyricsAgain: () -> Unit,
    onShowOffsetDialog: () -> Unit,
    onPickFromLrcLib: () -> Unit,
) {
    // Section: Actions
    MenuSectionTitle(stringResource(R.string.lyrics_actions_section_title))

    // Edit Lyrics
    ActionSettingEntry(
        title = stringResource(R.string.lyrics_action_edit),
        icon = R.drawable.title_edit,
        onClick = onEditLyrics,
    )

    // Copy Lyrics
    ActionSettingEntry(
        title = stringResource(R.string.lyrics_action_copy),
        icon = R.drawable.copy,
        enabled = canCopyLyrics(),
        onClick = {
            if (!canCopyLyrics()) return@ActionSettingEntry
            menuState.hide()
            onCopyLyrics()
        }
    )

    // Search Lyrics Online
    if (!isOffline()) {
        ActionSettingEntry(
            title = stringResource(R.string.search_lyrics_online),
            icon = R.drawable.search,
            onClick = {
                onSearchLyricsOnline()
            }
        )
    }

    // Fetch Lyrics Again (network)
    if (!isOffline()) {
        ActionSettingEntry(
            title = stringResource(R.string.lyrics_action_refetch),
            icon = R.drawable.sync,
            enabled = canRefetchLyrics(),
            onClick = {
                if (canRefetchLyrics()) {
                    menuState.hide()
                    onFetchLyricsAgain()
                }
            }
        )
    }

    AnimatedMenuContent(visible = renderedType != LyricsType.Unsynced) {
        // Lyrics Offset
        ActionSettingEntry(
            title = stringResource(R.string.lyrics_offset),
            icon = R.drawable.time,
            onClick = onShowOffsetDialog,
        )
    }

    // Pick from LrcLib (network)
    AnimatedMenuContent(visible = !isOffline() && (lyricsType() == LyricsType.Synced || lyricsType() == LyricsType.Unsynced)) {
        ActionSettingEntry(
            title = stringResource(R.string.lyrics_provider_picker_label, stringResource(R.string.lyrics_brand_lrclib)),
            icon = R.drawable.search,
            onClick = onPickFromLrcLib
        )
    }

    // Spacer
    Spacer(modifier = Modifier.height(16.dp))
}

internal fun LazyGridScope.lyricsGridActions(
    menu: LyricsSettingsMenu,
    menuState: MenuState,
    isOffline: () -> Boolean,
    renderedType: LyricsType,
    lyricsType: () -> LyricsType,
    onEditLyrics: () -> Unit,
    canCopyLyrics: () -> Boolean,
    onCopyLyrics: () -> Unit,
    onSearchLyricsOnline: () -> Unit,
    canRefetchLyrics: () -> Boolean,
    onFetchLyricsAgain: () -> Unit,
    onShowOffsetDialog: () -> Unit,
    onPickFromLrcLib: () -> Unit,
) = with(menu) {
    // Section: Actions
    animatedMenuItem(R.string.lyrics_actions_section_title, fullWidth = true) { MenuSectionTitle(stringResource(R.string.lyrics_actions_section_title)) }

    // Edit Lyrics
    animatedMenuItem(R.string.lyrics_action_edit) {
        ActionSettingEntry(
            title = stringResource(R.string.lyrics_action_edit),
            icon = R.drawable.title_edit,
            onClick = onEditLyrics,
        )
    }

    // Copy Lyrics
    animatedMenuItem(R.string.lyrics_action_copy) {
        ActionSettingEntry(
            title = stringResource(R.string.lyrics_action_copy),
            icon = R.drawable.copy,
            enabled = canCopyLyrics(),
            onClick = {
                if (!canCopyLyrics()) return@ActionSettingEntry
                menuState.hide()
                onCopyLyrics()
            }
        )
    }

    // Search Lyrics Online
    if (!isOffline()) {
        animatedMenuItem(R.string.search_lyrics_online) {
            ActionSettingEntry(
                title = stringResource(R.string.search_lyrics_online),
                icon = R.drawable.search,
                onClick = {
                    onSearchLyricsOnline()
                }
            )
        }
    }

    // Fetch Lyrics Again (network)
    if (!isOffline()) {
        animatedMenuItem(R.string.lyrics_action_refetch) {
            ActionSettingEntry(
                title = stringResource(R.string.lyrics_action_refetch),
                icon = R.drawable.sync,
                enabled = canRefetchLyrics(),
                onClick = {
                    if (canRefetchLyrics()) {
                        menuState.hide()
                        onFetchLyricsAgain()
                    }
                }
            )
        }
    }

    if (renderedType != LyricsType.Unsynced) {
        // Lyrics Offset
        animatedMenuItem(R.string.lyrics_offset) {
            ActionSettingEntry(
                title = stringResource(R.string.lyrics_offset),
                icon = R.drawable.time,
                onClick = onShowOffsetDialog,
            )
        }
    }

    // Pick from LrcLib (network)
    if (lyricsType() == LyricsType.Synced || lyricsType() == LyricsType.Unsynced) {
        if (!isOffline()) {
            animatedMenuItem(R.string.lyrics_provider_picker_label) {
                ActionSettingEntry(
                    title = stringResource(R.string.lyrics_provider_picker_label, stringResource(R.string.lyrics_brand_lrclib)),
                    icon = R.drawable.search,
                    onClick = onPickFromLrcLib
                )
            }
        }
    }

    // Spacer
    item { Spacer(modifier = Modifier.height(16.dp)) }
}
