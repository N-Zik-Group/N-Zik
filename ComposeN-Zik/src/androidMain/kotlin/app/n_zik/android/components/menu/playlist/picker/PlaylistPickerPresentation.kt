package app.n_zik.android.components.menu.playlist.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.home.libraryPlaylistChipOrder
import app.n_zik.android.components.glass.actions.GlassSectionAction
import app.n_zik.android.components.glass.actions.GlassSectionActions
import app.n_zik.android.components.glass.policy.isGlassMotionAllowed
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.entries.MenuHeaderTitle
import app.n_zik.android.components.menu.entries.menuHeaderBackAction
import app.n_zik.android.components.menu.entries.menuPageInteraction
import app.n_zik.android.components.menu.playlist.PlaylistPickerFeedback
import app.n_zik.android.components.menu.playlist.PlaylistPickerRead
import app.n_zik.android.components.menu.playlist.matchesPickerQuery
import app.n_zik.android.components.menu.playlist.menuItemCount
import app.n_zik.android.components.menu.playlist.playlistPickerEmptyBody
import app.n_zik.android.components.menu.playlist.playlistPickerGridFeedback
import app.n_zik.android.components.search.SearchHeaderVisibility
import app.n_zik.android.components.settings.common.controls.SettingsDescription
import app.n_zik.android.components.tab.controls.Search
import app.n_zik.android.components.ui.loading.rememberShimmerRows
import app.n_zik.android.components.ui.screens.home.header.GlassHomeChips
import app.n_zik.android.components.ui.screens.home.library.HomeLibrarySubfilter
import app.n_zik.android.components.ui.screens.home.library.HomeLibrarySubfilterRow
import app.n_zik.android.components.ui.screens.home.library.YouTubeLibraryFilter
import app.n_zik.android.components.ui.screens.home.library.YouTubeLibraryFilterChip
import app.n_zik.android.components.ui.screens.home.library.matchesYouTubeLibraryFilter
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.core.settings.homePlaylistsOrderKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.showPinnedPlaylistsKey
import app.n_zik.android.core.settings.showYtPlaylistsKey

@Composable
internal fun PlaylistPickerSearchRows(
    previews: List<PlaylistPreview>,
    matchingIds: Set<Long>,
    content: @Composable (PlaylistPreview) -> Unit,
) {
    previews.forEach { preview ->
        key(preview.playlist.id) {
            val matches = preview.playlist.id in matchingIds
            SearchHeaderVisibility(matches) {
                Box(Modifier.menuPageInteraction(matches)) { content(preview) }
            }
        }
    }
}

@Composable
internal fun PlaylistPickerHeader(
    title: String,
    search: Search,
    onBack: (() -> Unit)?,
    onCreate: () -> Unit,
    adding: Boolean,
) {
    val textColor = colorPalette().text
    val backAction = onBack?.let { menuHeaderBackAction(it) }
    MenuHeaderTitle(
        title = title,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        titleMaxLines = 2,
        leading = {
            GlassSectionActions(
                listOfNotNull(
                    backAction,
                    GlassSectionAction(
                        icon = R.drawable.search_circle,
                        contentDescription = stringResource(R.string.search_title),
                        nativeColor = textColor,
                        glassColor = textColor,
                        onClick = search::onShortClick,
                    ),
                ),
            )
        },
        trailing = {
            GlassSectionActions(
                listOf(
                    GlassSectionAction(
                        icon = R.drawable.add_in_playlist,
                        contentDescription = stringResource(R.string.playlist_action_create),
                        nativeColor = textColor,
                        glassColor = textColor,
                        onClick = onCreate,
                        enabled = !adding,
                        loading = adding,
                    ),
                ),
            )
        },
    )
}

internal class PlaylistPickerFilters {
    var group by mutableIntStateOf(R.string.common_option_all)
    var youtube by mutableStateOf(YouTubeLibraryFilter.All)
    val input = mutableStateOf(TextFieldValue(""))
    val searchVisible = mutableStateOf(false)
}

