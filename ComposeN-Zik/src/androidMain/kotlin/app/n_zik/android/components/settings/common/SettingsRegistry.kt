package app.n_zik.android.components.settings.common

import app.n_zik.android.components.dialog.settings.PlayerActionBarSettingsDialog
import app.n_zik.android.components.dialog.settings.appearanceToolbarSettingsDialogs
import app.n_zik.android.components.dialog.settings.interfaceToolbarSettingsDialogs

import android.content.Context
import app.n_zik.android.BuildConfig
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.shortcuts.supportsLauncherShortcuts
import app.n_zik.android.R
import app.n_zik.android.utils.contentTranslationChoices
import app.n_zik.android.components.settings.accounts.isYouTubeSyncBuild
import app.n_zik.android.components.settings.appearance.preview.THEME_STORE_CREATOR_TAB
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreCreatorTarget
import app.n_zik.android.components.settings.ui.glassDestinationKeywordResources
import app.n_zik.android.components.settings.ui.isGlassSearchLabelSupported
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.utils.isAtLeastAndroid12

/** Global row for a category, compatibility tab or dedicated route; descriptions feed search. */
data class SettingsPageItem(
    val labelRes: Int,
    val iconRes: Int,
    val descriptionRes: Int,
    val group: Int,
    val tab: Int? = null,
    val route: String? = null,
    val keywordRes: List<Int> = emptyList(),
    val categoryId: String? = null,
)

/** Group card holding the active profile, About and Update. */
const val SETTINGS_GROUP_ABOUT_UPDATE = 1

/** Group card holding the 8 remaining categories (spec layout, card 2). */
const val SETTINGS_GROUP_CATEGORIES = 2

/** Updater destination, kept next to About on Global. */
val SettingsUpdateItem = SettingsPageItem(
    labelRes = R.string.common_action_update,
    iconRes = R.drawable.update,
    descriptionRes = R.string.settings_global_update_description,
    group = SETTINGS_GROUP_ABOUT_UPDATE,
    route = NavRoutes.updater.name,
    keywordRes = listOf(
        R.string.common_action_update,
        R.string.updates_changelog_title,
        R.string.updates_changelog_search_label,
        R.string.updates_action_check,
        R.string.updates_available,
        R.string.updates_automatic_check_title,
        R.string.updates_beta_enabled_label,
    ),
)

internal const val UPDATER_SETTINGS_TARGET_ARGUMENT = "settingsTarget"
internal const val UPDATER_OPEN_OPTIONS_TARGET = "options"
internal const val UPDATER_CHANGELOG_TARGET = "changelog"

internal enum class UpdaterSettingsOption(val routeKey: String, val labelRes: Int) {
    Translation("translation", R.string.common_translation_title),
    AutomaticCheck("automatic-check", R.string.updates_automatic_check_title),
    DownloadCurrentVersion("download-current-version", R.string.updates_action_download_current_version),
    ClearCache("clear-cache", R.string.recovery_clear_cache),
    BetaUpdates("beta-updates", R.string.updates_beta_enabled_label);

    fun labelWithValue(label: String, value: String): String = when (this) {
        DownloadCurrentVersion -> "$label ($value)"
        else -> "$label: $value"
    }
}

internal fun updaterSettingsOptionForQuery(
    context: Context,
    query: String,
    autoUpdate: Boolean = hasAutoUpdate(),
    versionName: String = BuildConfig.VERSION_NAME,
): UpdaterSettingsOption? {
    val title = normalizedSettingsText(context.getString(SettingsUpdateItem.labelRes))
    val normalizedQuery = normalizedSettingsText(query)
    if (normalizedQuery.isEmpty() || normalizedQuery == title) return null
    val optionQuery = normalizedQuery.removePrefix("$title ").removeSuffix(" $title")
    val options = UpdaterSettingsOption.entries.filter {
        when (it) {
            UpdaterSettingsOption.Translation -> true
            UpdaterSettingsOption.BetaUpdates -> autoUpdate && Updater.supportsBetaUpdatePreference(versionName)
            else -> autoUpdate
        }
    }.associateWith { context.getString(it.labelRes) }
    options.entries.firstOrNull { (option, label) ->
        val values = when (option) {
            UpdaterSettingsOption.Translation -> contentTranslationChoices.map { context.getString(it.textId) }
            UpdaterSettingsOption.AutomaticCheck ->
                listOf(R.string.common_state_on, R.string.updates_check_mode_ask, R.string.common_state_off).map(context::getString)
            UpdaterSettingsOption.BetaUpdates ->
                listOf(R.string.common_state_on, R.string.common_state_off).map(context::getString)
            UpdaterSettingsOption.DownloadCurrentVersion -> listOf(versionName)
            else -> emptyList()
        }
        normalizedSettingsText(label) == optionQuery ||
            values.any { value -> normalizedSettingsText(option.labelWithValue(label, value)) == optionQuery } ||
            (option == UpdaterSettingsOption.Translation && values.any { value ->
                val normalizedLabel = normalizedSettingsText(label)
                val queryValue = optionQuery.removePrefix(normalizedLabel).trimStart(' ', ':')
                queryValue != optionQuery && queryValue.isNotEmpty() &&
                    normalizedSettingsText(value).startsWith(queryValue)
            })
    }?.let { return it.key }
    val automaticCheck = UpdaterSettingsOption.AutomaticCheck
    val automaticLabel = options[automaticCheck]?.let(::normalizedSettingsText)
    if (automaticLabel != null && listOf(R.string.common_state_on, R.string.updates_check_mode_ask, R.string.common_state_off).any { state ->
            val value = normalizedSettingsText(context.getString(state))
            val qualifier = optionQuery.removePrefix("$value ").removeSuffix(" $value")
            optionQuery == value || (qualifier != optionQuery && automaticLabel.contains(qualifier))
        }) return automaticCheck
    return options.entries.singleOrNull { normalizedSettingsText(it.value).contains(optionQuery) }?.key
}

internal fun SettingsPageItem.isUpdaterSettingsItem(): Boolean =
    route?.substringBefore('?') == NavRoutes.updater.name

internal fun SettingsPageItem.hasPrioritySearchMatch(context: Context, normalizedQuery: String): Boolean =
    normalizedSettingsText(context.getString(labelRes)) == normalizedQuery &&
        !(isUpdaterSettingsItem() && labelRes == UpdaterSettingsOption.ClearCache.labelRes)

