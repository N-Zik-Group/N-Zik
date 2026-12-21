package app.n_zik.android.feature.settings.components.common.controls

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.defaults.applyAppearanceDefaults
import app.n_zik.android.feature.settings.components.common.registry.cardsForCategory
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.network.applyDownloadDefaults
import app.n_zik.android.feature.settings.components.network.applyNetworkDefaults
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.videoQualityKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleLanguageKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.videoSubtitlesEnabledKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VideoSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        setActiveProfile("video-test", context)
        context.preferences.edit { clear() }
    }

    @After fun tearDown() {
        context.preferences.edit { clear() }
        setActiveProfile("default", context)
    }

    @Test fun `search opens quality in network and subtitles in player including choices`() {
        fun checkTarget(query: String, target: String, category: String) {
            val result = searchSettingsEntries(context, query).single { it.id == target }
            assertTrue(cardsForCategory(category).any { it.tab == result.tab && it.titleRes == result.cardTitleRes })
        }
        checkTarget(context.getString(R.string.video_quality), VideoQualityTarget, "network")
        checkTarget("720p", VideoQualityTarget, "network")
        checkTarget(context.getString(R.string.video_auto_hide_buttons_title), AutoHideVideoButtonsTarget, "player")
        checkTarget(context.getString(R.string.lyrics_auto_hide_buttons_title), AutoHideLyricsButtonsTarget, "player")
        checkTarget(context.getString(R.string.video_subtitles_enabled), VideoSubtitlesTarget, "player")
        checkTarget(context.getString(Languages.French.textId), VideoSubtitleLanguageTarget, "player")
        checkTarget("16 sp", VideoSubtitleSizeTarget, "player")
        checkTarget(context.getString(R.string.video_subtitle_background), VideoSubtitleBackgroundTarget, "player")
    }

    @Test fun `download network and player resets keep separate scopes`() {
        val prefs = context.preferences
        prefs.edit {
            putInt(videoQualityKey, 720)
            putBoolean(autoHideVideoButtonsKey, false)
            putBoolean(autoHideLyricsButtonsKey, false)
            putBoolean(videoSubtitlesEnabledKey, true)
            putString(videoSubtitleLanguageKey, Languages.French.subtitleCode)
            putInt(videoSubtitleSizeKey, 24)
            putBoolean(videoSubtitleBackgroundKey, false)
        }
        applyDownloadDefaults(context)
        assertEquals(720, prefs.getInt(videoQualityKey, -1))
        applyNetworkDefaults(context)
        assertEquals(0, prefs.getInt(videoQualityKey, -1))
        assertEquals("fr", prefs.getString(videoSubtitleLanguageKey, null))
        assertTrue(prefs.getBoolean(videoSubtitlesEnabledKey, false))
        assertEquals(false, prefs.getBoolean(autoHideVideoButtonsKey, true))
        assertEquals(false, prefs.getBoolean(autoHideLyricsButtonsKey, true))
        prefs.edit { putInt(videoQualityKey, 1080) }
        applyAppearanceDefaults(context)
        assertEquals(1080, prefs.getInt(videoQualityKey, -1))
        assertTrue(prefs.getBoolean(autoHideVideoButtonsKey, false))
        assertTrue(prefs.getBoolean(autoHideLyricsButtonsKey, false))
        assertEquals(false, prefs.getBoolean(videoSubtitlesEnabledKey, true))
        assertEquals("", prefs.getString(videoSubtitleLanguageKey, null))
        assertEquals(16, prefs.getInt(videoSubtitleSizeKey, -1))
        assertTrue(prefs.getBoolean(videoSubtitleBackgroundKey, false))
    }
}
