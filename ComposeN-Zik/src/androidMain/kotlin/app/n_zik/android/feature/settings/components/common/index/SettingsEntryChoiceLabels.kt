package app.n_zik.android.feature.settings.components.common.index

import java.net.Proxy
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.core.formatting.minutesLabel
import app.n_zik.android.core.formatting.secondsLabel
import app.n_zik.android.core.media.options.PresetsReverb
import app.n_zik.android.data.settings.options.CoilDiskCacheMaxSize
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerMinTimeForEvent
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.options.LocalRecommendationsNumber
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.options.CarouselSize
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.IconLikeType
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.theme.options.MusicAnimationType
import app.n_zik.android.design.theme.options.ShakeSensitivityTheme
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.feature.bridge.screen.BridgeAutoStopTarget
import app.n_zik.android.feature.bridge.screen.bridgeAutoStopValueLabel
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.options.MaxStatisticsItems
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.options.SongsNumber
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherServers
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.options.NotificationButtons
import app.n_zik.android.feature.player.options.PauseBetweenSongs
import app.n_zik.android.feature.player.options.PipModule
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.feature.settings.components.accounts.discord.DiscordButtonField
import app.n_zik.android.feature.settings.components.common.controls.VideoQualityTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitleLanguageTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitleSizeTarget
import app.n_zik.android.feature.settings.components.common.controls.animatedGradientLabel
import app.n_zik.android.feature.settings.components.common.controls.playerBackgroundColorLabel
import app.n_zik.android.feature.settings.components.common.controls.videoQualityOptions
import app.n_zik.android.feature.settings.components.common.controls.videoSubtitleSizes
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupCustomIntervalValueOptions
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupIntervalLabels
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupIntervalUnitLabels
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupMonthlyDayOptions
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupRetentionOptions
import app.n_zik.android.feature.settings.components.data.backup.AutoBackupScheduleHours
import app.n_zik.android.feature.settings.components.data.backup.autoBackupScheduleHourLabel
import app.n_zik.android.feature.settings.components.other.proxyModeLabel
import app.n_zik.android.integration.bridge.server.AutoStopSettings

