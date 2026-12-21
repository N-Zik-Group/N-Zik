package app.n_zik.android.feature.settings.components.common.navigation

import androidx.compose.ui.test.performScrollToKey
import android.os.Looper
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import app.n_zik.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import java.time.Duration
import androidx.compose.ui.test.junit4.ComposeContentTestRule

internal class SettingsGlobalResultsFixture(
    private val composeRule: ComposeContentTestRule,
) {

    /**
     * Drives the frozen Compose clock and the Robolectric main looper until
     * [condition] holds (or [timeoutMs] elapses). No `waitForIdle` in the loop:
     * on a frozen clock the infinite marquee keeps it from ever settling, so
     * advancing the clock IS the pump. [label] is reported on timeout.
     */
    fun pumpUntil(label: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            if (condition()) return
        }
        assertTrue("[$label] not met within ${timeoutMs}ms", condition())
    }

    /** One pump step: settles click handlers and finite animations on the frozen clock. */
    fun settle() {
        composeRule.mainClock.advanceTimeBy(500)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    }

    fun pageIsComposed(): Boolean = runCatching {
        composeRule.onNodeWithTag("settings_global_update").fetchSemanticsNode()
        composeRule.onNodeWithTag("settings_global_category_system").fetchSemanticsNode()
    }.isSuccess

    fun assertGlobalCannotScroll() {
        val list = composeRule.onNodeWithTag("settings_global_list")
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) }
        settle()
        val range = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals("no forward or backward scroll range", 0f, range.maxValue(), 0f)
        assertEquals(0f, range.value(), 0f)
    }

    fun scrollToGlobalNode(tag: String) {
        val key = when {
            tag == "settings_global_search" -> "search_controls"
            tag == "settings_global_result_update" -> "item_${R.string.common_action_update}"
            tag.startsWith("settings_global_entry_") -> "entry_${tag.removePrefix("settings_global_entry_")}"
            tag.startsWith("settings_global_result_") -> "card_${tag.removePrefix("settings_global_result_")}"
            else -> error("Unknown global item tag: $tag")
        }
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey(key)
        settle()
    }
}
