package app.n_zik.android.components.dialog.common

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.utils.formatAsDuration
import app.n_zik.android.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Regression coverage for dialog bounds, wrapping footer actions and single-line labels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class DialogOverflowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private val app: Context = ApplicationProvider.getApplicationContext()

    private fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                block()
            }
        }
    }

    // This resolved ui-unit build's DpRect exposes only left/top/right/bottom, so derive
    // width/height explicitly (the landscape width test uses the same idiom).
    private fun widthOf(bounds: DpRect): Dp = bounds.right - bounds.left
    private fun heightOf(bounds: DpRect): Dp = bounds.bottom - bounds.top

    // A wrapped second line adds far more than this; a height spread within it ⇒ single line.
    private val singleLineTolerance = 10.dp

    @Test
    fun `button row pills wrap without overflow and retain single-line labels`() {
        val labels = listOf("A very long reset label", "A very long cancel label", "ok")
        val clicked = mutableListOf<String>()
        content {
            Box(modifier = Modifier.width(150.dp).testTag("narrowButtonContainer")) {
                ButtonRow(buttons = labels.map { label ->
                    DialogButton(text = label, primary = label == "ok", onClick = { clicked += label })
                })
            }
        }
        composeRule.waitForIdle()

        val container = composeRule.onNodeWithTag("narrowButtonContainer").getBoundsInRoot()
        val bounds = labels.map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            val pill = node.getBoundsInRoot()
            assertTrue("pill '$label' overflows horizontally ($pill)",
                pill.left >= container.left + 16.dp && pill.right <= container.right - 16.dp)
            assertTrue("pill '$label' overflows vertically ($pill)",
                pill.top >= container.top && pill.bottom <= container.bottom)
            node.performClick()
            pill
        }
        // Content-sized pills may wrap to new rows, but cannot overlap or hide an action.
        bounds.forEachIndexed { index, pill ->
            bounds.drop(index + 1).forEach { other ->
                assertTrue("wrapped pills overlap: $pill and $other",
                    pill.right <= other.left || other.right <= pill.left ||
                        pill.bottom <= other.top || other.bottom <= pill.top)
            }
        }
        assertTrue("narrow container must wrap the long actions", bounds.map { it.top }.distinct().size > 1)
        assertTrue("all actions remain clickable", clicked == labels)
        val heights = bounds.map { heightOf(it) }
        val spread = heights.max() - heights.min()
        assertTrue("a label wrapped inside its pill (heights=$heights)", spread <= singleLineTolerance)
    }

    @Test
    fun `toggle list dialog renders its three pills single-line`() {
        content {
            ToggleListDialog(
                items = listOf(
                    ToggleItem(
                        id = "option_one",
                        iconRes = R.drawable.reorder,
                        label = "First option",
                        preferenceKey = "dialog_overflow_one",
                        defaultValue = true
                    ),
                    ToggleItem(
                        id = "option_two",
                        iconRes = R.drawable.reorder,
                        label = "Second option",
                        preferenceKey = "dialog_overflow_two",
                        defaultValue = false
                    )
                ),
                checkedStatesOverride = listOf(true, false),
                onReset = {},
                onCancel = {},
                onConfirm = {}
            )
        }
        composeRule.waitForIdle()

        val pills = listOf(
            app.getString(R.string.common_action_reset),
            app.getString(R.string.common_action_cancel),
            app.getString(R.string.common_action_apply)
        )
        val heights = pills.map { pill ->
            composeRule.onNodeWithText(pill).assertIsDisplayed()
            heightOf(composeRule.onNodeWithText(pill).getBoundsInRoot())
        }
        val spread = heights.max() - heights.min()
        assertTrue(
            "a pill wrapped to a second line (heights=$heights, spread=$spread)",
            spread <= singleLineTolerance
        )
    }

    @Test
    fun `toggle list dialog keeps a long label on a single line`() {
        val shortLabel = "Short"
        val longLabel = "A rather long option label that cannot fit in a narrow cell"

        content {
            ToggleListDialog(
                items = listOf(
                    ToggleItem(
                        id = "option_short",
                        iconRes = R.drawable.reorder,
                        label = shortLabel,
                        preferenceKey = "dialog_overflow_short",
                        defaultValue = false
                    ),
                    ToggleItem(
                        id = "option_long",
                        iconRes = R.drawable.reorder,
                        label = longLabel,
                        preferenceKey = "dialog_overflow_long",
                        defaultValue = false
                    )
                ),
                checkedStatesOverride = listOf(false, false)
            )
        }
        composeRule.waitForIdle()

        // The short label is trivially single-line; if the long label wrapped, it would be
        // taller. Equal height proves the marquee keeps it on a single line.
        val shortHeight =
            heightOf(composeRule.onNodeWithText(shortLabel).assertIsDisplayed().getBoundsInRoot())
        val longHeight =
            heightOf(composeRule.onNodeWithText(longLabel).assertIsDisplayed().getBoundsInRoot())
        assertTrue(
            "long label wrapped to a second line (short=$shortHeight, long=$longHeight)",
            longHeight <= shortHeight + singleLineTolerance
        )
    }

    @Config(qualifiers = "w320dp-h470dp")
    @Test
    fun `sleep timer slider stays bounded and preserves the selected duration`() {
        var startedTimer: Long? = null
        content {
            SleepTimerDialog(
                sleepTimerMillisLeft = null,
                timeRemaining = 0L,
                onDismiss = {},
                onCancelSleepTimer = {},
                onStartSleepTimer = { startedTimer = it },
                onStartAtTrackEnd = {},
            )
        }
        composeRule.waitForIdle()

        // The default view is the stepper; tap the duration to switch to the circular slider.
        // Under the frozen frame clock a coordinate-based tap is never consumed (see the

        // repo idiom in GetSeekBarPendingSeekTargetTest), so click through the semantics
        // action and tick the clock once for the resulting recomposition.
        composeRule
            .onNodeWithText(app.getString(R.string.player_sleep_timer_remaining, formatAsDuration(5L * 60 * 1000)))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()

        // Dialog windows report differently to assertIsDisplayed under Robolectric
        // (the landscape width test uses the same direct-bounds idiom), so the nodes

        // are asserted through their bounds instead.
        val card = composeRule.onNodeWithTag("dialogFrameCard").getBoundsInRoot()
        val slider = composeRule.onNodeWithTag("sleepTimerSlider").getBoundsInRoot()
        // The card (95% of a 320dp screen ≈ 304dp) insets its body by 16dp (card padding)
        // + 24dp (body padding) on each side, so the slider — fillMaxWidth under its 300dp

        // cap — must render at most ~224dp wide, never the legacy fixed 300dp size that
        // overflowed the narrow card (issue #896).
        assertTrue(
            "slider overflows the card's available width (card=${widthOf(card)}, slider=${widthOf(slider)})",
            widthOf(slider) <= widthOf(card) - 75.dp
        )

        // On this short screen (h470dp → 376dp card cap) the button row must still sit
        // inside the card: the stepper / slider area scrolls within the frame, so the

        // pills are never clipped below the card (issue #896, vertical half).
        val confirm = composeRule.onNode(
            hasText(app.getString(R.string.player_sleep_timer_action_set)) and
                hasAnyAncestor(hasTestTag("dialogFrameFooter"))
        )
        val confirmPill = confirm.getBoundsInRoot()
        val cancelPill = composeRule.onNodeWithText(app.getString(R.string.common_action_cancel)).getBoundsInRoot()
        assertTrue(
            "confirm pill clipped below the card (cardBottom=${card.bottom}, pillBottom=${confirmPill.bottom})",
            confirmPill.bottom <= card.bottom
        )
        assertTrue(
            "cancel pill clipped below the card (cardBottom=${card.bottom}, pillBottom=${cancelPill.bottom})",
            cancelPill.bottom <= card.bottom
        )
        confirm.performClick()
        assertTrue("switching to the slider changed the selected duration", startedTimer == 5L * 60 * 1000)
    }

    @Test
    fun `dialog frame card is capped at 80 percent of the screen height`() {
        content {
            DialogFrame(onDismiss = {}) {
                Box(modifier = Modifier.size(1000.dp))
            }
        }
        composeRule.waitForIdle()

        val card = composeRule.onNodeWithTag("dialogFrameCard").getBoundsInRoot()
        // Canon frame (gh-896): the card never grows past 80 % of the screen height
        // (640dp here → 512dp), no matter how tall its content is.
        assertTrue(
            "card exceeds the 80 % height cap (height=${heightOf(card)})",
            heightOf(card) <= 512.dp
        )
    }

    @Config(qualifiers = "w900dp-h500dp")
    @Test
    fun `dialog frame card is capped at 80 percent of the screen height in landscape`() {
        content {
            DialogFrame(onDismiss = {}) {
                Box(modifier = Modifier.size(1000.dp))
            }
        }
        composeRule.waitForIdle()

        val card = composeRule.onNodeWithTag("dialogFrameCard").getBoundsInRoot()
        // 80 % of a 500dp-tall landscape screen → 400dp cap.
        assertTrue(
            "card exceeds the 80 % height cap in landscape (height=${heightOf(card)})",
            heightOf(card) <= 400.dp
        )
    }

    @Test
    fun `value selector locked rows are dimmed and inert`() {
        var selected: String? = null
        content {
            ValueSelectorDialog(
                onDismiss = {},
                title = "Choose source",
                selectedValue = "a",
                values = listOf("a", "b"),
                onValueSelected = { selected = it },
                lockedValues = setOf("b"),
                lockedLabel = "Not logged in"
            )
        }
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()

        // The locked row stays visible, dimmed, with its lock label.
        composeRule.onNodeWithText("Not logged in").assertIsDisplayed()

        // Tapping the locked row does not select it (clickable(enabled = false)).
        composeRule.onNodeWithText("b").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertTrue("locked row fired onValueSelected (selected=$selected)", selected == null)

        // The unlocked row still selects normally.
        composeRule.onNodeWithText("a").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertTrue("unlocked row did not fire onValueSelected (selected=$selected)", selected == "a")
    }

    @Test
    fun `in progress dialog shows the determinate count and the cancel pill`() {
        content {
            InProgressDialog(total = 4, done = 1, text = "Updating songs", onDismiss = {})
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("1 / 4").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.common_action_cancel)).assertIsDisplayed()
    }

    @Test
    fun `in progress dialog without a total is indeterminate without a count`() {
        content {
            InProgressDialog(total = 0, done = 0, text = "Working")
        }
        composeRule.waitForIdle()

        // Indeterminate mode must not render a "done / total" count.
        val countAbsent = runCatching {
            composeRule.onNodeWithText("0 / 0").getBoundsInRoot()
        }.isFailure
        assertTrue("indeterminate mode must not render a count", countAbsent)
    }
}
