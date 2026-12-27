package app.n_zik.android.playback.services.engine

import java.util.concurrent.TimeUnit

import android.os.Bundle
import android.os.Looper
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import timber.log.Timber

import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.playback.services.integrations.PlaybackDiscordPresence
import app.n_zik.android.playback.services.lifecycle.playbackField
import app.n_zik.android.playback.services.lifecycle.playbackServiceSpy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class PlaybackServiceTransitionDiagnosticsTest {
    @Test
    fun `automatic transition during projection samples the new position five seconds later`() {
        val service = playbackServiceSpy()
        val player = mockk<ExoPlayer>(relaxed = true)
        val lines = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (tag == "CrossfadeAudio") lines += message
            }
        }
        Timber.plant(tree)
        mockkStatic(::selfHealStaleDownloadEntry)
        try {
            service.player = player
            service.audioQualityFormat = AudioQualityFormat.Auto
            service.imageQualityFormat = ImageQualityFormat.Auto
            service.nzikRadio = mockk(relaxed = true)
            service.downloadCache = mockk(relaxed = true)
            every { selfHealStaleDownloadEntry(any(), any(), any()) } returns false
            every { service.updateDownloadedState() } returns Unit
            every { service.widgets } returns mockk(relaxed = true)
            every { service.boundaries } returns mockk(relaxed = true)
            every { service.preparation } returns mockk(relaxed = true)
            every { service.recovery } returns mockk(relaxed = true)
            playbackField(service.events, "discordPresence").set(service.events, mockk<PlaybackDiscordPresence>(relaxed = true))

            every { player.isPlaying } returns true
            every { player.playWhenReady } returns true
            every { player.playbackState } returns Player.STATE_READY
            every { player.currentTimeline } returns Timeline.EMPTY
            every { player.playerError } returns null
            every { player.audioSessionId } returns 42
            every { player.currentPosition } returns 90_000L
            service.players.crossfadeAudioDiagnostics.attach(player)
            val connection = MutableLiveData<Int>()
            service.routes.observeCarConnection(connection)
            connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(1, TimeUnit.SECONDS)

            // Mark the item as transient so the callback skips library persistence.
            val extras = Bundle().apply { putBoolean(ListenTogetherPlayerBridge.LISTEN_TOGETHER_EXTRA, true) }
            val item = MediaItem.Builder()
                .setMediaId("next")
                .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build())
                .build()
            every { player.currentMediaItem } returns item
            every { player.currentPosition } returns 125L
            val reason = Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            service.onMediaItemTransition(item, reason)
            val transition = lines.single { it.startsWith("event=MEDIA_TRANSITION_$reason ") }
            assertTrue(transition, "positionMs=125 " in transition)
            main.idleFor(4_999, TimeUnit.MILLISECONDS)
            assertTrue(lines.none { it.startsWith("event=PROJECTION_PROGRESS ") })
            every { player.currentPosition } returns 5_125L
            main.idleFor(1, TimeUnit.MILLISECONDS)
            val progress = lines.single { it.startsWith("event=PROJECTION_PROGRESS ") }
            assertTrue(progress, "positionMs=5125 " in progress)
            for (record in listOf(transition, progress)) {
                assertTrue(record, "projecting=true active=true activeSession=42" in record)
                assertTrue(record, "audible=unknown" in record)
            }
            assertEquals(item, service.currentMediaItem.value)
        } finally {
            service.routes.removeCarConnectionObserver()
            service.players.crossfadeAudioDiagnostics.detach(player)
            service.coroutineScope.cancel()
            unmockkStatic(::selfHealStaleDownloadEntry)
            Timber.uproot(tree)
        }
    }
}
