package app.n_zik.android.feature.player.screen.queue

import android.app.Application
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.player.components.controls.PlayerTransportIconButton
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class QueueToolbarActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `sorting confirms once and repeat exposes its new state without a second toast`() {
        val sort = Sort(MenuState(), mutableStateOf(AlbumSortBy.Title), mutableStateOf(SortOrder.Ascending),
            mutableStateOf(MenuStyle.List))
        val context = ApplicationProvider.getApplicationContext<Application>()
        lateinit var repeat: Repeat
        compose.setContent {
            repeat = Repeat.init()
            BasicText(repeat.menuStateDescription)
        }
        val next = compose.runOnIdle { repeat.type.next() }
        mockkObject(Toaster)
        try {
            every { Toaster.s(any<Int>(), duration = any()) } just Runs
            compose.runOnIdle {
                sort.onShortClick()
                repeat.onShortClick()
                assertEquals(SortOrder.Descending, sort.sortOrder)
                assertEquals(next, repeat.type)
                verify(exactly = 1) { Toaster.s(R.string.library_sorted_descending, duration = any()) }
                verify(exactly = 0) { Toaster.s(next.labelRes, duration = any()) }
                verify(exactly = 1) { Toaster.s(any<Int>(), duration = any()) }
            }
            compose.onNodeWithText(context.getString(next.labelRes)).assertExists()
        } finally {
            unmockkObject(Toaster)
        }
    }

    @Test fun `holding a transport icon describes it without performing its action`() {
        var clicks = 0
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = DefaultDarkColorPalette,
                typography = typographyOf(Color.White, true, false, FontType.Rubik),
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
            )) {
                PlayerTransportIconButton(
                    { clicks++ }, R.drawable.repeat, Color.White, remember { MutableInteractionSource() },
                    Modifier.size(48.dp), label = "Repeat",
                )
            }
        }
        mockkObject(Toaster)
        try {
            every { Toaster.i("Repeat", duration = any()) } just Runs
            compose.onNodeWithContentDescription("Repeat").performSemanticsAction(SemanticsActions.OnLongClick)
            verify(exactly = 1) { Toaster.i("Repeat", duration = any()) }
            assertEquals(0, clicks)
        } finally {
            unmockkObject(Toaster)
        }
    }

    @Test fun `shuffle reacts to queue length and checked entry count`() {
        val listener = slot<Player.Listener>()
        val player = mockk<Player>(relaxed = true) {
            every { mediaItemCount } returns 0
            every { addListener(capture(listener)) } answers {}
        }
        lateinit var selection: ItemSelector<Any>
        compose.setContent {
            selection = ItemSelector<Any>()
            val shuffle = ShuffleQueue(player, rememberLazyListState(), rememberCoroutineScope(), selection)
            BasicText(if (shuffle.isEnabled) "Shuffle enabled" else "Shuffle disabled")
        }

        fun publishTrackCount(count: Int) {
            val timeline = mockk<Timeline> { every { windowCount } returns count }
            compose.runOnIdle { listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
        }

        compose.onNodeWithText("Shuffle disabled").assertExists()
        publishTrackCount(1)
        compose.onNodeWithText("Shuffle disabled").assertExists()
        publishTrackCount(2)
        compose.onNodeWithText("Shuffle enabled").assertExists()

        compose.runOnIdle {
            selection.isActive = true
            selection.toggle("first") { it }
        }
        compose.onNodeWithText("Shuffle disabled").assertExists()
        compose.runOnIdle { selection.toggle("second") { it } }
        compose.onNodeWithText("Shuffle enabled").assertExists()
        compose.runOnIdle { selection.isActive = false }
        publishTrackCount(1)
        compose.onNodeWithText("Shuffle disabled").assertExists()
    }
}
