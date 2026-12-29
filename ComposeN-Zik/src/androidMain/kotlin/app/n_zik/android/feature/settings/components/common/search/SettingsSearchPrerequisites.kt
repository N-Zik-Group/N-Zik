package app.n_zik.android.feature.settings.components.common.search

import java.net.Proxy
import android.content.Context
import android.content.SharedPreferences
import app.n_zik.android.R
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showNextSongsInPlayerKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.sync.isYouTubeSyncBuild
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.settings.components.accounts.discord.discordSettingsSearchFallback
import app.n_zik.android.feature.settings.components.accounts.github.githubSettingsSearchFallback
import app.n_zik.android.feature.settings.components.accounts.lastfm.lastFmSettingsSearchFallback
import app.n_zik.android.feature.settings.components.appearance.cards.appearanceBehaviorSearchFallback
import app.n_zik.android.feature.settings.components.common.index.RewindMasterSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.RewindNotificationSectionTarget
import app.n_zik.android.integration.discord.settings.discordAdvancedShowDetailsKey
import app.n_zik.android.integration.youtubelogin.isUsableYouTubeSession

private val rewindNotificationPrerequisites = mapOf(
    "embedded.rewind.rw_settings_monthly_notification" to "embedded.rewind.rw_settings_monthly",
    "embedded.rewind.rw_settings_yearly_notification" to "embedded.rewind.rw_settings_yearly",
    "embedded.rewind.rw_settings_playlists_monthly_notification" to "embedded.rewind.rw_settings_playlists_monthly",
    "embedded.rewind.rw_settings_playlists_yearly_notification" to "embedded.rewind.rw_settings_playlists_yearly",
)

private val rewindNotificationParentLabels = mapOf(
    DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED to R.string.rewind_settings_monthly,
    DataStoreUtils.KEY_REWIND_YEARLY_ENABLED to R.string.rewind_settings_yearly,
    DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED to R.string.rewind_settings_playlists_monthly,
    DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED to R.string.rewind_settings_playlists_yearly,
)

internal fun unavailableRewindNotificationParents(
    target: String,
    isEnabled: (String) -> Boolean,
): List<Int> =
    if ((target == RewindNotificationSectionTarget || target == "embedded.rewind.section.alerts") &&
        isEnabled(DataStoreUtils.KEY_REWIND_ENABLED) &&
        rewindNotificationParentLabels.keys.none(isEnabled)
    ) rewindNotificationParentLabels.values.toList() else emptyList()

internal const val LyricsOnCoverSettingsTarget = "appearance.txt_lyrics.show_lyrics_thumbnail"
internal const val LyricsBackgroundSettingsTarget = "appearance.txt_lyrics.show_background_in_lyrics"
internal const val ShowCoverSettingsTarget = "appearance.cover_and_thumbnail.show_thumbnail"
private const val CoverAnimationEnabledTarget = "appearance.cover_and_thumbnail.show_cover_thumbnail_animation"
private const val CoverAnimationStyleTarget = "appearance.cover_and_thumbnail.cover_thumbnail_animation_type"
internal const val BackgroundSettingsTarget = "appearance.colors_and_background.background_colors"
private const val GradientSettingsTarget = "appearance.colors_and_background.gradienttype"
private const val PlayerTypeSettingsTarget = "appearance.player_presets_and_layout.playertype"
internal val expandedArtworkTargets = setOf(
    "appearance.cover_and_thumbnail.carousel",
    "appearance.cover_and_thumbnail.carouselsize",
)
internal const val ThemeSettingsTarget = "ui.theme.theme"
private const val SwipeActionsSettingsTarget = "ui.swipe_to_action.swipe_to_action"
private const val VisualizerSettingsTarget = "appearance.player_behavior_and_visuals.visualizer"
private const val VisualizerColorSourceTarget = "appearance.player_behavior_and_visuals.visualizer_white_color_option"
private const val VisualizerArtworkTarget = "appearance.player_behavior_and_visuals.showvisthumbnail"
private const val ProxyModeSettingsTarget = "other.proxy.proxy_mode"
private const val AutoBackupEnabledTarget = "embedded.auto_backup.enabled"
private const val AutoBackupContentTarget = "embedded.auto_backup.auto_backup_target"
private const val AutoBackupIntervalTarget = "embedded.auto_backup.auto_backup_interval"
internal const val LocalMusicEnabledTarget = "other.on_device.enabled"
private const val LocalMusicFolderModeTarget = "other.on_device.folders"
internal const val LocalMusicPermissionTarget = "other.on_device.permission"
private const val FullscreenLyricsActionBarTarget = "appearance.full_screen_lyrics_components.actionbar"
private const val PlayerQueuePreviewTarget = "appearance.player_behavior_and_visuals.show_next_songs_in_player"
private const val YouTubeLoginTarget = "accounts.youtube_music.enable_youtube_music_login"
internal const val YouTubeBrowseTarget = "accounts.youtube_music.login_for_browse"
internal const val YouTubeSearchTarget = "embedded.youtube.use_account_for_searches"
internal const val YouTubeSyncMasterTarget = "accounts.sync_data_with_ytm_account.sync_data_with_ytm_account"

