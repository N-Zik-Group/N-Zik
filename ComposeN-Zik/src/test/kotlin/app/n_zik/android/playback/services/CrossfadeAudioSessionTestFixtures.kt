package app.n_zik.android.playback.services

import android.media.audiofx.AudioEffect
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.every
import io.mockk.mockk
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.models.Song

internal object CrossfadeAudioSessionTestFixtures {
    /** Follow the actual session facades instead of treating a setter call as a completed bind. */
    fun underlyingPlayer(player: Player): Player = when (player) {
        is ForwardingPlayer -> underlyingPlayer(player.wrappedPlayer)
        is SeekCoalescingPlayer -> underlyingPlayer(
            SeekCoalescingPlayer::class.java.getDeclaredField("upstream")
                .apply { isAccessible = true }.get(player) as Player
        )
        else -> player
    }

    fun stubPreparedMarkerReads(vararg songs: Song) {
        mockkObject(Database)
        val table = mockk<SongTable>()
        every { Database.songTable } returns table
        coEvery { table.findByIdsDirect(any()) } answers {
            val ids = firstArg<List<String>>()
            songs.filter { it.id in ids }
        }
        coEvery { Database.awaitWriteBatch<Boolean>(any(), any()) } coAnswers {
            secondArg<suspend Database.() -> Boolean>()(Database)
        }
    }

    fun events(event: Int) = Player.Events(FlagSet.Builder().add(event).build())

    fun open(id: Int) = AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION to id

    fun close(id: Int) = AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION to id

    fun field(name: String) = PlayerServiceModern::class.java.getDeclaredField(name).apply { isAccessible = true }
}
