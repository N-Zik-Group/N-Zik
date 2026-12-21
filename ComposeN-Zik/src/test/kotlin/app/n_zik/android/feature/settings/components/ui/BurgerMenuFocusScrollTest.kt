package app.n_zik.android.feature.settings.components.ui

import java.time.Duration
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.data.DataSettings
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

/** Checks where the legacy History deep link scrolls and where its Open row navigates. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class BurgerMenuFocusScrollTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val navController = mockk<NavController>()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    @Before
    fun setUp() {
        composeRule.mainClock.autoAdvance = false
        // DataSettings reads app-wide state (image cache) through the locator, so wire a
        // plain mock app: the test must not depend on a sibling test having initialized it.
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
    }

    /** Advances both clocks because waiting for idle would stall the entry animation. */
    private fun pumpUntil(
        label: String,
        timeoutMs: Long,
        diagnostics: () -> String = { "" },
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            if (condition()) return
        }
        assertTrue("[$label] not met within ${timeoutMs}ms. ${diagnostics()}", condition())
    }

    @OptIn(ExperimentalAnimationApi::class, UnstableApi::class)
    private fun showDataSettings(focus: String = "") {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                DataSettings(navController = navController, focus = focus)
            }
        }
    }

    private val historyOpenDescription: SemanticsNodeInteraction
        get() = composeRule.onNode(
            hasText(context.getString(R.string.settings_history_open_description)) and
                hasAnyAncestor(hasTestTag("data.card.history")),
            useUnmergedTree = true,
        )

    /** Matches the clickable row by geometry because semantics nodes are recreated on each fetch. */
    private fun openRowClickable(): SemanticsNodeInteraction {
        val textBounds = historyOpenDescription
            .fetchSemanticsNode()
            .boundsInRoot
        return composeRule.onNode(
            SemanticsMatcher("the History Open row") { n ->
                hasClickAction().matches(n) &&
                    n.boundsInRoot.left <= textBounds.left &&
                    textBounds.right <= n.boundsInRoot.right &&
                    n.boundsInRoot.top <= textBounds.top &&
                    textBounds.bottom <= n.boundsInRoot.bottom
            },
            useUnmergedTree = true
        )
    }

    @Test
    fun withoutFocusTheScreenStaysAtTheTop() {
        // The static page description remains measurable without an entry animation.
        showDataSettings(focus = "")

        val top = composeRule
            .onNodeWithText(context.getString(R.string.settings_data_page_description))
            .fetchSemanticsNode()
            .boundsInRoot
            .top
        assertTrue(
            "without focus the screen must stay at the top (desc top=$top)",
            top in 0f..120f
        )
    }

    @Test
    fun theHistoryFocusScrollsTheCardIntoView() {
        // DataSettings anchors the scroll to the Open row below the section heading.
        showDataSettings(focus = "history")
        pumpUntil(
            "the History Open row is scrolled into the viewport",
            30_000,
            diagnostics = { composeRule.onRoot().printToString(maxDepth = 5) },
        ) {
            val b = try {
                historyOpenDescription.fetchSemanticsNode().boundsInRoot
            } catch (e: AssertionError) {
                null
            }
            b != null && b.height > 0f && b.top >= 0f && b.bottom <= 640f
        }

        val bounds = historyOpenDescription.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "the History Open row must be inside the 640px viewport (bounds=$bounds)",
            bounds.top in 0f..640f && bounds.height > 0f && bounds.bottom <= 640f
        )
    }

    @Test
    fun theHistoryOpenRowNavigatesToTheHistoryScreen() {
        every { navController.navigate(any<String>()) } just runs
        showDataSettings(focus = "history")
        pumpUntil("the History Open row is laid out", 30_000) {
            try {
                composeRule
                    .onNodeWithText(context.getString(R.string.settings_history_open_description), substring = false)
                    .fetchSemanticsNode()
                    .boundsInRoot
                    .height > 0f
            } catch (e: AssertionError) {
                false
            }
        }

        // Dispatch through the semantics action instead of coordinates: the scroll may
        // still be settling when the row first lays out, and a coordinate tap on a moving
        // target misses (same pattern as ArtistRoundnessSearchGateTest).
        openRowClickable().performSemanticsAction(SemanticsActions.OnClick)

        verify { navController.navigate(NavRoutes.history.name) }
    }
}
