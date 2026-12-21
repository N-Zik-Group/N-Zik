@file:JvmName("PreferencesKt")
@file:JvmMultifileClass

package app.n_zik.android.data.settings

internal const val autoHideVideoButtonsKey = "autoHideVideoButtons"
internal const val autoHideLyricsButtonsKey = "autoHideLyricsButtons"

/** Maximum video height in pixels. Zero follows the streaming network policy. */
internal const val videoQualityKey = "videoQuality"
internal const val DEFAULT_VIDEO_QUALITY = 0
internal const val videoSubtitlesEnabledKey = "videoSubtitlesEnabled"
internal const val videoSubtitleLanguageKey = "videoSubtitleLanguage"
internal const val videoSubtitleSizeKey = "videoSubtitleSize"
internal const val DEFAULT_VIDEO_SUBTITLE_SIZE = 16
internal const val videoSubtitleBackgroundKey = "videoSubtitleBackground"