internal data class SearchPrerequisite(
    val target: String,
    val choices: List<Int> = emptyList(),
    val labelRes: Int? = null,
    val literalChoices: List<String> = emptyList(),
)

internal fun settingsSearchPrerequisite(
    target: String,
    preferences: SharedPreferences,
    hasTarget: (String) -> Boolean,
    isLocalMusicEnabled: () -> Boolean,
): SearchPrerequisite? {
    return basicPrerequisite(target, hasTarget)
        ?: playerControlsPrerequisite(target, preferences, hasTarget)
        ?: playerAppearancePrerequisite(target, hasTarget)
        ?: themePrerequisite(target, preferences)
        ?: playerTypePrerequisite(target, preferences)
        ?: coverPrerequisite(target, preferences, hasTarget)
        ?: backgroundPrerequisite(target)
        ?: localMusicPrerequisite(target, hasTarget, isLocalMusicEnabled)
        ?: autoBackupPrerequisite(target, hasTarget)
}

private val requiredEnabledSettingTargets = mapOf(
    "general.app_behavior.resume_playback_on_start" to "general.app_behavior.persistent_queue",
    "general.playback.crossfade_duration" to "general.playback.crossfade",
    "general.playback.crossfade_gapless" to "general.playback.crossfade",
    "general.audio_effects.minimum_silence_length" to "general.audio_effects.skip_silence",
    "general.audio_effects.settings_loudness_base_gain" to "general.audio_effects.loudness_normalization",
    "general.audio_effects.loudness_boost_level" to "general.audio_effects.loudness_normalization",
    "general.audio_effects.settings_bass_boost_level" to "general.audio_effects.settings_audio_bass_boost",
    "general.picture_in_picture.settings_pip_module" to "general.picture_in_picture.settings_enable_pip",
    "general.picture_in_picture.settings_enable_pip_auto" to "general.picture_in_picture.settings_enable_pip",
    "general.picture_in_picture.open" to "general.picture_in_picture.settings_enable_pip",
    "appearance.player_behavior_and_visuals.songs_number_to_show" to "appearance.player_behavior_and_visuals.show_next_songs_in_player",
    "appearance.player_behavior_and_visuals.showalbumcover" to "appearance.player_behavior_and_visuals.show_next_songs_in_player",
    "appearance.player_behavior_and_visuals.save_visualizer_state" to VisualizerSettingsTarget,
    VisualizerColorSourceTarget to VisualizerSettingsTarget,
    "appearance.player_behavior_and_visuals.visualizer_line_thickness" to VisualizerSettingsTarget,
    VisualizerArtworkTarget to VisualizerSettingsTarget,
    "appearance.player_behavior_and_visuals.show_visualizer_buttons" to VisualizerSettingsTarget,
    "appearance.player_behavior_and_visuals.visualizer_cover_dimming_opacity" to "appearance.player_behavior_and_visuals.black_background_for_visualizer",
    "appearance.txt_lyrics.cover_dimming_opacity" to "appearance.txt_lyrics.cover_dimming_enabled",
    "appearance.cover_and_thumbnail.hold_to_speed_up_rate" to "appearance.cover_and_thumbnail.hold_to_speed_up",
    "appearance.full_screen_lyrics_components.show_total_time_of_queue" to "appearance.colors_and_background.show_total_time_of_queue",
    "other.proxy.proxy_mode" to "other.proxy.enable_proxy",
    "other.proxy.proxy_host" to "other.proxy.enable_proxy",
    "other.proxy.proxy_port" to "other.proxy.enable_proxy",
    "other.proxy.settings_proxy_username" to "other.proxy.enable_proxy",
    "other.proxy.settings_proxy_password" to "other.proxy.enable_proxy",
    "other.proxy.settings_region_override" to "other.proxy.enable_proxy",
)

