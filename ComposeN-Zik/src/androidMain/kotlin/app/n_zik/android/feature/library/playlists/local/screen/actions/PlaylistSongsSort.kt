package app.n_zik.android.feature.library.playlists.local.screen.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.localPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.semiBold

class PlaylistSongsSort private constructor(
    menuState: MenuState,
    sortByState: MutableState<PlaylistSongSortBy>,
    sortOrderState: MutableState<SortOrder>,
    styleState: MutableState<MenuStyle>,
    private val isRewind: Boolean,
    private val persistFirstCriterion: (PlaylistSongSortBy) -> Unit,
): Sort<PlaylistSongSortBy>(
    menuState, sortByState, sortOrderState, styleState,
    sortMenuOrderKey = localPlaylistSortMenuOrderKey,
    sortMenuPrefix = "pl"
) {

    companion object {
        @Composable
        operator fun invoke(playlistId: Long, isRewind: Boolean = false): PlaylistSongsSort {
            val sortKey = "PlaylistSongsSortBy_$playlistId"
            val preferences = LocalContext.current.preferences
            return PlaylistSongsSort(
                LocalMenuState.current,
                rememberPreference(sortKey, PlaylistSongSortBy.Title),
                rememberPreference("PlaylistSongsSortOrder_$playlistId", SortOrder.Ascending),
                rememberPreference(menuStyleKey, MenuStyle.List),
                isRewind,
                persistFirstCriterion = { criterion ->
                    if (!preferences.contains(sortKey)) preferences.edit().putString(sortKey, criterion.name).apply()
                },
            )
        }
    }

    override var sortBy: PlaylistSongSortBy
        get() = super.sortBy
        set(value) {
            super.sortBy = value
            // Selecting the displayed default still records an explicit preference.
            persistFirstCriterion(value)
        }

    /** Spec 2: "Rewind Top" exists only in the sort menu of the generated `rewind-*` playlists; every other playlist keeps the classic option list. */
    override fun getEnumConstants(): List<PlaylistSongSortBy> =
        super.getEnumConstants().filter { it != PlaylistSongSortBy.RewindTop || isRewind }

    @Composable
    override fun ToolBarButton() {
        super.ToolBarButton()

        BasicText(
            text = this.sortBy.text,
            style = typography().s.semiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clip(uiRoundnessShape()).clickable(onClick = ::onLongClick)
        )
    }
}
