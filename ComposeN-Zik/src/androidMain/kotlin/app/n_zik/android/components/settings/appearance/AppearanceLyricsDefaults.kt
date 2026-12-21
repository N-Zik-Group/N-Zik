package app.n_zik.android.components.settings.appearance

import android.content.SharedPreferences
import app.n_zik.android.core.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.core.settings.landscapeControlsKey
import app.n_zik.android.core.settings.lyricsAlignmentKey
import app.n_zik.android.core.settings.lyricsBackgroundKey
import app.n_zik.android.core.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.core.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.core.settings.lyricsHighlightKey
import app.n_zik.android.core.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.core.settings.lyricsOutlineKey
import app.n_zik.android.core.settings.lyricsSizeAnimateKey
import app.n_zik.android.core.settings.lyricsSizeKey
import app.n_zik.android.core.settings.lyricsSizeLKey
import app.n_zik.android.core.settings.lyricsTypeKey
import app.n_zik.android.core.settings.otherLanguageAppLyricsKey
import app.n_zik.android.core.settings.romanizationEnabledKey
import app.n_zik.android.core.settings.showSecondLineKey
import app.n_zik.android.components.player.lyrics.provider.LyricsProvider
import app.n_zik.android.components.player.lyrics.karaoke.karaokeClipRectsDebugKey
import app.n_zik.android.enums.lyrics.LyricsType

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