internal fun playerSettingsSearchFallback(
    target: String,
    prefs: SharedPreferences,
    isLandscape: Boolean,
): String? {
    val playerType = prefs.getEnum(playerTypeKey, PlayerType.Essential)
    val actionButtons = "appearance.player_action_bar.player_action_bar_buttons"
    val layout = PlayerTypeSettingsTarget
    return when (target) {
        "appearance.cover_and_thumbnail.carousel", "appearance.cover_and_thumbnail.carouselsize" ->
            if (isLandscape) null else if (playerType != PlayerType.Modern) layout else actionButtons
        "appearance.cover_and_thumbnail.fadingedge", "appearance.cover_and_thumbnail.thumbnailpause" -> layout
        FullscreenLyricsActionBarTarget, "appearance.full_screen_lyrics_components.miniqueue" -> actionButtons
        else -> null
    }
}

private fun youtubeLoginSearchFallback(target: String, hasTarget: (String) -> Boolean): String? {
    val login = "accounts.youtube_music.account_login"
    val change = "accounts.youtube_music.change_account"
    val prerequisite = when (target) {
        login -> change
        change, "accounts.youtube_music.account_logoff" -> login
        else -> return null
    }
    return prerequisite.takeIf(hasTarget) ?: YouTubeLoginTarget
}

internal fun youtubeAccountSearchPrerequisite(context: Context): SearchPrerequisite? {
    val account = context.encryptedPreferences
    val cookie = account.getString(ytCookieKey, null)
    return when {
        !account.getBoolean(enableYouTubeLoginKey, false) ->
            SearchPrerequisite(YouTubeLoginTarget, listOf(R.string.common_state_on))
        !isUsableYouTubeSession(cookie, context.preferences.getBoolean(ytCookieExpiredKey, false)) -> SearchPrerequisite(
            if (cookie.isNullOrBlank()) "accounts.youtube_music.account_login" else "accounts.youtube_music.change_account",
        )
        else -> null
    }
}

internal fun youtubeSyncSearchPrerequisite(context: Context, needsEnabledSync: Boolean): SearchPrerequisite? {
    if (!isYouTubeSyncBuild()) return null
    youtubeAccountSearchPrerequisite(context)?.let { return it }
    val on = listOf(R.string.common_state_on)
    return when {
        !context.preferences.getBoolean(useLoginForBrowseKey, true) ->
            SearchPrerequisite(YouTubeBrowseTarget, on)
        needsEnabledSync && !context.encryptedPreferences.getBoolean(enableYouTubeSyncKey, false) ->
            SearchPrerequisite(YouTubeSyncMasterTarget, on)
        else -> null
    }
}

