package app.n_zik.android.feature.player.screen.queue

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import sh.calvin.reorderable.rememberReorderableLazyGridState
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.songs.components.EmptySongMetadataRule
import app.n_zik.android.feature.player.components.controls.PlayerTransportIconButton
import app.n_zik.android.feature.player.components.queue.PlayerQueueRow
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class QueueToolbarActionsTest {
    @get:Rule(order = 0) val songMetadata = EmptySongMetadataRule()
    @get:Rule(order = 1) val compose = createComposeRule()

    @UnstableApi
    @Test fun `queue actions read each ready window once and preserve repeated tracks`() {
        var reads = 0
        val remote = MediaItem.Builder().setMediaId("repeat").build()
        val local = MediaItem.Builder().setMediaId("local:1").build()
        val windows = object : AbstractList<Timeline.Window>() {
            override val size = 1_000

            override fun get(index: Int): Timeline.Window {
                reads++
                return Timeline.Window().apply {
                    uid = index
                    mediaItem = if (index == 0) local else remote
                }
            }
        }
        val selection = mutableStateOf<List<Timeline.Window>>(windows, neverEqualPolicy())
        val ready = mutableStateOf(true)
        lateinit var targets: QueueActionTargets
        compose.setContent { targets = rememberQueueActionTargets(selection.value, ready.value) }
        compose.runOnIdle {
            assertEquals(1_000, reads)
            assertEquals(true, targets.hasTracks)
            assertEquals(true, targets.localOnly)
            assertEquals(local, targets.favorites.first())
            assertEquals(999, targets.favorites.count { it == remote })
            selection.value = windows
        }
        compose.runOnIdle {
            assertEquals(1_000, reads)
            ready.value = false
        }
        compose.runOnIdle {
            assertEquals(1_001, reads)
            assertEquals(true, targets.localOnly)
            assertEquals(emptyList<MediaItem>(), targets.favorites)
            selection.value = emptyList()
        }
        compose.runOnIdle {
            assertEquals(false, targets.hasTracks)
            assertEquals(false, targets.localOnly)
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @UnstableApi
    @Test fun queuePresetsRestoreAndKeepActionsBoundToTheWindow() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val preferences = context.preferences
        val displayKey = Preference.QUEUE_DISPLAY.key
        songMetadata.stub()
        mockkStatic(::appContext)
        try {
            every { appContext() } returns context
            preferences.edit().remove(displayKey).putBoolean(disableScrollingTextKey, true).commit()
            val song = Song("local:queue", "Queue track", "Artist", "1:00", null)
            val window = Timeline.Window().apply {
                uid = "queue"
                mediaItem = MediaItem.Builder().setMediaId(song.id).build()
            }
            val row = PlayerQueueRow(window, song, song.title, "Artist")
            val played = mutableListOf<Any>()
            val actions = QueueRowActions({}, {}, { _, _ -> }, {}, { played += it }, null)
            val generation = mutableStateOf(0)
            lateinit var display: MutableState<DisplayPreset>
            lateinit var selection: ItemSelector<Any>
            compose.setContent {
                val shape = RoundedCornerShape(8.dp)
                CompositionLocalProvider(
                    LocalAppearance provides Appearance(DefaultDarkColorPalette.copy(accent = Color.Cyan),
                        Typography.fallback, shape, shape, shape),
                    LocalPlayerServiceBinder provides null,
                    LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                ) {
                    display = key(generation.value) { Preference.remember(Preference.QUEUE_DISPLAY) }
                    selection = ItemSelector<Any>()
                    val list = rememberLazyGridState()
                    Box(Modifier.size(320.dp, 480.dp)) {
                        QueueListContent(
                            lazyGridState = list,
                            reorderableLazyGridState = rememberReorderableLazyGridState(list) { _, _ -> },
                            timelineWindows = listOf(window), rowsOnDisplay = listOf(row), search = Search(list),
                            queueSearchPending = false, forceShimmer = false, placeholderCount = 0,
                            currentMediaId = null, itemSelector = selection, hasReorderSlot = false,
                            showReorderHandle = false, guestLockAlpha = 1f, itemBackground = Color.Black,
                            preview = null, hapticFeedback = LocalHapticFeedback.current, rippleIndication = null,
                            likeState = { false }, isInPlaylist = { false }, downloadState = { 0 },
                            downloadedStateMedia = { DownloadedStateMedia.DOWNLOADED },
                            queueSwipeLeftAction = { QueueSwipeAction.NoAction },
                            queueSwipeRightAction = { QueueSwipeAction.Favourite }, isLoadingRadio = { false },
                            navController = rememberNavController(), rowActions = actions, preset = display.value,
                        )
                    }
                }
            }
            val checkbox = compose.onNodeWithContentDescription(context.getString(R.string.common_action_select))
            assertEquals(6, DisplayPreset.entries.size)
            for (preset in DisplayPreset.entries) {
                compose.runOnIdle { display.value = preset }
                compose.onNodeWithText(song.title).assertIsDisplayed().performClick()
                compose.runOnIdle {
                    assertEquals(listOf(window.uid), played.toList())
                    played.clear()
                    assertEquals(preset.name, preferences.getString(displayKey, null))
                    selection.isActive = true
                }
                checkbox.performClick()
                compose.runOnIdle { generation.value++ }
                checkbox.assertIsOn()
                compose.runOnIdle {
                    assertEquals(preset, display.value)
                    assertEquals(listOf(window.uid), selection.toList())
                    selection.isActive = false
                }
            }
        } finally {
            unmockkStatic(::appContext)
            preferences.edit().remove(displayKey).remove(disableScrollingTextKey).commit()
        }
    }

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
            val shuffle = ShuffleQueue(player, rememberLazyGridState(), rememberCoroutineScope(), selection)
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
