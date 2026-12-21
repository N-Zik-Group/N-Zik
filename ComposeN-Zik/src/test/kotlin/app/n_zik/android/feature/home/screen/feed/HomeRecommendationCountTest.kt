package app.n_zik.android.feature.home.screen.feed

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.integration.widgets.appearance.WidgetAppearance
import app.n_zik.android.integration.widgets.refreshHomeWidgets
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.lifecycle.PlaybackServicePreferences

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeRecommendationCountTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `Home Auto and widgets follow the legacy count across preference changes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.preferences
        val legacyKey = "LocalRecommandationsNumber"
        prefs.edit().putString(legacyKey, "TwoQ").commit()
        val service = mockk<PlayerServiceModern>(relaxed = true)
        val session = service.session
        val owner = PlaybackServicePreferences(service)
        val auto = SharedPreferences.OnSharedPreferenceChangeListener(owner::onSharedPreferenceChanged)
        mockkStatic(::refreshHomeWidgets)
        try {
            every { refreshHomeWidgets(any()) } returns Unit
            WidgetAppearance.observeIdlePreferences(app)
            prefs.registerOnSharedPreferenceChangeListener(auto)
            var count = 0
            compose.setContent { count = rememberLocalRecommendationCount() }
            compose.runOnIdle {
                assertEquals(2, count)
                prefs.edit().putString("LocalRecommendationsNumber", "ThreeQ").apply()
            }
            compose.runOnIdle {
                assertEquals(2, count)
                verify(exactly = 0) { session.refreshAutomotiveBrowse() }
                verify(exactly = 0) { refreshHomeWidgets(any()) }
                prefs.edit().putString(legacyKey, "FourQ").apply()
            }
            compose.runOnIdle {
                assertEquals(4, count)
                assertEquals(count, QuickPicksRepository.source(app).count)
                verify(exactly = 1) { session.refreshAutomotiveBrowse() }
                verify(exactly = 1) { refreshHomeWidgets(app) }
            }
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(auto)
            unmockkStatic(::refreshHomeWidgets)
        }
    }
}