/** Finite selector labels keyed by exact navigation target; never reads saved preference values. */
internal fun settingsEntryChoiceLabels(
    resolveString: (Int) -> String,
    locale: Locale,
    resolvePlural: (Int, Int) -> String,
): Map<String, List<String>> {

    val bridgeAutoStopValues = AutoStopSettings.OPTIONS.map { bridgeAutoStopValueLabel(it, resolveString, locale) }
    // Arbitrary text, custom numbers, credentials, folders and runtime-loaded lists are excluded.
    return mapOf(
        DiscordButtonField.FirstLabel.targetId to
            resolveString.labels(R.string.discord_presence_button_get_nzik),
        DiscordButtonField.SecondLabel.targetId to
            resolveString.labels(R.string.discord_presence_button_listen_ytmusic),
        "general.languages.app_language" to Languages.entries.map { resolveString(it.textId) },
        "general.picture_in_picture.settings_pip_module" to PipModule.entries.map { resolveString(it.textId) },
        "general.queue_management.now_playing_indicator" to MusicAnimationType.entries.map { resolveString(it.textId) },
        "ui.user_interface.navigation_bar_position" to NavigationBarPosition.entries.map { resolveString(it.textId) },
        "ui.user_interface.navigation_bar_type" to NavigationBarType.entries.map { resolveString(it.textId) },
        "ui.user_interface.player_position" to PlayerPosition.entries.map { resolveString(it.textId) },
        "ui.user_interface.menu_style" to MenuStyle.entries.map { resolveString(it.textId) },
        "ui.user_interface.transition_effect" to TransitionEffect.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.queue_and_local_playlists_left_swipe" to QueueSwipeAction.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.queue_and_local_playlists_right_swipe" to QueueSwipeAction.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.playlist_left_swipe" to PlaylistSwipeAction.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.playlist_right_swipe" to PlaylistSwipeAction.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.album_left_swipe" to AlbumSwipeAction.entries.map { resolveString(it.textId) },
        "ui.swipe_to_action.album_right_swipe" to AlbumSwipeAction.entries.map { resolveString(it.textId) },
        "ui.theme.theme" to ColorPaletteName.entries.map { resolveString(it.textId) },
        "ui.theme.theme_mode" to ColorPaletteMode.entries.map { resolveString(it.textId) },
        VideoQualityTarget to videoQualityOptions.map { if (it == 0) resolveString(R.string.audio_quality_automatic) else "${it}p" },
        VideoSubtitleLanguageTarget to Languages.entries.map {
            resolveString(if (it == Languages.System) R.string.video_subtitle_auto else it.textId)
        },
        VideoSubtitleSizeTarget to videoSubtitleSizes.map { "$it sp" },
        PlayerOpeningModeSettingsTarget to PlayerOpeningMode.entries.map { resolveString(it.textId) },
        PlayerActionBarWidthSettingsTarget to PlayerActionBarWidth.entries.map { resolveString(it.textId) } +
            resolveString(R.string.settings_player_action_bar_width_follow_timeline),
        "appearance.player_behavior_and_visuals.player_swipe_sensitivity" to
            PlayerSwipeSensitivity.entries.map { resolveString(it.textId) },
        "appearance.player_behavior_and_visuals.background_progress_bar" to BackgroundProgress.entries.map { resolveString(it.textId) },
        "appearance.colors_and_background.background_colors" to PlayerBackgroundColors.entries.map { playerBackgroundColorLabel(it, resolveString) },
        "appearance.colors_and_background.gradienttype" to AnimatedGradient.entries.map { animatedGradientLabel(it, resolveString) },
        "appearance.colors_and_background.shake_sensitivity_theme" to ShakeSensitivityTheme.entries.map { resolveString(it.textId) },
        "appearance.cover_and_thumbnail.carouselsize" to CarouselSize.entries.map { resolveString(it.textId) },
        "appearance.cover_and_thumbnail.cover_thumbnail_animation_type" to ThumbnailCoverType.entries.map { resolveString(it.textId) },
        "appearance.notification_player.notificationPlayerFirstIcon" to NotificationButtons.entries.map { resolveString(it.textId) },
        "appearance.notification_player.notificationPlayerSecondIcon" to NotificationButtons.entries.map { resolveString(it.textId) },
        "appearance.player_presets_and_layout.playertype" to PlayerType.entries.map { resolveString(it.textId) },
        "appearance.player_presets_and_layout.queuetype" to QueueType.entries.map { resolveString(it.textId) },
        "appearance.player_presets_and_layout.thumbnailtype" to ThumbnailType.entries.map { resolveString(it.textId) },
        "appearance.player_presets_and_layout.pinfo_type" to PlayerInfoType.entries.map { resolveString(it.textId) },
        "appearance.player_presets_and_layout.pcontrols_type" to PlayerControlsType.entries.map { resolveString(it.textId) },
        "appearance.timeline_and_controls.timelinesize" to PlayerTimelineSize.entries.map { resolveString(it.textId) },
        "appearance.timeline_and_controls.timeline" to PlayerTimelineType.entries.map { resolveString(it.textId) },
        "appearance.timeline_and_controls.player_controls_colors" to PlayerControlsColors.entries.map { resolveString(it.textId) },
        "appearance.timeline_and_controls.play_button" to PlayerPlayButtonType.entries.map { resolveString(it.textId) },
        "appearance.timeline_and_controls.icon_like_button" to IconLikeType.entries.map { resolveString(it.textId) },
        "data.cache.set_cache_location" to ExoPlayerCacheLocation.entries.map { resolveString(it.textId) },
        "ai.quick_picks.shortcuts" to resolveString.labels(R.string.home_shortcuts_auto, R.string.home_shortcuts_manual, R.string.home_shortcuts_mixed),
        "ai.quick_picks.tips" to PlayEventsType.entries.map { resolveString(it.textId) },
        "general.audio_effects.settings_audio_reverb" to PresetsReverb.entries.map { resolveString(it.textRes) },
        "ui.settings_use_font_type.settings_use_font_type" to FontType.entries.map { it.name },
        "appearance.player_behavior_and_visuals.songs_number_to_show" to SongsNumber.entries.map { it.name },
        "general.playback.min_listening_time" to ExoPlayerMinTimeForEvent.entries.map { secondsLabel(it.asSeconds, locale) },
        "other.proxy.proxy_mode" to Proxy.Type.values().map { proxyModeLabel(it, resolveString) },
        "other.proxy.settings_region_override" to resolveString.labels(R.string.network_proxy_region_auto),
        "embedded.listen_together.listen_together_server_url" to
            ListenTogetherServers.servers.flatMap { server ->
                val location = resolveString(server.locationRes)
                listOf(server.name, location, "${server.name} - $location")
            },
        "accounts.sync_data_with_ytm_account.sync_direction" to SyncDirection.entries.map { resolveString(it.stringResource) },
        "network.quality.audio_quality_format" to
            resolveString.labels(R.string.audio_quality_automatic, R.string.audio_quality_format_high, R.string.audio_quality_format_low),
        "embedded.network.download_quality_format" to
            resolveString.labels(R.string.audio_quality_automatic, R.string.audio_quality_format_high, R.string.audio_quality_format_low),
        "network.quality.image_quality_format" to
            resolveString.labels(R.string.audio_quality_automatic, R.string.audio_quality_format_high, R.string.audio_quality_format_medium, R.string.audio_quality_format_low),
        "ui.user_interface.search_display_order" to
            resolveString.labels(R.string.search_display_order_suggestions_first, R.string.search_display_order_saved_searches_first),
        "appearance.player_behavior_and_visuals.visualizer_white_color_option" to
            resolveString.labels(R.string.common_color_white, R.string.common_color_source_theme, R.string.common_color_source_artwork, R.string.common_color_custom),
        "appearance.txt_lyrics.lyricscolor" to
            resolveString.labels(R.string.common_color_white, R.string.common_color_source_theme, R.string.common_color_source_artwork, R.string.common_color_custom),
        "appearance.cover_and_thumbnail.swipe_Animation_No_Thumbnail" to
            resolveString.labels(R.string.settings_transition_slide_vertical, R.string.settings_transition_fade, R.string.settings_transition_scale, R.string.settings_player_artwork_carousel_label, R.string.player_artwork_transition_circular),
        "general.playback.exclude_disliked_songs" to resolveString.labels(R.string.common_state_on, R.string.common_state_off),
        "general.playback.exclude_disliked_artists" to resolveString.labels(R.string.common_state_on, R.string.common_state_off),
        "general.playback.exclude_disliked_albums" to resolveString.labels(R.string.common_state_on, R.string.common_state_off),
        "accounts.social_discord.discord_activity_type" to
            resolveString.labels(R.string.discord_activity_listening, R.string.discord_activity_playing, R.string.discord_activity_watching, R.string.discord_activity_competing),
        "embedded.profile.face_name_source" to
            resolveString.labels(R.string.profile_name_source_local, R.string.profile_display_name_source_youtube, R.string.profile_identity_source_discord, R.string.profile_identity_source_lastfm),
        "embedded.profile.face_avatar_source" to
            resolveString.labels(R.string.profile_name_source_local, R.string.profile_display_name_source_youtube, R.string.profile_identity_source_discord, R.string.profile_identity_source_lastfm),
        "general.playback.pause_between_songs" to PauseBetweenSongs.entries.map { secondsLabel(it.name.toInt(), locale) },
        "general.playback.exclude_songs_with_duration_limit" to
            DurationInMinutes.entries.map {
                if (it == DurationInMinutes.Disabled) resolveString(R.string.common_option_disabled)
                else minutesLabel(it.asMinutes, locale)
            },
        "general.playback.crossfade_duration" to listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20).map { secondsLabel(it, locale) },
        "general.queue_management.max_songs_in_queue" to
            MaxSongs.entries.map { if (it == MaxSongs.Unlimited) resolveString(R.string.common_limit_unlimited_label) else it.name },
        "general.queue_management.max_songs_in_queue_android_auto" to
            MaxSongs.entries.map { if (it == MaxSongs.Unlimited) resolveString(R.string.common_limit_unlimited_label) else it.name },
        "embedded.auto_backup.auto_backup_max_backups" to AutoBackupRetentionOptions.map {
            if (it == -1) resolveString(R.string.common_limit_unlimited_label) else it.toString()
        },
        "embedded.auto_backup.auto_backup_interval" to AutoBackupIntervalLabels.values.map(resolveString),
        "embedded.auto_backup.auto_backup_custom_interval_value" to AutoBackupCustomIntervalValueOptions.map(Int::toString),
        "embedded.auto_backup.auto_backup_custom_interval_unit" to AutoBackupIntervalUnitLabels.values.map(resolveString),
        "embedded.auto_backup.auto_backup_schedule_day_of_month" to AutoBackupMonthlyDayOptions.map(Int::toString),
        "embedded.auto_backup.auto_backup_schedule_time" to AutoBackupScheduleHours.map(::autoBackupScheduleHourLabel),
        "embedded.auto_backup.auto_backup_schedule_day_of_week" to DayOfWeek.values().map {
            it.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        },
        "data.cache.image_cache_max_size" to CoilDiskCacheMaxSize.entries.map { resolveString.cacheLabel(it.name) },
        "data.cache.artwork_quality" to listOf(R.string.storage_image_quality_original, R.string.storage_image_quality_optimized).map(resolveString),
        "data.cache.song_cache_max_size" to ExoPlayerDiskCacheMaxSize.entries.map { resolveString.cacheLabel(it.name) },
        "data.cache.song_download_max_size" to ExoPlayerDiskDownloadCacheMaxSize.entries.map { resolveString.cacheLabel(it.name) },
        "ai.statistics.statistics_max_number_of_items" to MaxStatisticsItems.entries.map { resolveString.itemCountLabel(it.name) },
        "ai.playlist_top.statistics_max_number_of_items" to MaxTopPlaylistItems.entries.map { resolveString.itemCountLabel(it.name) },
        "ai.smart_recommendations.smart_recommendations_number" to
            RecommendationsNumber.entries.map { if (it == RecommendationsNumber.Adaptive) resolveString(R.string.recommendations_adaptive) else it.name },
        "ai.quick_picks.quick_selection_type" to
            LocalRecommendationsNumber.entries.map { resolvePlural(R.plurals.recommendations_quick_picks_song_count, it.value) },
    ) + BridgeAutoStopTarget.entries.associate { it.id to bridgeAutoStopValues }
}

private fun ((Int) -> String).labels(vararg ids: Int) = ids.map(this)

private fun ((Int) -> String).cacheLabel(name: String): String = when (name) {
    "Custom" -> invoke(R.string.common_option_custom)
    "Disabled" -> invoke(R.string.common_action_turn_off)
    "Unlimited" -> invoke(R.string.common_limit_unlimited_label)
    else -> name
}

private fun ((Int) -> String).itemCountLabel(name: String): String = when (name) {
    "Custom" -> invoke(R.string.statistics_items_limit_custom)
    "Unlimited" -> invoke(R.string.statistics_items_limit_unlimited)
    else -> name
}
