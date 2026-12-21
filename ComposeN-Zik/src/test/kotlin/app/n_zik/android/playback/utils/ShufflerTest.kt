package app.n_zik.android.playback.utils

import androidx.media3.common.MediaItem
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.playback.controls.launchForcePlayAtIndex
import app.n_zik.android.data.settings.maxSongsInQueueKey

@OptIn(ExperimentalCoroutinesApi::class)
internal class ShufflerTest : ShufflerTestBase() {
    companion object {
        private lateinit var productionDefaultBeforeAnyOverride: kotlinx.coroutines.CoroutineDispatcher

        @JvmStatic
        @BeforeAll
        fun captureProductionDefaultBeforeAnyOverride() {
            productionDefaultBeforeAnyOverride = Shuffler.backgroundDispatcher
        }
    }

    @Test
    fun `backgroundDispatcher production default is NzikDispatchers DATA`() {
        assertEquals(NzikDispatchers.DATA, productionDefaultBeforeAnyOverride)
    }

    @Nested
    inner class PlayMediaItems {
        @Test
        fun `empty list shows info toast`() {
            Shuffler.play(binder, emptyList<MediaItem>())

            verify { Toaster.i(R.string.player_shuffle_empty_message) }
        }

        @Test
        fun `empty list does not stop radio`() {
            Shuffler.play(binder, emptyList<MediaItem>())

            verify(exactly = 0) { binder.stopRadio() }
        }

        @Test
        fun `non-empty list respects maxSongsInQueue cap`() {
            every {
                sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(maxSongsInQueueKey, null)
            } returns MaxSongs.`100`.name

            val captured = slot<List<MediaItem>>()
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            every { player.launchForcePlayAtIndex(capture(captured), 0, any(), any()) } answers {
                if (arg<() -> Boolean>(invocation.args.lastIndex - 1)()) lastArg<() -> Unit>()()
                CompletableDeferred(Unit)
            }

            Shuffler.play(binder, mediaItems(150))

            assertEquals(100, captured.captured.size)
            verify { binder.stopRadio() }
        }

        @Test
        fun `onComplete is invoked when the list is empty`() {
            var completed = false

            Shuffler.play(binder, emptyList<MediaItem>(), onComplete = { completed = true })

            assertTrue(completed)
        }

        @Test
        fun `onComplete fires only after the empty-list toast, not before`() {
            val events = mutableListOf<String>()
            every { Toaster.i(R.string.player_shuffle_empty_message) } answers { events.add("toast") }

            Shuffler.play(binder, emptyList<MediaItem>(), onComplete = { events.add("onComplete") })

            assertEquals(listOf("toast", "onComplete"), events)
        }

        @Test
        fun `onComplete is invoked after a successful play`() {
            every {
                sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            every { player.launchForcePlayAtIndex(any(), 0, any(), any()) } returns CompletableDeferred(Unit)
            var completed = false

            Shuffler.play(binder, mediaItems(5), onComplete = { completed = true })

            assertTrue(completed)
        }

        @Test
        fun shuffleToastCountsPublishedTracksWhenSourceRepeatsATrack() {
            every { sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            every { sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            every { sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            mockkObject(ToastRelay)
            every { ToastRelay.s(R.string.player_shuffled_song_count_format, any()) } just Runs
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            every { player.mediaItemCount } returns 1
            every { player.launchForcePlayAtIndex(any(), 0, any(), any()) } answers {
                lastArg<() -> Unit>()()
                CompletableDeferred(Unit)
            }

            Shuffler.play(binder, listOf(mediaItem("same"), mediaItem("same")))

            verify(exactly = 1) { ToastRelay.s(R.string.player_shuffled_song_count_format, 1) }
        }

        @Test
        fun guestLockAcquiredBeforePublicationSuppressesShuffleSuccess() {
            every { sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            every { sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            every { sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name) } returns DislikeMode.Disabled.name
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            every { player.launchForcePlayAtIndex(any(), 0, any(), any()) } answers {
                listenTogetherGuestLock.value = true
                try {
                    if (arg<() -> Boolean>(invocation.args.lastIndex - 1)()) lastArg<() -> Unit>()()
                } finally {
                    listenTogetherGuestLock.value = false
                }
                CompletableDeferred(Unit)
            }

            var applied = false
            var completed = false
            Shuffler.play(binder, mediaItems(5), onQueueApplied = { applied = true }, onComplete = { completed = true })

            assertFalse(applied)
            assertTrue(completed)
            verify(exactly = 0) { binder.stopRadio() }
        }

        @Test
        fun `onComplete fires only after radio stops and the prepared queue is applied`() {
            every {
                sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            val events = mutableListOf<String>()
            every { binder.stopRadio() } answers { events.add("stopRadio") }
            every { player.launchForcePlayAtIndex(any(), 0, any(), any()) } answers {
                if (arg<() -> Boolean>(invocation.args.lastIndex - 1)()) {
                    events.add("apply queue")
                    lastArg<() -> Unit>()()
                }
                CompletableDeferred(Unit)
            }

            Shuffler.play(binder, mediaItems(5), onComplete = { events.add("onComplete") })

            assertEquals(listOf("stopRadio", "apply queue", "onComplete"), events)
        }

        @Test
        fun `play returns before onComplete fires when dispatched on a real background dispatcher`() {
            val testDispatcher = StandardTestDispatcher()
            Shuffler.backgroundDispatcher = testDispatcher
            every {
                sharedPreferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            every {
                sharedPreferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)
            } returns DislikeMode.Disabled.name
            mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
            every { player.launchForcePlayAtIndex(any(), 0, any(), any()) } answers {
                if (arg<() -> Boolean>(invocation.args.lastIndex - 1)()) lastArg<() -> Unit>()()
                CompletableDeferred(Unit)
            }
            var completed = false

            Shuffler.play(binder, mediaItems(5), onComplete = { completed = true })
            assertFalse(completed, "onComplete must not fire before play()'s background work has actually run")

            testDispatcher.scheduler.advanceUntilIdle()
            assertTrue(completed, "onComplete must fire once the dispatched work has actually completed")
            verify { binder.stopRadio() }
        }

        @Test
        fun `onComplete still fires when a dislike-filter DB lookup throws, with filtering left at its default-enabled setting`() {
            mockkObject(Database)
            val songTable = mockk<SongTable>()
            every { Database.songTable } returns songTable
            coEvery { songTable.getAllDislikedIds() } throws RuntimeException("DB unavailable")
            var completed = false

            Shuffler.play(binder, mediaItems(5), onComplete = { completed = true })

            assertTrue(completed, "onComplete must still fire when filtering throws, or callers' loading flags stay stuck forever")
            verify { Toaster.e(R.string.player_no_song_found) }
            verify(exactly = 0) { binder.stopRadio() }
        }
    }

    @Nested
    inner class PlaySongs {
        @Test
        fun `empty song list shows info toast`() {
            Shuffler.play(binder, emptyList<MediaItem>())

            verify { Toaster.i(R.string.player_shuffle_empty_message) }
        }

        @Test
        fun `empty song list does not stop radio`() {
            Shuffler.play(binder, emptyList<MediaItem>())

            verify(exactly = 0) { binder.stopRadio() }
        }
    }

    @Nested
    inner class Queue {
        @Test
        fun `empty player does nothing`() {
            every { player.currentMediaItemIndex } returns 0
            every { player.mediaItemCount } returns 0

            Shuffler.queue(player)

            verify(exactly = 0) { player.addMediaItems(any<List<MediaItem>>()) }
            verify(exactly = 0) { player.removeMediaItems(any<Int>(), any<Int>()) }
        }

        @Test
        fun `single item does nothing`() {
            every { player.currentMediaItemIndex } returns 0
            every { player.mediaItemCount } returns 1

            Shuffler.queue(player)

            verify(exactly = 0) { player.addMediaItems(any<List<MediaItem>>()) }
        }

        @Test
        fun `no toast for empty player`() {
            every { player.currentMediaItemIndex } returns 0
            every { player.mediaItemCount } returns 0

            Shuffler.queue(player)

            verify(exactly = 0) { Toaster.s(any<Int>(), any()) }
        }

        @Test
        fun `no toast for single item`() {
            every { player.currentMediaItemIndex } returns 0
            every { player.mediaItemCount } returns 1

            Shuffler.queue(player)

            verify(exactly = 0) { Toaster.s(any<Int>(), any()) }
        }

        @Test
        fun `exception shows error toast`() {
            every { player.currentMediaItemIndex } throws RuntimeException("player error")

            Shuffler.queue(player)

            verify { Toaster.e(R.string.player_no_song_found) }
        }
    }

    @Nested
    inner class Shuffle {
        @Test
        fun `empty list returns empty`() {
            val result: List<Int> = Shuffler.shuffle(emptyList())

            assertEquals(emptyList<Int>(), result)
        }

        @Test
        fun `single element returns same`() {
            val result = Shuffler.shuffle(listOf(42))

            assertEquals(listOf(42), result)
        }

        @Test
        fun `preserves all elements`() {
            val list = (1..100).toList()

            val result = Shuffler.shuffle(list)

            assertEquals(list.size, result.size)
            assertEquals(list.toSet(), result.toSet())
        }

        @Test
        fun `works with strings`() {
            val list = listOf("a", "b", "c", "d", "e")

            val result = Shuffler.shuffle(list)

            assertEquals(list.toSet(), result.toSet())
        }

        @Test
        fun `works with media items`() {
            val list = mediaItems(10)

            val result = Shuffler.shuffle(list)

            assertEquals(list.size, result.size)
            assertEquals(list.map { it.mediaId }.toSet(), result.map { it.mediaId }.toSet())
        }

        @Test
        fun `does not mutate original`() {
            val list = mutableListOf(1, 2, 3, 4, 5)
            val copy = list.toList()

            Shuffler.shuffle(list)

            assertEquals(copy, list)
        }
    }
}
