package app.n_zik.android.playback.services.automotive.session.library

import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants

internal object AutoOfflineNavigationTestFixtures {
    fun assertSearch(commands: SessionCommands, online: Boolean) {
        assertTrue(commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
        assertTrue(commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT))
        assertEquals(online, commands.contains(AutoSessionConstants.CommandSearch))
        assertTrue(commands.contains(AutoSessionConstants.CommandToggleLike))
    }
}
