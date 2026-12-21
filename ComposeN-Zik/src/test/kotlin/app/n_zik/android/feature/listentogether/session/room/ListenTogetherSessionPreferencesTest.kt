package app.n_zik.android.feature.listentogether.session.room

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient.Companion.PREF_BLOCKED_USERS

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ListenTogetherSessionPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `blocked usernames survive reload in the existing storage format`() {
        DataStoreUtils.saveString(context, PREF_BLOCKED_USERS, """["guest-one","guest-two","guest-two"]""")
        val preferences = ListenTogetherSessionPreferences(context)
        preferences.loadBlockedUsernames { throw it }
        assertEquals(setOf("guest-one", "guest-two"), preferences.blockedUsernames.value)

        preferences.blockUser("guest-three")
        preferences.blockUser("guest-three")
        preferences.unblockUser("guest-one")
        preferences.saveBlockedUsernames { throw it }
        preferences.clear()
        assertEquals("""["guest-two","guest-three"]""", DataStoreUtils.getString(context, PREF_BLOCKED_USERS))

        val reloaded = ListenTogetherSessionPreferences(context)
        reloaded.loadBlockedUsernames { throw it }
        assertEquals(setOf("guest-two", "guest-three"), reloaded.blockedUsernames.value)
    }
}
