package app.n_zik.android.feature.settings.components.appearance.defaults

import android.content.SharedPreferences
import app.n_zik.android.data.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.data.settings.landscapeControlsKey
import app.n_zik.android.data.settings.lyricsAlignmentKey
import app.n_zik.android.data.settings.lyricsBackgroundKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsHighlightKey
import app.n_zik.android.data.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.data.settings.lyricsOutlineKey
import app.n_zik.android.data.settings.lyricsSizeAnimateKey
import app.n_zik.android.data.settings.lyricsSizeKey
import app.n_zik.android.data.settings.lyricsSizeLKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.otherLanguageAppLyricsKey
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.settings.showSecondLineKey
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.player.components.lyrics.karaoke.karaokeClipRectsDebugKey
import app.n_zik.android.feature.lyrics.options.LyricsType

/** Restore lyrics controls through their first-run readers without touching saved lyrics. */
internal fun SharedPreferences.Editor.resetLyricsMenuDefaults() {
    listOf(
        landscapeControlsKey, lyricsAlignmentKey, lyricsOutlineKey, romanizationEnabledKey,
        lyricsIntervalIndicatorKey, showSecondLineKey, lyricsSizeAnimateKey, lyricsHighlightKey,
        lyricsBackgroundKey, lyricsCoverDimmingEnabledKey, lyricsCoverDimmingOpacityKey,
        lyricsTypeKey, karaokeRespectAgentPositionKey,
        otherLanguageAppLyricsKey, karaokeClipRectsDebugKey, lyricsSizeKey, lyricsSizeLKey,
    ).forEach { key -> remove(key) }
    LyricsType.entries.forEach { mode -> remove(LyricsProvider.preferenceKey(mode)) }
}