@Composable
internal fun PlaylistPickerMenu(
    style: MenuStyle,
    playlistRead: PlaylistPickerRead,
    search: Search,
    sections: PlaylistPickerSections,
    filters: PlaylistPickerFilters,
    showDeviceTab: Boolean,
    partialSource: Boolean,
    header: @Composable ColumnScope.() -> Unit,
    entry: @Composable (PlaylistPreview, Boolean, () -> Boolean) -> Unit,
) {
    val all = R.string.common_option_all
    val showPinned by rememberPreference(showPinnedPlaylistsKey, true)
    val showYouTube by rememberPreference(showYtPlaylistsKey, true)
    val chipOrder by rememberPreference(homePlaylistsOrderKey, "")
    val availableGroups = libraryPlaylistChipOrder(chipOrder).mapNotNull { id ->
        when (id) {
            "pinned_playlists" -> R.string.playlist_pinned_title.takeIf { showPinned }
            "yt_playlists" -> R.string.sync_youtube_playlists_title.takeIf { showYouTube }
            "on_device" -> R.string.library_on_device_title.takeIf { showDeviceTab }
            else -> null
        }
    }
    val activeGroup = filters.group.takeIf { it in availableGroups } ?: all
    val openOnDevice = activeGroup == R.string.library_on_device_title
    val query = search.filterQuery
    val searchAndFilters: @Composable ColumnScope.() -> Unit = {
        search.SearchBar(this)
        if (partialSource) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SettingsDescription(stringResource(R.string.playlist_add_source_incomplete))
            }
        }
        if (availableGroups.isNotEmpty()) {
            GlassHomeChips(
                chips = (listOf(all) + availableGroups).map {
                    val label = if (it == R.string.sync_youtube_playlists_title) R.string.library_youtube_playlists_label else it
                    it to stringResource(label)
                },
                currentValue = activeGroup,
                onValueUpdate = { filters.group = it },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
            )
            val subfilter = HomeLibrarySubfilter.YouTube.takeIf {
                activeGroup == R.string.sync_youtube_playlists_title
            }
            HomeLibrarySubfilterRow(subfilter) {
                YouTubeLibraryFilterChip(filters.youtube) { filters.youtube = it }
            }
        }
    }
    val displayed = if (activeGroup == all) sections.all
        else sections.groups().first { it.first == activeGroup }.second
    val matches = displayed.filter { preview ->
        val playlist = preview.playlist
        playlist.matchesPickerQuery(query) &&
            (activeGroup != R.string.sync_youtube_playlists_title ||
                matchesYouTubeLibraryFilter(playlist, filters.youtube))
    }
    val matchingIds = remember(matches) { matches.mapTo(HashSet()) { it.playlist.id } }
    val currentMatchingIds by rememberUpdatedState(matchingIds)
    val currentGroup by rememberUpdatedState(activeGroup)
    val matchingEntry: @Composable (PlaylistPreview) -> Unit = { preview ->
        entry(preview, openOnDevice) {
            activeGroup == currentGroup && preview.playlist.id in currentMatchingIds
        }
    }
    val empty = matches.isEmpty()
    val emptyBody = playlistPickerEmptyBody(playlistRead, query, empty)
    if (style == MenuStyle.List) {
        ListMenu.Menu(headerContent = header, bodyHeader = searchAndFilters, emptyBody = emptyBody) {
            PlaylistPickerFeedback(playlistRead, query, empty)
            PlaylistPickerSearchRows(displayed, matchingIds, matchingEntry)
        }
    } else {
        val rowFade = rememberShimmerRows(playlistRead.result == null, matches.size)
        GridMenu.Menu(headerContent = header, bodyHeader = searchAndFilters, emptyBody = emptyBody) {
            playlistPickerGridFeedback(rowFade, playlistRead, query, empty, rowFade.modifier(0))
            itemsIndexed(matches, key = { _, preview -> preview.playlist.id }, contentType = { _, _ -> "playlist" }) { index, preview ->
                val row = rowFade.modifier(index)
                val modifier = if (isGlassMotionAllowed()) row.animateItem(fadeInSpec = null) else row
                Box(modifier, propagateMinConstraints = true) { matchingEntry(preview) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaylistPickerEntry(
    style: MenuStyle,
    preview: PlaylistPreview,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    onClick: () -> Unit,
    trailingContent: @Composable () -> Unit,
) {
    val text = preview.playlist.cleanName()
    val subtitle = preview.menuItemCount()
    if (style == MenuStyle.List) {
        ListMenu.Entry(
            text = text, subtitle = subtitle, icon = { icon() }, onClick = onClick,
            enabled = enabled,
            trailingContent = trailingContent,
        )
    } else {
        GridMenu.Entry(
            text = text, subtitle = subtitle, icon = { icon() }, onClick = onClick,
            enabled = enabled,
            iconHasOwnBackground = true,
            trailingContent = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) { trailingContent() }
            },
        )
    }
}
