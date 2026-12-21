package app.n_zik.android.app.intents.reminders

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.MainActivity
import app.n_zik.android.feature.rewind.screen.RewindReminderWorker
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.app.intents.entry.intent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
internal class MainActivityRewindDeepLinkLifecycleTest : MainActivityRewindDeepLinkLifecycleTestBase() {
    @Test
    fun appOff_coldStartWithReminderExtrasAcceptsTheDeckTargetRecordsTheMarkerAndStripsTheExtras() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, deckIntent(2026, 9))
            .create()
            .get()
        assertEquals(2026 to 9, activity.rewindDeckTarget)
        assertEquals(
            202609,
            DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        )
        assertFalse(activity.intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
        assertFalse(activity.intent.hasExtra(RewindReminderWorker.EXTRA_DECK_MONTH))
    }

    @Test
    fun appOff_coldStartWithYearlyReminderExtrasAcceptsTheYearlyTarget() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, yearlyDeckIntent(2026))
            .create()
            .get()
        assertEquals(2026 to 0, activity.rewindDeckTarget)
        assertEquals(
            202600,
            DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        )
    }

    @Test
    fun appOff_coldStartWithAnAlreadyConsumedDeckTargetIsRejected() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DataStoreUtils.saveInt(context, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 202609)
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, deckIntent(2026, 9))
            .create()
            .get()
        assertNull(activity.rewindDeckTarget)
        assertEquals(
            202609,
            DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        )
        // The rejected intent must not keep its extras alive for a later re-delivery either.
        assertFalse(activity.intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
    }

    @Test
    fun appOff_coldStartWithASubsequentCycleTargetIsAcceptedDespiteThePreviousCycleMarker() {
        // Last month's task still carries last month's launch intent: this month's tap
        // must still open (the marker rejects only the exact target already consumed).
        val context = ApplicationProvider.getApplicationContext<Context>()
        DataStoreUtils.saveInt(context, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 202608)
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, deckIntent(2026, 9))
            .create()
            .get()
        assertEquals(2026 to 9, activity.rewindDeckTarget)
        assertEquals(
            202609,
            DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        )
    }

    @Test
    fun appOff_iconLaunchWithoutRewindExtrasLeavesNoTargetAndNoMarker() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN))
            .create()
            .get()
        assertNull(activity.rewindDeckTarget)
        assertNull(activity.rewindPlaylistTarget)
        assertEquals(0, DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0))
        assertEquals(
            0L,
            DataStoreUtils.getLong(activity, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 0L)
        )
    }

    @Test
    fun appOn_warmStartOnNewIntentAcceptsTheDeckTargetRecordsTheMarkerAndStripsTheExtras() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(deckIntent(2026, 9))
        val activity = controller.get()
        assertEquals(2026 to 9, activity.rewindDeckTarget)
        assertEquals(
            202609,
            DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        )
        assertFalse(activity.intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
    }

    @Test
    fun appOn_warmStartWithAnAlreadyConsumedDeckTargetIsRejected() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DataStoreUtils.saveInt(context, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 202609)
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(deckIntent(2026, 9))
        val activity = controller.get()
        assertNull(activity.rewindDeckTarget)
        assertFalse(activity.intent.hasExtra(RewindReminderWorker.EXTRA_DECK_YEAR))
    }

    @Test
    fun appOff_coldStartWithPlaylistDeepLinkAcceptsThePlaylistTargetRecordsTheMarkerAndStripsTheExtras() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, playlistIntent(42L))
            .create()
            .get()
        assertEquals(42L, activity.rewindPlaylistTarget?.notificationPlaylistId)
        assertEquals(
            42L,
            DataStoreUtils.getLong(activity, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 0L)
        )
        assertFalse(activity.intent.hasExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID))
    }

    @Test
    fun appOff_coldStartWithAnAlreadyOpenedPlaylistIsRejected() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DataStoreUtils.saveLong(context, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 42L)
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, playlistIntent(42L))
            .create()
            .get()
        assertNull(activity.rewindPlaylistTarget)
        assertFalse(activity.intent.hasExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID))
    }

    @Test
    fun appOn_warmStartOnNewIntentAcceptsThePlaylistTarget() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(playlistIntent(42L))
        val activity = controller.get()
        assertEquals(42L, activity.rewindPlaylistTarget?.notificationPlaylistId)
        assertEquals(
            42L,
            DataStoreUtils.getLong(activity, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 0L)
        )
    }

    @Test
    fun appOn_warmStartWithAForeignNotificationDoesNotOpenDeckOrPlaylist() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(Intent().setAction(Intent.ACTION_VIEW))
        val activity = controller.get()
        assertNull(activity.rewindDeckTarget)
        assertNull(activity.rewindPlaylistTarget)
        assertEquals(0, DataStoreUtils.getInt(activity, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0))
        assertEquals(
            0L,
            DataStoreUtils.getLong(activity, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 0L)
        )
    }

    @Test
    fun appOn_aForeignNotificationDoesNotClobberAStillPendingDeckTarget() {
        val controller = Robolectric
            .buildActivity(MainActivity::class.java, deckIntent(2026, 9))
            .create()
        assertEquals(2026 to 9, controller.get().rewindDeckTarget)
        controller.newIntent(Intent().setAction(Intent.ACTION_VIEW))
        assertEquals(2026 to 9, controller.get().rewindDeckTarget)
    }
}
