package app.n_zik.android.feature.player.components.timeline

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

internal abstract class GetSeekBarPendingSeekTargetTestBase {
    @get:Rule
    val composeRule = createComposeRule()

    protected val mockPlayer = mockk<Player>(relaxed = true)
    private val binder = mockk<PlayerServiceModern.Binder>()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    protected var fakePosition: Long by mutableStateOf(BASE_POSITION_MS)

    private val media = UiMedia(
        id = "abc12345678",
        title = "Song",
        artist = "Artist",
        duration = MEDIA_DURATION_MS,
        isLocal = false,
    )

    @Before
    fun setUp() {
        fakePosition = BASE_POSITION_MS
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        every { binder.player } returns mockPlayer
        // Phase 3.1: the skip buttons read their base LIVE from the player at tap time -
        // the mock player mirrors the test-driven position (an in-sync UI by default).
        every { mockPlayer.currentPosition } answers { fakePosition }
        listenTogetherGuestLock.value = false
    }

    @After
    fun tearDown() {
        listenTogetherGuestLock.value = false
        unmockkAll()
    }

    protected fun content(duration: Long = MEDIA_DURATION_MS, sheetProgress: Float = 0.9f) {
        val sheetState = mockk<PlayerSheetState> { every { progress } returns sheetProgress }
        composeRule.mainClock.autoAdvance = false
        every { mockPlayer.duration } returns duration
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalPlayerServiceBinder provides binder,
                LocalPlayerSheetState provides sheetState,
            ) {
                GetSeekBar(
                    position = { fakePosition },
                    duration = { duration },
                    mediaId = media.id,
                    media = media,
                    shouldBePlaying = true,
                    isBuffering = false,
                )
            }
        }
    }

    protected fun clickForward() {
        composeRule
            .onNodeWithContentDescription("Forward")
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    protected fun clickRewind() {
        composeRule
            .onNodeWithContentDescription("Rewind")
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    // OutlinedText renders the label TWICE (main + outline BasicText), so match on the
    // collection of nodes. (This Compose version's collection has no assertExists.)
    protected fun assertLabelPresent(text: String) {
        assertTrue(
            "Label '$text' not found on the timeline",
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    protected fun assertLabelGone(text: String) {
        assertFalse(
            "Label '$text' still present - the label is stuck on a stale/held value",
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    companion object {
        const val STEP_MS = 5_000L
        const val BASE_POSITION_MS = 30_000L
        const val MEDIA_DURATION_MS = 200_000L
        const val LIVE_POSITION_MS = 100_000L
    }
}
