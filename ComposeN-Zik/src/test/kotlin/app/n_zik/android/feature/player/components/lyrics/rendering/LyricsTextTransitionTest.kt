package app.n_zik.android.feature.player.components.lyrics.rendering

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LyricsTextTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `all prepared rows switch together and the next song immediately shows its own lyrics`() {
        val firstSong = listOf("first original", "second original")
        val nextSong = listOf("next original")
        val translated = listOf("first replacement", "second replacement")
        val song = mutableStateOf(firstSong)
        val prepared = mutableStateOf<List<String>?>(null)
        val displayed = mutableListOf<List<String>>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val source = song.value
            val transition = rememberLyricsTextTransition(source, source, prepared.value)
            SideEffect { displayed += transition.text }
            Column {
                transition.text.forEach { BasicText(it) }
            }
        }
        compose.onNodeWithText(firstSong.first()).assertIsDisplayed()

        compose.runOnIdle { prepared.value = translated }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText(firstSong.last()).assertIsDisplayed()
        compose.onNodeWithText(translated.first()).assertDoesNotExist()

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        translated.forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        firstSong.forEach { compose.onNodeWithText(it).assertDoesNotExist() }

        compose.runOnIdle {
            song.value = nextSong
            prepared.value = null
        }
        compose.waitForIdle()
        compose.onNodeWithText(nextSong.single()).assertIsDisplayed()
        translated.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.runOnIdle { assertTrue(displayed.all { it == firstSong || it == translated || it == nextSong }) }
    }
}
