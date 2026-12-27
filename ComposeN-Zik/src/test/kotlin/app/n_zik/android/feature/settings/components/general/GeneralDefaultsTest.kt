package app.n_zik.android.feature.settings.components.general

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.MusicAnimationType
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class GeneralDefaultsTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val expected: Map<String, Any> = mapOf(
        "miniPlayerQuality" to true,
        "playerMenuQuality" to true,
        "playerTimelineQuality" to true,
        "pauseOnHeadphoneDisconnect" to true,
        "excludeDislikedSongs" to "Enabled",
        "excludeDislikedArtists" to "Enabled",
        "excludeDislikedAlbums" to "Enabled",
    )

    @Before fun setUp() {
        setActiveProfile("general-defaults-test", context)
        context.preferences.edit().clear().commit()
        context.getSharedPreferences("preferences_general-untouched", Context.MODE_PRIVATE)
            .edit().clear().putBoolean("pauseOnHeadphoneDisconnect", false).commit()
    }

    @After fun tearDown() {
        context.preferences.edit().clear().commit()
        setActiveProfile("default", context)
    }

    @Test fun `reset restores playback safety and dislike filters only in the active profile repeatedly`() {
        val resetGeneration = mutableIntStateOf(0)
        fun seedCustomPlayback() {
            context.preferences.edit()
                .putBoolean("pauseOnHeadphoneDisconnect", false)
                .putString("excludeDislikedSongs", "Disabled")
                .putString("excludeDislikedArtists", "Disabled")
                .putString("excludeDislikedAlbums", "Disabled")
                .putBoolean("miniPlayerQuality", false)
                .putBoolean("playerMenuQuality", false)
                .putBoolean("playerTimelineQuality", false)
                .putBoolean(playlistindicatorKey, true)
                .putString(nowPlayingIndicatorKey, MusicAnimationType.Bars.name)
                .putString("unrelated", "keep")
                .commit()
        }
        seedCustomPlayback()
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides context) {
                key(resetGeneration.intValue) { DefaultGeneralSettings(context) }
            }
        }
        repeat(2) { iteration ->
            composeRule.waitForIdle()
            val snapshot = context.preferences.all
            expected.forEach { (name, value) -> assertEquals(name, value, snapshot[name]) }
            assertEquals(true, snapshot[playlistindicatorKey])
            assertEquals(MusicAnimationType.Bars.name, snapshot[nowPlayingIndicatorKey])
            assertEquals("keep", context.preferences.getString("unrelated", null))
            assertEquals(
                mapOf("pauseOnHeadphoneDisconnect" to false),
                context.getSharedPreferences("preferences_general-untouched", Context.MODE_PRIVATE).all,
            )
            if (iteration == 0) {
                composeRule.runOnIdle {
                    seedCustomPlayback()
                    resetGeneration.intValue++
                }
            }
        }
    }
}
