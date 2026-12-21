package app.n_zik.android.feature.settings.components.common.controls

import app.n_zik.android.data.settings.options.Languages

internal const val AutoHideVideoButtonsTarget = "appearance.player_behavior_and_visuals.auto_hide_video_buttons"
internal const val AutoHideLyricsButtonsTarget = "appearance.player_behavior_and_visuals.auto_hide_lyrics_buttons"
internal const val VideoQualityTarget = "network.quality.video_quality"
internal const val VideoSubtitlesTarget = "appearance.player_behavior_and_visuals.video_subtitles"
internal const val VideoSubtitleLanguageTarget = "$VideoSubtitlesTarget.language"
internal const val VideoSubtitleSizeTarget = "$VideoSubtitlesTarget.size"
internal const val VideoSubtitleBackgroundTarget = "$VideoSubtitlesTarget.background"
internal const val VideoSubtitlesHeading = "appearance.player_behavior_and_visuals.section.subtitles"

internal val videoQualityOptions = listOf(0, 144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)
internal val videoSubtitleSizes = listOf(12, 14, 16, 18, 20, 24, 28, 32)

internal val Languages.subtitleCode: String
    get() = when (this) {
        Languages.System -> ""
        Languages.Hebrew -> "he"
        Languages.Indonesian -> "id"
        Languages.SerbianLatin -> "sr-Latn"
        else -> code
    }
