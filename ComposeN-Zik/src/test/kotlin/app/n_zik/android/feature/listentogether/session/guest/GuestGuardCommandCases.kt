package app.n_zik.android.feature.listentogether.session.guest

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import app.n_zik.android.feature.listentogether.session.guest.GuestGuardCommandFixtures.commandsStub
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

@UnstableApi
internal object GuestGuardCommandCases {
    fun `locked available commands strip the guest-blocked commands from the builder`(upstream: Player, guard: ListenTogetherGuestGuardPlayer) {
        val stub = commandsStub()
        every { upstream.getAvailableCommands() } returns stub.upstream
        listenTogetherGuestLock.value = true

        val commands = guard.getAvailableCommands()

        assertSame(stub.built, commands)
        // Every guest-blocked command (AD-2/AD-6) is stripped exactly once…
        ListenTogetherGuestGuardPlayer.GUEST_LOCKED_HIDDEN_COMMANDS.forEach { command ->
            verify(exactly = 1) { stub.builder.remove(command) }
        }
        // …while play/pause and prepare (guest-allowed) are never stripped.
        verify(exactly = 0) { stub.builder.remove(Player.COMMAND_PLAY_PAUSE) }
        verify(exactly = 0) { stub.builder.remove(Player.COMMAND_PREPARE) }
    }

    fun `unlocked available commands keep every transport command`(upstream: Player, guard: ListenTogetherGuestGuardPlayer) {
        val stub = commandsStub()
        every { upstream.getAvailableCommands() } returns stub.upstream
        listenTogetherGuestLock.value = false

        val commands = guard.getAvailableCommands()

        assertSame(stub.built, commands)
        // Unlocked: nothing is stripped - the full command set is forwarded as-is.
        verify(exactly = 0) { stub.builder.remove(any()) }
    }

    fun `locked isCommandAvailable denies blocked commands only`(upstream: Player, guard: ListenTogetherGuestGuardPlayer) {
        every { upstream.isCommandAvailable(any()) } returns true
        listenTogetherGuestLock.value = true

        assertFalse(guard.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(guard.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE))
        assertFalse(guard.isCommandAvailable(Player.COMMAND_STOP))
        assertTrue(guard.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
        assertTrue(guard.isCommandAvailable(Player.COMMAND_SET_VOLUME))
    }

    fun `announceAvailableCommandsChanged notifies registered listeners with the guarded commands`(upstream: Player, guard: ListenTogetherGuestGuardPlayer) {
        val stub = commandsStub()
        every { upstream.getAvailableCommands() } returns stub.upstream
        listenTogetherGuestLock.value = true
        val listener = mockk<Player.Listener>()

        guard.addListener(listener)
        guard.announceAvailableCommandsChanged()

        // The listener receives the exact commands object the guard built (the guarded set).
        verify { listener.onAvailableCommandsChanged(stub.built) }

        guard.removeListener(listener)
        guard.announceAvailableCommandsChanged()
        verify(exactly = 1) { listener.onAvailableCommandsChanged(any()) }
    }
}