/** Dedicated Glass destination in the same Global group as Theme and Interface. */
val SettingsGlassItem = SettingsPageItem(
    labelRes = R.string.glass_effect_title,
    iconRes = R.drawable.droplet,
    descriptionRes = R.string.glass_effect_summary,
    group = 3,
    route = SETTINGS_GLASS_ROUTE,
    keywordRes = listOf(
        R.string.glass_effect_title, R.string.glass_effect_summary, R.string.glass_effect_enabled_title,
        R.string.glass_effect_tint_source, R.string.glass_effect_material,
        R.string.glass_effect_custom_color, R.string.glass_effect_frost_strength,
        R.string.glass_effect_group_material, R.string.glass_effect_group_color, R.string.glass_effect_group_edges,
        R.string.glass_effect_group_readability, R.string.glass_effect_dialog_dimming, R.string.glass_effect_menu_dimming,
        R.string.glass_effect_group_where, R.string.glass_effect_quality_fastest, R.string.glass_effect_quality_balanced,
        R.string.glass_effect_quality_high, R.string.glass_effect_color_vibrancy, R.string.glass_effect_frost, R.string.glass_effect_tint,
        R.string.glass_effect_tint_strength, R.string.glass_effect_film, R.string.glass_effect_active_tab_indicator,
        R.string.glass_effect_rim, R.string.glass_effect_refraction_depth, R.string.glass_effect_refraction_amount,
        R.string.glass_effect_dispersion, R.string.glass_effect_depth_enabled, R.string.glass_effect_where_bottom_bar,
        R.string.glass_effect_where_mini_player, R.string.glass_effect_where_header, R.string.glass_effect_where_menus,
    ) + glassDestinationKeywordResources(),
)

val SettingsThemeStoreItem = SettingsPageItem(
    R.string.theme_store_title,
    R.drawable.color_palette,
    R.string.theme_store_preview_description,
    group = 3,
    route = SETTINGS_THEME_STORE_ROUTE,
)

internal val SettingsThemeStoreCreatorItem = SettingsPageItem(
    labelRes = R.string.theme_store_creator,
    iconRes = R.drawable.person,
    descriptionRes = R.string.theme_store_publish_description,
    group = SettingsThemeStoreItem.group,
    route = "${NavRoutes.themeStore.name}?tab=$THEME_STORE_CREATOR_TAB",
    keywordRes = listOf(
        R.string.theme_store_creator_profile,
        R.string.theme_store_edit_creator,
        R.string.theme_store_creator_identity,
        R.string.theme_store_creator_publish,
        R.string.theme_store_creator_publish_theme,
        R.string.theme_store_creator_edit_theme,
        R.string.theme_store_creator_submissions,
        R.string.theme_store_group_publishing_access,
        R.string.theme_store_group_theme_publication,
        R.string.theme_store_group_review_status,
        R.string.theme_store_group_local_editing,
        R.string.theme_store_creator_my_themes,
        R.string.theme_store_local_themes,
        R.string.theme_store_create_local,
        R.string.theme_store_edit_local,
    ),
)

val SettingsCategories: List<SettingsPageItem> = listOf(
    SettingsPageItem(R.string.settings_general_title, R.drawable.ic_launcher_monochrome, R.string.settings_general_page_description, SETTINGS_GROUP_CATEGORIES, tab = 0),
    SettingsPageItem(R.string.settings_interface_page_title, R.drawable.ui, R.string.settings_interface_page_description, SETTINGS_GROUP_CATEGORIES, tab = 1),
    SettingsPageItem(R.string.player_appearance, R.drawable.color_palette, R.string.settings_player_appearance_page_description, SETTINGS_GROUP_CATEGORIES, tab = 2),
    SettingsPageItem(R.string.settings_recommendations_title, R.drawable.sparkles, R.string.recommendations_description, SETTINGS_GROUP_CATEGORIES, tab = 3),
    SettingsPageItem(R.string.settings_data_title, R.drawable.server, R.string.settings_data_page_description, SETTINGS_GROUP_CATEGORIES, tab = 4),
    SettingsPageItem(R.string.settings_accounts_title, R.drawable.person, R.string.settings_accounts_page_description, SETTINGS_GROUP_CATEGORIES, tab = 5),
    SettingsPageItem(R.string.settings_network_title, R.drawable.network, R.string.network_settings_description, SETTINGS_GROUP_CATEGORIES, tab = 6),
    SettingsPageItem(R.string.settings_miscellaneous_title, R.drawable.equalizer, R.string.settings_miscellaneous_page_description, SETTINGS_GROUP_CATEGORIES, tab = 7),
    SettingsPageItem(R.string.about_title, R.drawable.information, R.string.settings_about_page_description, SETTINGS_GROUP_ABOUT_UPDATE, tab = 8),
)

/** Titleless Global card; grouping remains registry data. */
data class SettingsPageGroup(
    val group: Int,
)

val SettingsPageGroups: List<SettingsPageGroup> = (1..7).map(::SettingsPageGroup)

/** Legacy About tab destination. */
val SettingsAboutItem = SettingsCategories.first { it.tab == 8 }

/** Global order starts with Profiles, About and Update. Glass follows the Interface destinations. */
val SettingsPageItems: List<SettingsPageItem> = OrganizedSettingsCategories.map { category ->
    SettingsPageItem(category.labelRes, category.iconRes, category.descriptionRes, category.group, categoryId = category.id)
}.flatMap { item ->
    when (item.categoryId) {
        "about" -> listOf(item, SettingsUpdateItem)
        "interface" -> listOf(item, SettingsThemeStoreItem, SettingsGlassItem)
        else -> listOf(item)
    }
}

internal fun SettingsPageItem.isThemeStoreCreatorPage(): Boolean =
    route?.startsWith("${NavRoutes.themeStore.name}?tab=$THEME_STORE_CREATOR_TAB") == true

private val settingsSearchDestinations = SettingsPageItems.filter { it.route != null } + SettingsThemeStoreCreatorItem

/** Searchable card with its legacy tab, focus target and keyword resources. */
data class SettingsCardRegistryEntry(
    val tab: Int,
    val titleRes: Int,
    val iconRes: Int,
    val focusId: String = "",
    val keywordRes: List<Int> = emptyList(),
    @androidx.annotation.StringRes val groupTitleRes: Int? = null,
)