internal fun accountSearchPrerequisite(
    context: Context,
    target: String,
    hasTarget: (String) -> Boolean,
): SearchPrerequisite? {
    val prerequisite = youtubeLoginSearchFallback(target, hasTarget)
        ?: discordSettingsSearchFallback(target, hasTarget) {
            context.encryptedPreferences.getBoolean(discordAdvancedShowDetailsKey, true)
        }
        ?: lastFmSettingsSearchFallback(target, hasTarget)
        ?: githubSettingsSearchFallback(target, hasTarget)
        ?: return null
    val choices = when (prerequisite) {
        YouTubeLoginTarget,
        "accounts.social_discord.discord_enable_rich_presence",
        "accounts.social_discord.discord_advanced_mode",
        "accounts.social_discord.discord_advanced_show_details",
        "accounts.social_discord.discord_advanced_show_state",
        "accounts.social_discord.discord_advanced_show_artwork",
        "accounts.social_discord.discord_advanced_show_small_image",
        "accounts.social_discord.discord_advanced_button1",
        "accounts.social_discord.discord_advanced_button2",
        "embedded.lastfm.lastfm_enable_scrobbling",
        "embedded.lastfm.lastfm_scrobble" -> listOf(R.string.common_state_on)
        "accounts.social_discord.discord_pause_presence" -> listOf(
            if (target.endsWith(".discord_advanced_pause_auto_clear")) R.string.common_state_off else R.string.common_state_on,
        )
        else -> emptyList()
    }
    return SearchPrerequisite(prerequisite, choices)
}

private fun basicPrerequisite(target: String, hasTarget: (String) -> Boolean): SearchPrerequisite? {
    if (hasTarget(ProxyModeSettingsTarget)) {
        val modes = when (target) {
            "other.proxy.proxy_host", "other.proxy.proxy_port" -> listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS)
            "other.proxy.settings_proxy_username", "other.proxy.settings_proxy_password" -> listOf(Proxy.Type.HTTP)
            else -> emptyList()
        }
        if (modes.isNotEmpty()) {
            return SearchPrerequisite(ProxyModeSettingsTarget, literalChoices = modes.map { it.name })
        }
    }
    requiredEnabledSettingTargets[target]?.let {
        return SearchPrerequisite(it, listOf(R.string.common_state_on))
    }
    rewindNotificationPrerequisites[target]?.let { prerequisite ->
        return SearchPrerequisite(
            prerequisite.takeIf(hasTarget) ?: RewindMasterSettingsTarget,
            listOf(R.string.common_state_on),
        )
    }
    return null
}

private fun playerControlsPrerequisite(
    target: String,
    preferences: SharedPreferences,
    hasTarget: (String) -> Boolean,
): SearchPrerequisite? {
    when (target) {
        "embedded.profile.face_photo_remove" -> return SearchPrerequisite("embedded.profile.face_photo")
        "appearance.full_screen_lyrics_components.miniqueue" -> {
            if (!preferences.getBoolean(showNextSongsInPlayerKey, false)) {
                return SearchPrerequisite(PlayerQueuePreviewTarget, listOf(R.string.common_state_on))
            }
            if (hasTarget(FullscreenLyricsActionBarTarget)) {
                return SearchPrerequisite(FullscreenLyricsActionBarTarget, listOf(R.string.common_state_on))
            }
        }
        "appearance.player_presets_and_layout.pinfo_show_icons" -> return SearchPrerequisite(
            "appearance.player_presets_and_layout.pinfo_type", listOf(PlayerInfoType.Modern.textId),
        )
        "appearance.txt_lyrics.color_custom" -> return SearchPrerequisite(
            "appearance.txt_lyrics.lyricscolor", listOf(R.string.common_color_custom),
        )
    }
    return null
}

