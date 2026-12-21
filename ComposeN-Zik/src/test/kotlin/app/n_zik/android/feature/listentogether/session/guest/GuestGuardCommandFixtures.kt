package app.n_zik.android.feature.listentogether.session.guest

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk

@UnstableApi
internal object GuestGuardCommandFixtures {
    /** Records command mutations while Robolectric initializes Android-backed Media3 defaults. */
    class CommandsStub(
        val upstream: Player.Commands,
        val builder: Player.Commands.Builder,
        val built: Player.Commands,
    )

    fun commandsStub(): CommandsStub {
        val builder = mockk<Player.Commands.Builder>(relaxed = true)
        val upstreamCommands = mockk<Player.Commands>(relaxed = true)
        val built = mockk<Player.Commands>(relaxed = true)
        every { upstreamCommands.contains(any()) } returns true
        every { upstreamCommands.buildUpon() } returns builder
        every { builder.addAllCommands() } returns builder
        every { builder.remove(any()) } returns builder
        every { builder.build() } returns built
        return CommandsStub(upstreamCommands, builder, built)
    }
}