val SettingsCards: List<SettingsCardRegistryEntry> = listOf(
    // Tab 0 - General
    SettingsCardRegistryEntry(0, R.string.settings_languages_title, R.drawable.globe, groupTitleRes = R.string.settings_group_app_language,
        keywordRes = listOf(R.string.settings_languages_title, R.string.settings_app_language_label)),
    SettingsCardRegistryEntry(0, R.string.common_playback_section_title, R.drawable.play_forward,
        keywordRes = listOf(
            R.string.settings_playback_resume_on_connection_label, R.string.settings_playback_resume_on_connection_description, R.string.settings_playback_skip_on_error_label, R.string.settings_playback_skip_on_error_description, R.string.player_pause_on_volume_zero, R.string.settings_playback_pause_at_zero_volume_description, R.string.settings_playback_pause_on_headphone_disconnect_label,
            R.string.common_playback_section_title, R.string.settings_playback_previous_restart_threshold_label, R.string.settings_playback_previous_restart_threshold_description,
            R.string.settings_playback_duration_limit_label, R.string.common_option_disabled,
            R.string.settings_playback_duration_limit_description,
            R.string.settings_playback_pause_between_songs_label, R.string.settings_playback_pause_between_songs_description,
        )),
    SettingsCardRegistryEntry(0, R.string.player_controls, R.drawable.player_control, groupTitleRes = R.string.settings_group_playback_controls,
        keywordRes = listOf(
            R.string.player_controls, R.string.player_keep_minimized,
            R.string.settings_player_start_minimized_description,
            R.string.player_collapsed_disable_swiping_down,
            R.string.settings_player_prevent_collapsed_dismissal_description,
        )),
    SettingsCardRegistryEntry(0, R.string.settings_queue_management_title, R.drawable.playlist,
        keywordRes = listOf(
            R.string.settings_group_queue_restore, R.string.settings_group_queue_filling, R.string.settings_group_queue_limits,
            R.string.settings_player_persistent_queue_label, R.string.settings_player_persistent_queue_description, R.string.settings_playback_resume_on_start_label, R.string.settings_playback_resume_on_start_description, R.string.player_auto_load_songs_in_queue, R.string.player_auto_load_songs_in_queue_description,
            R.string.settings_queue_management_title, R.string.settings_player_queue_size_limit_label, R.string.common_limit_unlimited_label,
            R.string.queue_discover_title, R.string.queue_discover_description,
        )),
    SettingsCardRegistryEntry(0, R.string.settings_app_behavior_title, R.drawable.settings, groupTitleRes = R.string.settings_group_app_navigation_behavior,
        keywordRes = listOf(
            R.string.settings_app_behavior_title,
            R.string.settings_player_stop_on_task_removal_label, R.string.settings_player_stop_on_task_removal_description,
        )),
    SettingsCardRegistryEntry(0, R.string.audio_effects, R.drawable.sound_effect,
        keywordRes = listOf(
            R.string.settings_group_focus_and_silence, R.string.settings_group_audio_levels, R.string.settings_group_sound_effects,
            R.string.audio_effects, R.string.settings_audio_skip_silence_label, R.string.settings_audio_skip_silence_description,
            R.string.settings_audio_minimum_silence_duration_label, R.string.settings_audio_minimum_silence_duration_description,
            R.string.settings_audio_loudness_normalization_label, R.string.settings_audio_loudness_normalization_description,
            R.string.settings_loudness_base_gain, R.string.settings_target_gain_loudness_info,
            R.string.settings_audio_bass_boost, R.string.settings_bass_boost_level,
            R.string.settings_audio_reverb,
            R.string.settings_audio_reverb_info_apply_a_depth_effect_to_the_audio,
            R.string.settings_audio_focus, R.string.settings_audio_focus_info,
            R.string.settings_audio_equalizer_label, R.string.settings_audio_equalizer_description,
        )),
    SettingsCardRegistryEntry(0, R.string.settings_gestures_title, R.drawable.gesture, groupTitleRes = R.string.settings_group_gesture_shortcuts,
        keywordRes = listOf(R.string.settings_gestures_title, R.string.settings_gestures_volume_keys_skip_label, R.string.settings_gestures_volume_keys_skip_description)),
    SettingsCardRegistryEntry(0, R.string.settings_picture_in_picture_title, R.drawable.video, groupTitleRes = R.string.settings_group_floating_video, focusId = "pip",
        keywordRes = listOf(
            R.string.settings_picture_in_picture_title, R.string.settings_enable_pip, R.string.settings_pip_module,
            R.string.settings_picture_in_picture_artwork_module_label,
        ) + if (isAtLeastAndroid12) {
            listOf(R.string.settings_enable_pip_auto, R.string.settings_picture_in_picture_android_12_auto_description)
        } else emptyList()),
    SettingsCardRegistryEntry(0, R.string.settings_launcher_shortcuts_title, R.drawable.shortcut_rescue, groupTitleRes = R.string.settings_group_home_screen_shortcuts,
        keywordRes = listOf(R.string.settings_launcher_shortcuts_title)),
    SettingsCardRegistryEntry(0, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 1 - UI
    SettingsCardRegistryEntry(1, R.string.settings_interface_title, R.drawable.ui,
        keywordRes = listOf(
            R.string.common_navigation_section_title, R.string.home_title, R.string.search_title,
            R.string.settings_interface_group_display, R.string.settings_interface_group_indicators,
            R.string.settings_interface_hide_status_bar_label, R.string.settings_interface_corner_radius_label,
            R.string.settings_player_artwork_corner_radius_label, R.string.artist_roundness,
            R.string.settings_interface_right_to_left_label, R.string.settings_interface_right_to_left_description,
            R.string.search_display_order, R.string.settings_navigation_position_label,
            R.string.settings_library_playlist_indicator_label, R.string.settings_library_playlist_indicator_description,
            R.string.settings_library_now_playing_indicator_label, R.string.queue_now_playing_indicator_description,
            R.string.settings_navigation_style_label, R.string.player_position, R.string.settings_menu_style_label,
            R.string.home_tabs_settings, R.string.settings_home_default_page_label,
            R.string.settings_navigation_transition_effect_label,
        )),
    SettingsCardRegistryEntry(1, R.string.settings_dock_title, R.drawable.ellipsis_horizontal, groupTitleRes = R.string.settings_group_dock_layout,
        keywordRes = listOf(R.string.settings_dock_expanded_tab_order_label, R.string.settings_dock_expanded_tab_order_description)),
    SettingsCardRegistryEntry(1, R.string.common_color_source_theme, R.drawable.color_palette, groupTitleRes = R.string.settings_group_palette_selection,
        keywordRes = listOf(R.string.common_color_source_theme, R.string.settings_theme_mode_label)),
    SettingsCardRegistryEntry(1, R.string.settings_use_font_type, R.drawable.text, groupTitleRes = R.string.settings_group_app_typography,
        keywordRes = listOf(R.string.settings_use_font_type, R.string.settings_font_use_system_label, R.string.settings_font_include_padding_label)),
    SettingsCardRegistryEntry(1, R.string.settings_swipe_actions_title, R.drawable.arrow_forward, groupTitleRes = R.string.settings_group_list_swipes,
        keywordRes = listOf(R.string.settings_swipe_actions_title)),
    SettingsCardRegistryEntry(1, R.string.home_tabs_settings, R.drawable.library, groupTitleRes = R.string.settings_group_home_navigation,
        keywordRes = listOf(
            R.string.home_tabs_settings, R.string.recommendations_title, R.string.library_songs_title, R.string.library_artists_title,
            R.string.library_albums_title, R.string.library_playlists_title,
        )),
    SettingsCardRegistryEntry(1, R.string.settings_navigation_menu_title, R.drawable.burger, groupTitleRes = R.string.settings_group_menu_entries, focusId = "burger",
        keywordRes = listOf(R.string.settings_navigation_menu_title, R.string.settings_navigation_menu_customization_description)),
    SettingsCardRegistryEntry(1, R.string.settings_library_toolbar_title, R.drawable.sort_grid,
        keywordRes = listOf(R.string.settings_library_toolbar_title, R.string.library_songs_title, R.string.library_artists_title, R.string.library_albums_title, R.string.library_playlists_title) +
            interfaceToolbarSettingsDialogs.map { it.label }),
    SettingsCardRegistryEntry(1, R.string.library_sort_menu, R.drawable.arrow_up, groupTitleRes = R.string.settings_group_sort_defaults,
        keywordRes = listOf(
            R.string.library_sort_menu, R.string.library_songs_title, R.string.library_artists_title, R.string.library_albums_title,
            R.string.library_playlists_title, R.string.library_history_title,
        )),
    SettingsCardRegistryEntry(1, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 2 - Appearance
    SettingsCardRegistryEntry(2, R.string.player_presets_and_layout, R.drawable.images_sharp, groupTitleRes = R.string.settings_group_player_layout,
        keywordRes = listOf(
            R.string.player_presets_and_layout,
            R.string.player_type, R.string.settings_player_queue_style_label, R.string.settings_player_artwork_style_label, R.string.settings_player_header_style_label,
            R.string.settings_player_header_album_artist_description, R.string.settings_player_header_icons_visible_label, R.string.settings_player_controls_style_label,
            )),
    SettingsCardRegistryEntry(2, R.string.settings_player_artwork_section_title, R.drawable.album,
        keywordRes = listOf(
            R.string.settings_group_artwork_layout, R.string.settings_group_artwork_motion,
            R.string.settings_player_artwork_section_title, R.string.settings_player_artwork_visible_label,
            R.string.player_artwork_hidden_swipe_animation, R.string.settings_transition_slide_vertical, R.string.settings_transition_fade,
            R.string.settings_transition_scale, R.string.settings_player_artwork_carousel_label, R.string.player_artwork_transition_circular, R.string.settings_player_artwork_fading_edge_label,
            R.string.settings_player_expanded_artwork_size_label, R.string.settings_player_artwork_shrink_when_paused_label,
            R.string.settings_player_artwork_animation_enabled_label,
            R.string.settings_player_artwork_animation_style_label, R.string.player_thumbnail_size,
            R.string.settings_player_background_blur_disabled_without_lyrics_label,
            R.string.player_artwork_technical_info_title, R.string.player_artwork_hold_to_speed_up_title,
            R.string.player_artwork_hold_to_speed_up_rate_title,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_player_background_section_title, R.drawable.color_palette, groupTitleRes = R.string.settings_group_background_style,
        keywordRes = listOf(
            R.string.settings_player_background_section_title, R.string.settings_player_background_colors_label, R.string.settings_player_gradient_style_label,
            R.string.settings_player_bottom_black_gradient_label, R.string.player_artwork_rotation, R.string.settings_player_action_bar_gradient_label,
            R.string.settings_player_text_outline_label, R.string.settings_player_m3e_motion_sensitivity_label,
            R.string.settings_player_m3e_always_show_shapes_label,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_player_timeline_controls_section_title, R.drawable.horizontal_straight_line,
        keywordRes = listOf(
            R.string.settings_group_timeline, R.string.player_controls, R.string.settings_group_miniplayer,
            R.string.settings_player_timeline_controls_section_title, R.string.settings_player_timeline_size_label,
            R.string.player_swap_controls_with_timeline, R.string.settings_player_timeline_label, R.string.settings_player_timeline_transparent_label,
            R.string.settings_player_play_button_label, R.string.settings_player_button_zoom_out_animation_label,
            R.string.settings_player_queue_duration_visible_label, R.string.settings_player_remaining_duration_visible_label, R.string.settings_player_seek_time_buttons_label,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_section_player_action_bar_title, R.drawable.ellipsis_vertical,
        keywordRes = listOf(
            R.string.settings_group_action_customization, R.string.settings_group_action_appearance, R.string.settings_group_queue_preview,
            R.string.settings_section_player_action_bar_title, R.string.settings_player_action_bar_transparent_background_label,
            R.string.settings_player_sparse_bottom_action_spacing_label, R.string.player_sparse_bottom_action_spacing_description,
            R.string.settings_player_action_bar_width_label, R.string.player_action_bar_width_description,
            R.string.settings_player_action_bar_width_follow_timeline,
            R.string.settings_player_queue_tap_to_open_label, R.string.settings_player_queue_swipe_up_label,
            R.string.settings_player_queue_remember_scroll_label, R.string.settings_player_queue_remember_scroll_description,
            R.string.settings_player_next_queue_visible_label, R.string.settings_player_queue_visible_count_label,
            R.string.settings_player_album_cover_visible_label,
            R.string.settings_player_action_bar_discover_visible_label,
            R.string.settings_player_action_bar_download_visible_label, R.string.settings_player_action_bar_playlist_add_visible_label,
            R.string.settings_player_action_bar_loop_visible_label, R.string.settings_player_action_bar_shuffle_visible_label,
            R.string.settings_action_bar_show_lyrics_button, R.string.settings_player_expanded_label,
            R.string.settings_player_action_bar_sleep_timer_visible_label, R.string.settings_player_action_bar_equalizer_visible_label,
            R.string.settings_player_action_bar_open_queue_label,
            R.string.settings_player_action_bar_radio_visible_label, R.string.settings_player_action_bar_menu_visible_label,
            R.string.settings_toolbar_player_action_bar_configure, R.string.settings_toolbar_player_action_bar_description,
            R.string.player_position_top_label, R.string.player_position_bottom_label,
            R.string.settings_player_opening_mode_label, R.string.settings_player_opening_mode_description,
            R.string.settings_player_opening_mode_remember_last, R.string.player_audio_mode, R.string.player_video_mode,
            R.string.settings_lyrics_top_spacing_label, R.string.player_top_spacing_description,
        ) + PlayerActionBarSettingsDialog.searchOptions().map { it.labelRes } +
            appearanceToolbarSettingsDialogs.flatMap { dialog -> listOf(dialog.label) + dialog.searchOptions().map { it.labelRes } }),
    SettingsCardRegistryEntry(2, R.string.player_behavior_and_visuals, R.drawable.equalizer,
        keywordRes = listOf(
            R.string.settings_group_player_gestures, R.string.settings_group_text_and_visualizer,
            R.string.player_behavior_and_visuals, R.string.settings_player_disable_text_marquee_label,
            R.string.settings_player_disable_text_marquee_description, R.string.player_rotating_buttons,
            R.string.player_enable_rotation_buttons,
            R.string.settings_player_background_progress_label,
            R.string.visualizer_title, R.string.settings_visualizer_remember_state_label, R.string.settings_visualizer_remember_state_description,
            R.string.visualizer_microphone_permission_message,
        )),
    SettingsCardRegistryEntry(2, R.string.lyrics_title, R.drawable.song_lyrics,
        keywordRes = listOf(
            R.string.settings_group_lyrics_interaction, R.string.settings_group_lyrics_appearance,
            R.string.settings_player_tap_artwork_toggle_lyrics_label, R.string.settings_lyrics_seek_on_line_press_label, R.string.lyrics_color,
            R.string.settings_lyrics_remember_state_label, R.string.settings_lyrics_match_player_background_label,
            R.string.player_enable_lyrics_popup_message,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_section_fullscreen_lyrics_title, R.drawable.resize, groupTitleRes = R.string.settings_group_fullscreen_elements,
        keywordRes = listOf(
            R.string.settings_section_fullscreen_lyrics_title, R.string.settings_player_queue_duration_visible_label,
            R.string.settings_lyrics_title_artist_visible_label, R.string.settings_player_timeline_label, R.string.settings_lyrics_controls_visible_label, R.string.lyrics_fullscreen_technical_info_title,
            R.string.settings_lyrics_action_bar_visible_label, R.string.settings_lyrics_next_queue_visible_label,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_section_notification_player_title, R.drawable.notification1, groupTitleRes = R.string.settings_group_notification_controls,
        keywordRes = listOf(
            R.string.settings_section_notification_player_title, R.string.player_notification_first_action,
            R.string.player_notification_second_action,
        )),
    SettingsCardRegistryEntry(2, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 3 - AI Recommendations
    SettingsCardRegistryEntry(3, R.string.settings_section_quick_picks_visibility_title, R.drawable.settings, groupTitleRes = R.string.settings_group_recommendation_sources,
        keywordRes = listOf(
            R.string.settings_recommendations_quick_picks_enabled_label, R.string.recommendations_page_enabled_description,
        )),
    SettingsCardRegistryEntry(3, R.string.recommendations_title, R.drawable.star_brilliant, groupTitleRes = R.string.settings_group_quick_picks_content,
        keywordRes = listOf(
            R.string.recommendations_title, R.string.recommendations_content, R.string.recommendations_for_you_title,
            R.string.recommendations_charts_title, R.string.album_related_title, R.string.artist_similar_title,
            R.string.recommendations_followed_artists_new_albums_title, R.string.recommendations_new_albums_title, R.string.recommendations_playlists_title,
            R.string.recommendations_moods_and_genres_title, R.string.settings_recommendations_song_count_description,
        )),
    SettingsCardRegistryEntry(3, R.string.rewind_settings_title, R.drawable.sparkles, focusId = "rewind",
        keywordRes = listOf(
            R.string.settings_group_rewind_summaries, R.string.settings_group_rewind_playlist_creation, R.string.settings_group_rewind_alerts,
            R.string.rewind_settings_title, R.string.modules_open, R.string.rewind_settings_monthly,
            R.string.rewind_settings_yearly, R.string.rewind_settings_global, R.string.rewind_background_music_title,
            R.string.rewind_settings_playlists_monthly, R.string.rewind_settings_playlists_yearly,
            R.string.rewind_settings_monthly_notification,
            R.string.rewind_settings_playlists_monthly_notification, R.string.rewind_settings_yearly_notification,
            R.string.rewind_settings_playlists_yearly_notification,
        )),
    SettingsCardRegistryEntry(3, R.string.settings_section_smart_recommendations_title, R.drawable.smart_shuffle, groupTitleRes = R.string.settings_group_suggestion_strategy,
        keywordRes = listOf(R.string.settings_section_smart_recommendations_title, R.string.recommendations_number)),
    SettingsCardRegistryEntry(3, R.string.settings_section_quick_picks_refresh_title, R.drawable.server, groupTitleRes = R.string.settings_group_recommendation_data,
        keywordRes = listOf(R.string.recommendations_action_reset_quick_picks)),
    SettingsCardRegistryEntry(3, R.string.statistics_title, R.drawable.trending, groupTitleRes = R.string.settings_group_listening_insights, focusId = "statistics",
        keywordRes = listOf(R.string.statistics_title, R.string.statistics_max_number_of_items, R.string.statistics_playback_duration_label)),
    SettingsCardRegistryEntry(3, R.string.playlist_top, R.drawable.featured_playlist, groupTitleRes = R.string.settings_group_playlist_rankings,
        keywordRes = listOf(R.string.playlist_top, R.string.statistics_max_number_of_items, R.string.recommendations_personal_top_title)),
    SettingsCardRegistryEntry(3, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 4 - Data
    SettingsCardRegistryEntry(4, R.string.settings_section_backup_and_restore_title, R.drawable.backup, groupTitleRes = R.string.settings_group_backup_operations,
        keywordRes = listOf(
            R.string.settings_section_backup_and_restore_title, R.string.backup_action_export, R.string.backup_action_import,
        )),
    SettingsCardRegistryEntry(4, R.string.storage_breakdown_title, R.drawable.folder, groupTitleRes = R.string.settings_group_device_storage,
        keywordRes = listOf(
            R.string.storage_breakdown_nzik_total, R.string.storage_cleanup_profile_title,
            R.string.storage_breakdown_cached_images, R.string.storage_breakdown_streamed_audio,
            R.string.storage_breakdown_downloaded_audio, R.string.storage_breakdown_waveforms,
            R.string.storage_breakdown_subtitle,
            R.string.storage_cleanup_diagnostic_logs, R.string.storage_cleanup_clear_temporary_files,
            R.string.storage_cleanup_clear_network_cache, R.string.storage_breakdown_network,
            R.string.storage_cleanup_all, R.string.storage_cleanup_picker_title,
            R.string.storage_cleanup_select_caches, R.string.storage_cleanup_select_everything,
            R.string.storage_cleanup_option_theme_catalog, R.string.storage_cleanup_option_fetched_lyrics,
            R.string.backup_auto_enabled_title,
            R.string.storage_image_quality_title, R.string.storage_image_quality_original,
            R.string.storage_image_quality_optimized,
            R.string.storage_cache_settings_title, R.string.settings_cache_image_size_limit_label,
            R.string.settings_cache_action_set_custom_size, R.string.settings_cache_song_size_limit_label, R.string.settings_downloads_storage_limit_label,
            R.string.settings_cache_location_label,
        )),
    SettingsCardRegistryEntry(4, R.string.library_history_title, R.drawable.history, focusId = "history",
        keywordRes = listOf(
            R.string.settings_history_group_listening, R.string.search_saved_history_title,
            R.string.library_history_title, R.string.modules_open, R.string.search_history_pause_label,
            R.string.player_pause_listen_history, R.string.search_history_action_clear,
            R.string.settings_history_action_clear_listening, R.string.search_history_pages, R.string.search_history_pages_description,
            R.string.recommendations_minimum_playback_duration_label, R.string.player_minimum_listening_time_description,
        )),
    SettingsCardRegistryEntry(4, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 5 - Accounts
    SettingsCardRegistryEntry(5, R.string.profile_face, R.drawable.person, focusId = "profiles",
        keywordRes = listOf(
            R.string.settings_group_profile_name, R.string.settings_group_avatar,
            R.string.profile_face, R.string.profile_face_description, R.string.profile_display_name_preview_label,
            R.string.modules_open, R.string.profile_open_desc, R.string.profile_name_source,
            R.string.profile_avatar_source, R.string.profile_local_name, R.string.profile_photo,
        )),
    SettingsCardRegistryEntry(5, R.string.settings_youtube_music_title, R.drawable.ytmusic, groupTitleRes = R.string.settings_group_youtube_connection,
        keywordRes = listOf(
            R.string.settings_youtube_music_title, R.string.settings_youtube_login_enabled_label, R.string.settings_youtube_authenticated_browsing_label,
            R.string.settings_youtube_authenticated_search_label,
            R.string.account_youtube_change_account, R.string.account_youtube_change_account_description,
        )),
    SettingsCardRegistryEntry(5, R.string.sync_data_with_ytm_account, R.drawable.sync, groupTitleRes = R.string.settings_group_sync_content,
        keywordRes = listOf(
            R.string.sync_data_with_ytm_account, R.string.sync_status_detail, R.string.sync_now,
            R.string.sync_direction, R.string.sync_cooldown, R.string.sync_show_details,
            R.string.sync_background_guard,
            R.string.settings_youtube_library_sync_content_description,
            R.string.account_youtube_sync_build_required, R.string.account_youtube_sync_browse_required,
        )),
    SettingsCardRegistryEntry(5, R.string.sync_imported_playlists_automatic_title, R.drawable.playlist, groupTitleRes = R.string.settings_group_background_sync,
        keywordRes = listOf(R.string.sync_imported_playlists_automatic_title, R.string.sync_channels, R.string.sync_albums, R.string.sync_likes)),
    SettingsCardRegistryEntry(5, R.string.sync_import_from_youtube, R.drawable.download, groupTitleRes = R.string.settings_group_youtube_to_library,
        keywordRes = listOf(
            R.string.sync_import_from_youtube, R.string.sync_import_history,
            R.string.sync_import_library_songs, R.string.sync_import_uploaded_songs,
            R.string.sync_import_uploaded_albums, R.string.sync_import_episodes,
        )),
    SettingsCardRegistryEntry(5, R.string.sync_push_to_youtube, R.drawable.arrow_up, groupTitleRes = R.string.settings_group_library_to_youtube,
        keywordRes = listOf(
            R.string.sync_push_to_youtube, R.string.sync_push_history, R.string.sync_push_song_like,
            R.string.sync_push_album_bookmark, R.string.sync_push_artist_follow,
            R.string.sync_push_playlist, R.string.sync_push_episode,
        )),
    SettingsCardRegistryEntry(5, R.string.settings_lastfm_title, R.drawable.logo_lastfm,
        keywordRes = listOf(
            R.string.settings_group_service_connection, R.string.settings_group_scrobbling,
            R.string.settings_lastfm_title, R.string.lastfm_enable_scrobbling, R.string.lastfm_now_playing,
            R.string.lastfm_scrobble, R.string.lastfm_min_track_duration,
            R.string.lastfm_scrobble_threshold, R.string.lastfm_max_scrobble_delay,
        )),
    SettingsCardRegistryEntry(5, R.string.settings_discord_title, R.drawable.logo_discord,
        keywordRes = listOf(
            R.string.settings_group_service_connection, R.string.settings_group_presence, R.string.discord_preview_title,
            R.string.discord_advanced_group_identity, R.string.discord_advanced_group_lines, R.string.discord_advanced_group_images,
            R.string.discord_advanced_group_progress, R.string.discord_advanced_group_buttons, R.string.discord_advanced_group_connection,
            R.string.settings_discord_title, R.string.updates_build_beta_label, R.string.discord_enable_rich_presence,
            R.string.discord_advanced_mode, R.string.discord_activity_type, R.string.discord_advanced_name,
            R.string.discord_advanced_details, R.string.discord_advanced_state, R.string.discord_advanced_pause,
            R.string.discord_advanced_image_text, R.string.discord_advanced_logo_text,
            R.string.discord_advanced_button1, R.string.discord_advanced_button2,
            R.string.discord_advanced_show_artwork, R.string.discord_advanced_show_timestamps,
            R.string.discord_advanced_idle_close,
        )),
    SettingsCardRegistryEntry(5, R.string.listen_together_title, R.drawable.people, focusId = "listentogether",
        keywordRes = listOf(
            R.string.listen_together_title, R.string.listen_together_server_url, R.string.listen_together_username,
            R.string.listen_together_auto_approval_joins, R.string.listen_together_auto_approval_suggestions,
            R.string.listen_together_sync_volume, R.string.listen_together_history,
            R.string.listen_together_view_logs, R.string.listen_together_blocked_users,
        )),
    SettingsCardRegistryEntry(5, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    SettingsCardRegistryEntry(5, R.string.common_brand_github, R.drawable.github_icon, groupTitleRes = R.string.settings_group_service_connection,
        keywordRes = listOf(
            R.string.github_account_login,
            R.string.github_account_logout,
            R.string.github_account_description,
            R.string.github_app_installation,
            R.string.github_app_installation_description,
            R.string.github_account_background_checks,
            R.string.github_account_background_checks_description,
        )),
    // Tab 6 - Network
    SettingsCardRegistryEntry(6, R.string.settings_network_quality_title, R.drawable.headphones, groupTitleRes = R.string.settings_group_streaming_quality,
        keywordRes = listOf(
            R.string.settings_network_quality_title, R.string.audio_quality_format, R.string.settings_network_image_quality_label,
            R.string.network_status, R.string.network_current_stream_audio_quality_description,
            R.string.network_current_artwork_quality_description,
        )),
    SettingsCardRegistryEntry(6, R.string.settings_download_quality, R.drawable.audio_quality, groupTitleRes = R.string.settings_group_file_quality,
        keywordRes = listOf(
            R.string.downloads_quality_format, R.string.downloads_action_refresh_quality,
            R.string.network_status, R.string.network_current_download_audio_quality_description,
        )),
    SettingsCardRegistryEntry(6, R.string.network_settings, R.drawable.wifi, groupTitleRes = R.string.settings_group_network_connection,
        keywordRes = listOf(R.string.network_settings, R.string.settings_network_data_saver_label, R.string.settings_network_data_saver_description)),
    SettingsCardRegistryEntry(6, R.string.settings_network_offline_mode_label, R.drawable.airplane, groupTitleRes = R.string.settings_group_offline_availability, focusId = "offline",
        keywordRes = listOf(R.string.settings_network_offline_mode_label, R.string.settings_network_offline_mode_description)),
    SettingsCardRegistryEntry(6, R.string.bridge_server, R.drawable.devices, groupTitleRes = R.string.settings_group_computer_connection, focusId = "pcserver",
        keywordRes = listOf(R.string.bridge_server, R.string.bridge_server_description)),
    SettingsCardRegistryEntry(6, R.string.downloads_title, R.drawable.download, groupTitleRes = R.string.settings_group_download_behavior,
        keywordRes = listOf(
            R.string.downloads_title, R.string.settings_enable_autodownload_song,
            R.string.settings_enable_autodownload_song_when_liked,
            R.string.settings_enable_autodownload_song_when_album_bookmarked,
            R.string.settings_enable_autodownload_song_when_playlist_bookmarked,
            R.string.settings_downloads_on_playlist_bookmark_description,
        )),
    SettingsCardRegistryEntry(6, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Tab 7 - Other
    SettingsCardRegistryEntry(7, R.string.settings_section_service_lifetime_title, R.drawable.battery, groupTitleRes = R.string.settings_group_background_service,
        keywordRes = listOf(R.string.settings_section_service_lifetime_title, R.string.settings_service_keep_screen_on_label, R.string.settings_service_keep_screen_on_description, R.string.settings_service_ignore_battery_optimizations_label)),
    SettingsCardRegistryEntry(7, R.string.settings_section_proxy_title, R.drawable.link, groupTitleRes = R.string.settings_group_proxy_connection,
        keywordRes = listOf(
            R.string.settings_section_proxy_title, R.string.settings_proxy_enabled_label, R.string.settings_proxy_mode_label, R.string.settings_proxy_host_label,
            R.string.settings_proxy_port_label,
        )),
    SettingsCardRegistryEntry(7, R.string.parental_control, R.drawable.parental_control, groupTitleRes = R.string.settings_group_content_restrictions,
        keywordRes = listOf(R.string.parental_control, R.string.settings_parental_age_restriction_description)),
    SettingsCardRegistryEntry(7, R.string.modules_title, R.drawable.extension, groupTitleRes = R.string.settings_group_optional_components, focusId = "extensions",
        keywordRes = listOf(R.string.modules_title, R.string.modules_ffmpeg, R.string.modules_ffmpeg_description)),
    SettingsCardRegistryEntry(7, R.string.maintenance_title, R.drawable.shield_checkmark, focusId = "maintenance",
        keywordRes = listOf(
            R.string.maintenance_title, R.string.settings_group_maintenance_tools, R.string.maintenance_live_subsystems,
            R.string.maintenance_open, R.string.maintenance_debug_logging_title,
            R.string.settings_logging_error_file_description, R.string.logs_action_export,
            R.string.logs_export_debug_description,
        )),
    SettingsCardRegistryEntry(7, R.string.recovery_center, R.drawable.shortcut_rescue, groupTitleRes = R.string.settings_group_recovery_tools, focusId = "rescue",
        keywordRes = listOf(R.string.recovery_center, R.string.recovery_center_description)),
    SettingsCardRegistryEntry(7, R.string.settings_reset, R.drawable.refresh, groupTitleRes = R.string.settings_group_restore_defaults,
        keywordRes = listOf(R.string.settings_reset, R.string.settings_restore_default_settings)),
    // Privacy has its own content source; legacy tabs remain unchanged.
    SettingsCardRegistryEntry(9, R.string.privacy_screen_protection, R.drawable.shield_checkmark, groupTitleRes = R.string.settings_group_screen_captures),
    SettingsCardRegistryEntry(9, R.string.permissions_usage_journal, R.drawable.history, groupTitleRes = R.string.settings_group_permission_activity),
    // Tab 8 - About
    SettingsCardRegistryEntry(8, R.string.about_title, R.drawable.information),
    SettingsCardRegistryEntry(8, R.string.settings_section_troubleshooting_title, R.drawable.bugs, groupTitleRes = R.string.settings_group_support_links,
        keywordRes = listOf(
            R.string.settings_section_troubleshooting_title, R.string.about_action_view_source,
            R.string.about_action_report_issue,
            R.string.about_action_request_feature,
        )),
    SettingsCardRegistryEntry(8, R.string.settings_section_contributors_title, R.drawable.people, groupTitleRes = R.string.settings_group_project_credits,
        keywordRes = listOf(R.string.settings_section_contributors_title, R.string.about_credits_title, R.string.about_credits_open)),
).filterNot { it.titleRes == R.string.settings_launcher_shortcuts_title && !supportsLauncherShortcuts }

private val youtubeSyncDetailCards = setOf(
    R.string.sync_imported_playlists_automatic_title,
    R.string.sync_import_from_youtube,
    R.string.sync_push_to_youtube,
)
private const val YouTubeSyncMasterId = "accounts.sync_data_with_ytm_account.sync_data_with_ytm_account"

internal fun SettingsEntryTarget.requiresYouTubeSyncBuild(): Boolean =
    cardTitleRes in youtubeSyncDetailCards ||
        (cardTitleRes == R.string.sync_data_with_ytm_account && id != YouTubeSyncMasterId)

internal fun SettingsCardRegistryEntry.requiresYouTubeSyncBuild(): Boolean = titleRes in youtubeSyncDetailCards

internal val YouTubeSyncMasterKeywords = listOf(
    R.string.settings_youtube_library_sync_content_description,
    R.string.account_youtube_sync_build_required,
    R.string.account_youtube_sync_browse_required,
)

/**
 * Global settings search at the card level: normalized substring matches on the
 * card title and its keywords. Blank query returns no card results (the global
 * page then shows the 9 categories instead).
 */
fun searchSettingsCards(context: Context, query: String): List<SettingsCardRegistryEntry> =
    searchSettingsCards(context, query, isYouTubeSyncBuild())

internal fun searchSettingsCards(
    context: Context,
    query: String,
    youtubeSyncSupported: Boolean,
): List<SettingsCardRegistryEntry> {
    val needle = normalizedSettingsText(query)
    if (needle.isEmpty()) return emptyList()
    val entryMatches = searchSettingsEntries(context, query, youtubeSyncSupported).map { it.tab to it.cardTitleRes }.toSet()
    return OrganizedSettingsCards.filter { card ->
        (card.tab to card.titleRes) in entryMatches || card.matchesSearch(context, needle, youtubeSyncSupported)
    }
}

/**
 * Per-tab in-page search at the card level: returns the `titleRes` of every card
 * in the tab. Blank query returns all of them; otherwise the same case-insensitive
 * match on title, group and keywords as [searchSettingsCards].
 */
fun visibleCardTitleRes(context: Context, tab: Int, query: String): Set<Int> {
    val cards = SettingsCards.filter { it.tab == tab }
    if (query.isBlank()) return cards.mapTo(HashSet(cards.size)) { it.titleRes }
    return searchSettingsCards(context, query).filter { it.tab == tab }.mapTo(HashSet()) { it.titleRes }
}

/** Searches dedicated Global destinations; categories have their own search results. */
fun searchSettingsPageItems(context: Context, query: String): List<SettingsPageItem> {
    val needle = normalizedSettingsText(query)
    if (needle.isEmpty()) return emptyList()
    val queryTerms = needle.split(' ').sortedByDescending(String::length)
    val storeTitle = normalizedSettingsText(context.getString(SettingsThemeStoreItem.labelRes))
    return settingsSearchDestinations.mapNotNull { item ->
        if (item == SettingsUpdateItem) {
            val updateTitle = normalizedSettingsText(context.getString(item.labelRes))
            val updaterQuery = needle.removePrefix("$updateTitle ").removeSuffix(" $updateTitle")
            val changelogLabel = normalizedSettingsText(context.getString(R.string.updates_changelog_search_label))
            val releaseNotesHeading = normalizedSettingsText(context.getString(R.string.updates_changelog_title, ""))
            if (updaterQuery.isNotEmpty() &&
                (changelogLabel.contains(updaterQuery) || releaseNotesHeading.contains(updaterQuery))
            ) {
                return@mapNotNull item.copy(
                    labelRes = R.string.updates_changelog_search_label,
                    route = "${item.route}?$UPDATER_SETTINGS_TARGET_ARGUMENT=$UPDATER_CHANGELOG_TARGET",
                )
            }
            val option = updaterSettingsOptionForQuery(context, needle)
            if (option != null) {
                return@mapNotNull item.copy(
                    labelRes = option.labelRes,
                    route = "${item.route}?$UPDATER_SETTINGS_TARGET_ARGUMENT=${option.routeKey}",
                )
            }
        }
        if (item == SettingsThemeStoreCreatorItem) {
            if (needle == storeTitle) return@mapNotNull null
            val creatorTitle = normalizedSettingsText(context.getString(item.labelRes))
            if (needle == creatorTitle) return@mapNotNull item
            val creatorQuery = needle.removePrefix("$storeTitle ").removeSuffix(" $storeTitle")
            if (creatorQuery == creatorTitle) return@mapNotNull item
            val exact = ThemeStoreCreatorTarget.entries.firstNotNullOfOrNull { target ->
                target.labels.firstOrNull { normalizedSettingsText(context.getString(it)) == creatorQuery }
                    ?.let { target to it }
            }
            val specific = exact ?: ThemeStoreCreatorTarget.entries.filter { target ->
                target.labels.any { normalizedSettingsText(context.getString(it)).contains(creatorQuery) }
            }.singleOrNull()?.let { target -> target to target.labels.first() }
            if (specific != null) {
                val (target, label) = specific
                return@mapNotNull item.copy(labelRes = label, route = "${item.route}&target=${target.routeKey}")
            }
            if (queryTerms.size > 1 && ("$storeTitle $creatorTitle".contains(needle) || "$creatorTitle $storeTitle".contains(needle))) {
                return@mapNotNull item
            }
        }
        (listOf(item.labelRes, item.descriptionRes) + item.keywordRes).any { resource ->
            if (item == SettingsUpdateItem && !hasAutoUpdate() &&
                resource != item.labelRes && resource != R.string.updates_changelog_title &&
                resource != R.string.updates_changelog_search_label
            ) return@any false
            if (resource == R.string.updates_beta_enabled_label &&
                (!hasAutoUpdate() || !Updater.supportsBetaUpdatePreference(BuildConfig.VERSION_NAME))) return@any false
            val text = normalizedSettingsText(context.getString(resource))
            val matches = text.contains(needle) ||
                matchesSettingsTerms(text.split(' ').toSet(), queryTerms) ||
                (item == SettingsThemeStoreCreatorItem && queryTerms.size > 1 && queryTerms.all(text::contains))
            matches && (item != SettingsGlassItem || isGlassSearchLabelSupported(context, resource))
        }.takeIf { it }?.let { item }
    }
}