private fun playerAppearancePrerequisite(
    target: String,
    hasTarget: (String) -> Boolean,
): SearchPrerequisite? {
    when (target) {
        "appearance.player_behavior_and_visuals.color_custom" ->
            return if (hasTarget(VisualizerColorSourceTarget)) {
                SearchPrerequisite(VisualizerColorSourceTarget, listOf(R.string.common_color_custom))
            } else {
                SearchPrerequisite(VisualizerSettingsTarget, listOf(R.string.common_state_on))
            }
        GradientSettingsTarget -> return SearchPrerequisite(
            BackgroundSettingsTarget, listOf(R.string.player_background_animated_gradient_label),
        )
        "appearance.colors_and_background.m3e_always_show_shapes",
        "appearance.colors_and_background.shake_sensitivity_theme" -> return if (hasTarget(GradientSettingsTarget)) {
            SearchPrerequisite(
                GradientSettingsTarget,
                listOf(R.string.player_background_theme_m3e_morphing_label, R.string.player_background_artwork_m3e_morphing_label),
            )
        } else {
            SearchPrerequisite(BackgroundSettingsTarget, listOf(R.string.player_background_animated_gradient_label))
        }
        "appearance.player_behavior_and_visuals.player_swipe_sensitivity" ->
            return appearanceBehaviorSearchFallback(target, hasTarget)?.let {
                SearchPrerequisite(it, listOf(R.string.common_state_off))
            }
        CoverAnimationStyleTarget ->
            if (hasTarget(CoverAnimationEnabledTarget)) {
                return SearchPrerequisite(CoverAnimationEnabledTarget, listOf(R.string.common_state_on))
            }
    }
    return null
}

private fun themePrerequisite(target: String, preferences: SharedPreferences): SearchPrerequisite? {
    if (target == "ui.theme.theme_mode" && preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic).isAlwaysDark) {
        return SearchPrerequisite(ThemeSettingsTarget, listOf(ColorPaletteName.Dynamic.textId, ColorPaletteName.Default.textId))
    }
    if (target == "ui.settings_use_font_type.settings_use_font_type" && preferences.getBoolean(useSystemFontKey, false)) {
        return SearchPrerequisite("ui.settings_use_font_type.use_system_font", listOf(R.string.common_state_off))
    }
    val requiredTheme = when (target) {
        "ui.theme.respect_brightness" -> ColorPaletteName.Dynamic
        "ui.theme.customcolor" -> ColorPaletteName.CustomColor
        else -> null
    }
    if (requiredTheme != null) return SearchPrerequisite(ThemeSettingsTarget, listOf(requiredTheme.textId))
    return null
}

private fun playerTypePrerequisite(
    target: String,
    preferences: SharedPreferences,
): SearchPrerequisite? {
    val requiredPlayerType = when {
        target == "appearance.cover_and_thumbnail.thumbnailpause" -> PlayerType.Essential
        target in expandedArtworkTargets ||
            target == "appearance.cover_and_thumbnail.fadingedge" ||
            target == "appearance.cover_and_thumbnail.swipe_Animation_No_Thumbnail" ||
            target == "appearance.colors_and_background.albumCoverRotation" -> PlayerType.Modern
        else -> null
    }
    if (requiredPlayerType != null && preferences.getEnum(playerTypeKey, PlayerType.Essential) != requiredPlayerType) {
        return SearchPrerequisite(PlayerTypeSettingsTarget, listOf(requiredPlayerType.textId))
    }
    return null
}

private fun coverPrerequisite(
    target: String,
    preferences: SharedPreferences,
    hasTarget: (String) -> Boolean,
): SearchPrerequisite? {
    val requiredCoverVisibility = when (target) {
        "appearance.cover_and_thumbnail.section.motion",
        CoverAnimationEnabledTarget,
        CoverAnimationStyleTarget,
        "appearance.cover_and_thumbnail.player_thumbnail_size" -> R.string.common_state_on
        "appearance.cover_and_thumbnail.carousel",
        "appearance.cover_and_thumbnail.carouselsize",
        "appearance.cover_and_thumbnail.fadingedge",
        "appearance.cover_and_thumbnail.thumbnailpause" ->
            R.string.common_state_on.takeUnless { preferences.getBoolean(showthumbnailKey, true) }
        "appearance.cover_and_thumbnail.noblur",
        "appearance.cover_and_thumbnail.swipe_Animation_No_Thumbnail" -> R.string.common_state_off
        else -> null
    }
    if (requiredCoverVisibility != null) {
        val showCoverAvailable = hasTarget(ShowCoverSettingsTarget) ||
            preferences.getEnum(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient) == PlayerBackgroundColors.BlurredCoverColor
        return if (showCoverAvailable) {
            SearchPrerequisite(ShowCoverSettingsTarget, listOf(requiredCoverVisibility))
        } else {
            SearchPrerequisite(BackgroundSettingsTarget, listOf(R.string.player_background_artwork_blurred_label))
        }
    }
    return null
}

