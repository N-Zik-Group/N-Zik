package app.n_zik.android.app.intents.reminders

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Before

import app.n_zik.android.feature.rewind.screen.RewindReminderWorker
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.settings.DataStoreUtils

internal abstract class MainActivityRewindDeepLinkLifecycleTestBase {
    protected fun deckIntent(year: Int, month: Int): Intent =
        Intent().apply {
            putExtra(RewindReminderWorker.EXTRA_DECK_YEAR, year)
            putExtra(RewindReminderWorker.EXTRA_DECK_MONTH, month)
        }

    protected fun yearlyDeckIntent(year: Int): Intent =
        Intent().apply { putExtra(RewindReminderWorker.EXTRA_DECK_YEAR, year) }

    protected fun playlistIntent(playlistId: Long): Intent =
        Intent().apply { putExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID, playlistId) }

    @Before
    fun resetConsumptionMarkers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DataStoreUtils.saveInt(context, DataStoreUtils.KEY_REWIND_DECK_LAST_CONSUMED, 0)
        DataStoreUtils.saveLong(context, DataStoreUtils.KEY_REWIND_PLAYLIST_LAST_CONSUMED, 0L)
    }
}
