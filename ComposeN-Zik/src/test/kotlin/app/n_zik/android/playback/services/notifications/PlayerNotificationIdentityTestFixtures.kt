package app.n_zik.android.playback.services.notifications

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import app.n_zik.android.feature.player.options.NotificationButtons
import io.mockk.every
import io.mockk.mockk

internal object PlayerNotificationIdentityTestFixtures {
    fun fadePlayer(id: String, listeners: MutableList<Player.Listener>) = mockk<ExoPlayer>(relaxed = true) {
        every { audioSessionId } returns 77
        every { currentMediaItem } returns item(id)
        every { mediaMetadata } returns item(id).mediaMetadata
        every { volume } returns 0.8f
        every { playWhenReady } returns true
        every { repeatMode } returns Player.REPEAT_MODE_ALL
        every { shuffleModeEnabled } returns true
        every { playbackParameters } returns PlaybackParameters(1.5f)
        every { skipSilenceEnabled } returns true
        every { playbackState } returns Player.STATE_READY
        every { playerError } returns null
        // The fade loop gates its clock on actual audio flow, not just playWhenReady.
        every { isPlaying } returns true
        every { addListener(any()) } answers { listeners += firstArg<Player.Listener>(); Unit }
    }

    fun icon(buttons: List<CommandButton>, button: NotificationButtons): Int =
        buttons.single { it.sessionCommand == button.sessionCommand }.iconResId

    fun item(id: String): MediaItem = MediaItem.Builder().setMediaId(id).build()
}