private fun backgroundPrerequisite(target: String): SearchPrerequisite? {
    if (target in setOf(
            ShowCoverSettingsTarget,
            "appearance.colors_and_background.rotating_cover_title",
            "appearance.colors_and_background.albumCoverRotation",
            "appearance.colors_and_background.bottomgradient",
        )
    ) {
        return SearchPrerequisite(BackgroundSettingsTarget, listOf(R.string.player_background_artwork_blurred_label))
    }
    if (target == "appearance.colors_and_background.blackgradient") {
        return SearchPrerequisite(
            BackgroundSettingsTarget,
            listOf(R.string.player_background_artwork_gradient_label, R.string.player_background_theme_gradient_label),
        )
    }
    if (target.startsWith("ui.swipe_to_action.") && target != SwipeActionsSettingsTarget) {
        return SearchPrerequisite(SwipeActionsSettingsTarget, listOf(R.string.common_state_on))
    }
    return null
}

private fun localMusicPrerequisite(
    target: String,
    hasTarget: (String) -> Boolean,
    isLocalMusicEnabled: () -> Boolean,
): SearchPrerequisite? {
    if (target.startsWith("other.on_device.") &&
        target !in setOf("other.on_device.section", LocalMusicEnabledTarget, LocalMusicPermissionTarget)
    ) {
        if (!isLocalMusicEnabled()) return SearchPrerequisite(LocalMusicEnabledTarget, listOf(R.string.common_state_on))
        if (hasTarget(LocalMusicPermissionTarget)) {
            return SearchPrerequisite(LocalMusicPermissionTarget, labelRes = R.string.permissions_label_media_audio)
        }
        if (target == "other.on_device.folder_that_will_show_when_you_open_on_device_page" &&
            hasTarget(LocalMusicFolderModeTarget)
        ) {
            return SearchPrerequisite(LocalMusicFolderModeTarget, listOf(R.string.common_state_on))
        }
    }
    return null
}

private fun autoBackupPrerequisite(
    target: String,
    hasTarget: (String) -> Boolean,
): SearchPrerequisite? {
    if (!target.startsWith("embedded.auto_backup.") || target == AutoBackupEnabledTarget) return null
    val prerequisite = when (target.substringAfterLast('.')) {
        "include_youtube_credentials", "include_discord_credentials", "include_lastfm_credentials",
        "include_github_credentials", "include_proxy_credentials" ->
            SearchPrerequisite(AutoBackupContentTarget, listOf(R.string.settings_title))
        "auto_backup_custom_interval_value", "auto_backup_custom_interval_unit" ->
            SearchPrerequisite(AutoBackupIntervalTarget, listOf(R.string.backup_auto_interval_custom))
        "auto_backup_schedule_time" -> SearchPrerequisite(
            AutoBackupIntervalTarget,
            listOf(R.string.backup_auto_interval_daily, R.string.backup_auto_interval_weekly, R.string.backup_auto_interval_monthly),
        )
        "auto_backup_schedule_day_of_week" ->
            SearchPrerequisite(AutoBackupIntervalTarget, listOf(R.string.backup_auto_interval_weekly))
        "auto_backup_schedule_day_of_month" ->
            SearchPrerequisite(AutoBackupIntervalTarget, listOf(R.string.backup_auto_interval_monthly))
        "auto_backup_on_change" -> SearchPrerequisite(
            AutoBackupIntervalTarget,
            listOf(
                R.string.backup_auto_interval_hourly,
                R.string.backup_auto_interval_daily,
                R.string.backup_auto_interval_weekly,
                R.string.backup_auto_interval_monthly,
                R.string.backup_auto_interval_custom,
            ),
        )
        else -> null
    }
    return prerequisite?.takeIf { hasTarget(it.target) }
        ?: SearchPrerequisite(AutoBackupEnabledTarget, listOf(R.string.common_state_on))
}
