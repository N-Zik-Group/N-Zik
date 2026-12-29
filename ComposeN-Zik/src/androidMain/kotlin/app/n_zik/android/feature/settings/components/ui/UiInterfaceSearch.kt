package app.n_zik.android.feature.settings.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.MusicAnimationType

internal data class InterfaceSearchItem(val title: String, val description: String, val matches: Boolean)

internal data class InterfaceSearchLabels(
    val layoutDirection: InterfaceSearchItem,
    val interfaceRoundness: InterfaceSearchItem,
    val thumbnailRoundness: InterfaceSearchItem,
    val artistRoundness: InterfaceSearchItem,
    val playlistIndicator: InterfaceSearchItem,
    val nowPlayingIndicator: InterfaceSearchItem,
    val collapse: InterfaceSearchItem,
    val matchesNavigation: Boolean,
) {
    val visible: Boolean
        get() = collapse.matches || layoutDirection.matches || playlistIndicator.matches || nowPlayingIndicator.matches ||
            interfaceRoundness.matches || thumbnailRoundness.matches || artistRoundness.matches || matchesNavigation
}

@Composable
internal fun interfaceSearchLabels(query: String): InterfaceSearchLabels = InterfaceSearchLabels(
    layoutDirection = interfaceSearchItem(
        query,
        R.string.settings_interface_right_to_left_label,
        R.string.settings_interface_right_to_left_description,
        includeBlank = true,
    ),
    interfaceRoundness = interfaceSearchItem(
        query,
        R.string.settings_interface_corner_radius_label,
        R.string.interface_corner_roundness_description,
    ),
    thumbnailRoundness = interfaceSearchItem(
        query,
        R.string.settings_player_artwork_corner_radius_label,
        R.string.player_artwork_corner_roundness_description,
    ),
    artistRoundness = interfaceSearchItem(
        query,
        R.string.artist_roundness,
        R.string.interface_artist_image_roundness_description,
    ),
    playlistIndicator = interfaceSearchItem(
        query,
        R.string.settings_library_playlist_indicator_label,
        R.string.settings_library_playlist_indicator_description,
    ),
    nowPlayingIndicator = interfaceSearchItem(
        query,
        R.string.settings_library_now_playing_indicator_label,
        R.string.queue_now_playing_indicator_description,
        matchesAlternative = { MusicAnimationType.entries.any { it.text.contains(query, ignoreCase = true) } },
    ),
    collapse = interfaceSearchItem(
        query,
        R.string.settings_navigation_collapse_distance_label,
        R.string.settings_navigation_collapse_distance_description,
        includeBlank = true,
    ),
    matchesNavigation = listOf(
        R.string.settings_interface_hide_status_bar_label,
        R.string.search_display_order,
        R.string.settings_navigation_position_label,
        R.string.settings_navigation_style_label,
        R.string.player_position,
        R.string.settings_menu_style_label,
        R.string.home_tabs_settings,
        R.string.settings_home_default_page_label,
        R.string.settings_navigation_transition_effect_label,
    ).any { stringResource(it).contains(query, ignoreCase = true) },
)

@Composable
private fun interfaceSearchItem(
    query: String,
    titleId: Int,
    descriptionId: Int,
    includeBlank: Boolean = false,
    matchesAlternative: @Composable () -> Boolean = { false },
): InterfaceSearchItem {
    val title = stringResource(titleId)
    val description = stringResource(descriptionId)
    val matches = (includeBlank && query.isBlank()) ||
        title.contains(query, ignoreCase = true) || description.contains(query, ignoreCase = true) ||
        matchesAlternative()
    return InterfaceSearchItem(title, description, matches)
}
