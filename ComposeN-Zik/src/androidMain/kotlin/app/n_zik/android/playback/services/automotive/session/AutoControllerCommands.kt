package app.n_zik.android.playback.services.automotive.session

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands

import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy

@UnstableApi
internal class AutoControllerCommands(private val accessPolicy: () -> AutoAccessPolicy) {
    private val connectionCommands = mutableMapOf<MediaSession.ControllerInfo, Pair<SessionCommands, Player.Commands>>()

    fun defaultsFor(session: MediaSession): SessionCommands =
        // Preserve the previous controller policy; the guarded player still limits commands.
        if (session is MediaLibrarySession) {
            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        } else {
            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
        }

    fun accept(
        controller: MediaSession.ControllerInfo,
        defaultSessionCommands: SessionCommands,
    ): MediaSession.ConnectionResult {
        val result = MediaSession.ConnectionResult.accept(
            defaultSessionCommands.buildUpon()
                .add(AutoSessionConstants.CommandToggleDownload)
                .add(AutoSessionConstants.CommandToggleLike)
                .add(AutoSessionConstants.CommandToggleShuffle)
                .add(AutoSessionConstants.CommandToggleRepeatMode)
                .add(AutoSessionConstants.CommandStartRadio)
                .add(AutoSessionConstants.CommandSearch)
                .add(AutoSessionConstants.CommandToggleDiscover)
                .add(AutoSessionConstants.CommandDislikeAlbum)
                .add(AutoSessionConstants.CommandDislikeArtist)
                .add(AutoSessionConstants.CommandRemoveContainerDislike)
                .build(),
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_STOP)
                .build()
        )
        connectionCommands[controller] = result.availableSessionCommands to result.availablePlayerCommands
        return MediaSession.ConnectionResult.accept(
            commandsForAccess(result.availableSessionCommands), result.availablePlayerCommands
        )
    }

    fun refresh(session: MediaLibrarySession) {
        connectionCommands.forEach { (controller, commands) ->
            session.setAvailableCommands(controller, commandsForAccess(commands.first), commands.second)
        }
    }

    fun remove(controller: MediaSession.ControllerInfo) {
        connectionCommands.remove(controller)
    }

    fun clear() {
        connectionCommands.clear()
    }

    private fun commandsForAccess(commands: SessionCommands): SessionCommands {
        val access = accessPolicy()
        return commands.buildUpon().apply {
            NETWORK_COMMANDS.filterNot { access.allowsCommand(it.customAction) }.forEach { remove(it) }
            if (!access.online) {
                remove(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH)
                remove(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
            }
        }.build()
    }

    private companion object {
        val NETWORK_COMMANDS = listOf(
            AutoSessionConstants.CommandToggleDownload,
            AutoSessionConstants.CommandStartRadio,
            AutoSessionConstants.CommandSearch,
            AutoSessionConstants.CommandToggleDiscover,
        )
    }
}
