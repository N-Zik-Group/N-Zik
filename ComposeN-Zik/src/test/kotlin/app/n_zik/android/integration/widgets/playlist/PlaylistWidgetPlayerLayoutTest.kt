package app.n_zik.android.integration.widgets.playlist

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.integration.widgets.playback.WidgetPlaybackSnapshot
import app.n_zik.android.integration.widgets.playback.setWidgetPlaybackTiming

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 33], application = Application::class)
class PlaylistWidgetPlayerLayoutTest {
    @Test
    fun playerSectionKeepsRemoteViewsActionsAndTimingTargets() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val play = PendingIntent.getBroadcast(
            context,
            1,
            Intent("app.n_zik.android.test.WIDGET_PLAY").setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val views = RemoteViews(context.packageName, R.layout.widget_playlist)
        views.setTextViewText(R.id.widget_playlist_song_title, "Widget title")
        views.setOnClickPendingIntent(R.id.widget_playlist_play_pause_container, play)

        val root = views.apply(context, FrameLayout(context))
        val player = root.findViewById<View>(R.id.widget_playlist_player_section)
        assertEquals("Widget title", player.findViewById<TextView>(R.id.widget_playlist_song_title).text.toString())
        assertTrue(player.findViewById<View>(R.id.widget_playlist_play_pause_container).isClickable)
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_playlist_quick_picks_section).visibility)

        val timing = RemoteViews(context.packageName, R.layout.widget_playlist)
        timing.setWidgetPlaybackTiming(
            WidgetPlaybackSnapshot(100_000, 25_000, SystemClock.elapsedRealtime(), isPlaying = false),
            R.id.widget_playlist_chronometer,
            R.id.widget_playlist_progress_fill,
        )
        timing.reapply(context, root)
        assertEquals("00:25", player.findViewById<Chronometer>(R.id.widget_playlist_chronometer).text.toString())
        assertEquals(2_500, player.findViewById<ImageView>(R.id.widget_playlist_progress_fill).drawable.level)
    }
}
