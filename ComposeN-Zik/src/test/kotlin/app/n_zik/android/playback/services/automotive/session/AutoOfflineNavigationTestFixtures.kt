package app.n_zik.android.playback.services.automotive.session

import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal object AutoOfflineNavigationTestFixtures {
    fun assertSearch(commands: SessionCommands, online: Boolean) {
        assertEquals(online, commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
        assertEquals(online, commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT))
        assertEquals(online, commands.contains(AutoSessionConstants.CommandSearch))
        assertTrue(commands.contains(AutoSessionConstants.CommandToggleLike))
    }
}
