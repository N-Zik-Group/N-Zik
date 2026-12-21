package app.n_zik.android.feature.settings.components.appearance.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitleBackgroundTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitleLanguageTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitleSizeTarget
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesHeading
import app.n_zik.android.feature.settings.components.common.controls.VideoSubtitlesTarget
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.components.common.controls.subtitleCode
import app.n_zik.android.feature.settings.components.common.controls.videoSubtitleSizes
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleLanguageKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.videoSubtitlesEnabledKey

@Composable
internal fun VideoSubtitleSettings(matches: Set<String>?) {
    var enabled by rememberPreference(videoSubtitlesEnabledKey, false)
    var language by rememberPreference(videoSubtitleLanguageKey, "")
    var size by rememberPreference(videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE)
    var background by rememberPreference(videoSubtitleBackgroundKey, true)
    fun visible(target: String) = matches == null || VideoSubtitlesHeading in matches || target in matches

    if (matches == null) SearchableSettingsSectionHeading(R.string.video_subtitles, VideoSubtitlesHeading)
    if (visible(VideoSubtitlesTarget)) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget(VideoSubtitlesTarget),
        icon = R.drawable.video,
        title = stringResource(R.string.video_subtitles_enabled),
        text = stringResource(R.string.video_subtitles_enabled_description),
        isChecked = enabled,
        onCheckedChange = { enabled = it },
    )
    if (visible(VideoSubtitleLanguageTarget)) OtherValueSelectorSettingsEntry(
        modifier = Modifier.settingsSearchTarget(VideoSubtitleLanguageTarget),
        icon = R.drawable.globe,
        title = stringResource(R.string.video_subtitle_language),
        text = stringResource(R.string.video_subtitle_language_description),
        values = Languages.entries,
        selectedValue = Languages.entries.firstOrNull { it.subtitleCode == language } ?: Languages.System,
        onValueSelected = { language = it.subtitleCode },
        valueText = { stringResource(if (it == Languages.System) R.string.video_subtitle_auto else it.textId) },
    )
    if (visible(VideoSubtitleSizeTarget)) OtherValueSelectorSettingsEntry(
        modifier = Modifier.settingsSearchTarget(VideoSubtitleSizeTarget),
        icon = R.drawable.text,
        title = stringResource(R.string.video_subtitle_size),
        text = stringResource(R.string.video_subtitle_size_description),
        selectedValue = size,
        values = videoSubtitleSizes,
        onValueSelected = { size = it },
        valueText = { "$it sp" },
    )
    if (visible(VideoSubtitleBackgroundTarget)) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget(VideoSubtitleBackgroundTarget),
        icon = R.drawable.color_palette,
        title = stringResource(R.string.video_subtitle_background),
        text = stringResource(R.string.video_subtitle_background_description),
        isChecked = background,
        onCheckedChange = { background = it },
    )
}
