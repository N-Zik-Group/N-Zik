package app.n_zik.android.feature.settings.components.common.search

import android.app.Application
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.input.TextFieldValue
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsLabelMatchTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun `blank and partial queries keep the original label and secondary label rules`() {
        val search = render()
        query(search, "   ", true, true, true)
        query(search, "aRk", true, true, true)
        query(search, "igh", false, true, true)
        query(search, "uAGes", false, false, true)
        query(search, " dark ", false, false, false)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `the current locale supplies the labels rather than cached English text`() {
        val search = render()
        val app = RuntimeEnvironment.getApplication()
        query(search, app.getString(R.string.settings_theme_dark_mode_label), true, true, true)
        query(search, app.getString(R.string.settings_languages_title), false, false, true)
    }

    private fun render(): Search {
        lateinit var search: Search
        val dark = R.string.settings_theme_dark_mode_label
        val light = R.string.settings_theme_light_mode_label
        val labels = intArrayOf(dark, light, R.string.settings_languages_title)
        compose.setContent {
            search = Search()
            if (search.matchesSetting(dark)) BasicText("one")
            if (search.matchesSetting(dark, light)) BasicText("two")
            if (search.matchesSetting(labels)) BasicText("all")
        }
        compose.waitForIdle()
        return search
    }

    private fun query(search: Search, input: String, one: Boolean, two: Boolean, all: Boolean) {
        compose.runOnIdle { search.input = TextFieldValue(input) }
        compose.onAllNodesWithText("one").assertCountEquals(if (one) 1 else 0)
        compose.onAllNodesWithText("two").assertCountEquals(if (two) 1 else 0)
        compose.onAllNodesWithText("all").assertCountEquals(if (all) 1 else 0)
    }
}
