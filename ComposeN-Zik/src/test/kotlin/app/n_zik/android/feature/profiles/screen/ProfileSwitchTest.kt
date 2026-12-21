package app.n_zik.android.feature.profiles.screen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.core.notifications.profileChannelIds
import app.n_zik.android.data.profiles.runtime.executeProfileSwitch
import app.n_zik.android.data.profiles.runtime.executeRegisteredProfileSwitch
import app.n_zik.android.data.profiles.storage.selectColdStorageProfile
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileLastUsed
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.preferences.writeProfileEntries

/**
 * Pins the profile switch wiring (spec per-profile-notifications, CAP-3 — the call-sites, not
 * the helpers): [executeProfileSwitch] cancels the notifications pending on the channels of the
 * profile LEFT (captured before the switch, so the destination can never drift into the cancel
 * target), moves the active slot, and ensures the incoming profile's 6 channels exist.
 *
 * The process exit is asserted NOT to happen here on purpose: it lives in the dialog's
 * onConfirm (the test JVM would die otherwise — Robolectric does not intercept System.exit).
 *
 * Robolectric provides the real framework plumbing (NotificationManager, SharedPreferences).
 * The encrypted-prefs commit is stubbed — EncryptedSharedPreferences needs the AndroidKeyStore,
 * which is unavailable on the Robolectric JVM (the documented constraint, see
 * RewindPlaylistWorkersTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProfileSwitchTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun clearMocks() {
        unmockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
    }

    @Test
    fun `removed profile cannot become active from an older card`() {
        setActiveProfile("work", context)
        context.writeProfileEntries(listOf("work" to "Work"))

        assertFalse(executeRegisteredProfileSwitch("removed", context))
        assertEquals("work", getActiveProfile(context))
    }

    @Test
    fun `switching profiles cancels the left profile notifications and ensures the incoming channels`() {
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        val openedProfiles = mutableListOf<String>()
        every { context.encryptedPreferences } answers {
            val activeProfile = getActiveProfile(context)
            openedProfiles += activeProfile
            context.getSharedPreferences("secure_preferences_$activeProfile", Context.MODE_PRIVATE)
        }
        openedProfiles.clear()

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel("rewind", "Rewind", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        // A pending notification on the OUTGOING profile's channel — it survives a process
        // death, so the switch must cancel it — and one on the base channel, which survives.
        nm.notify(1, Notification.Builder(context, "rewind_work").build())
        nm.notify(2, Notification.Builder(context, "rewind").build())
        setActiveProfile("work", context)

        assertTrue(executeProfileSwitch("home", context))

        assertEquals(listOf("work"), openedProfiles)
        // The "work" notification is gone; the base one survives.
        assertEquals(setOf(2), nm.activeNotifications.orEmpty().map { it.id }.toSet())
        // The active slot moved to the destination…
        assertEquals("home", getActiveProfile(context))
        // …and the incoming profile's 6 channels exist before the (caller's) process exit.
        profileChannelIds("home").forEach { assertNotNull(nm.getNotificationChannel(it)) }
    }

    @Test
    fun `failed warm switch keeps the outgoing profile notifications and services`() {
        setActiveProfile("work", context)
        context.writeProfileEntries(listOf("work" to "Work", "home" to "Home"))
        val failingContext = FailingProfileSelectionContext(context)
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { failingContext.encryptedPreferences } returns context.getSharedPreferences("secure-test", Context.MODE_PRIVATE)
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW))
        notifications.notify(1, Notification.Builder(context, "rewind_work").build())

        assertFalse(executeRegisteredProfileSwitch("home", failingContext))

        assertEquals(2, failingContext.selectionCommits)
        assertEquals("work", getActiveProfile(failingContext))
        assertEquals(setOf(1), notifications.activeNotifications.orEmpty().map { it.id }.toSet())
        assertEquals(0, failingContext.stoppedServices)
        assertNull(failingContext.profileLastUsed("home"))
        profileChannelIds("home").forEach { assertNull(notifications.getNotificationChannel(it)) }
    }

    @Test
    fun `failed cold selection restores an absent active profile slot`() {
        context.profilePreferences.edit().remove(activeProfileKey).commit()
        context.writeProfileEntries(listOf("home" to "Home"))
        val failingContext = FailingProfileSelectionContext(context)

        assertFalse(selectColdStorageProfile(failingContext, "home"))

        assertEquals(2, failingContext.selectionCommits)
        assertFalse(failingContext.profilePreferences.contains(activeProfileKey))
        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(failingContext))
    }

    @Test
    fun `an ordinary preference commit failure preserves the profile and can be retried`() {
        assertOutgoingStoreFailure(encrypted = false)
    }

    @Test
    fun `an encrypted preference commit failure preserves the profile and can be retried`() {
        assertOutgoingStoreFailure(encrypted = true)
    }

    @Test
    fun `an inaccessible encrypted store preserves the profile and can be retried`() {
        assertOutgoingStoreFailure(encrypted = true, accessError = IllegalStateException("Store unavailable"))
    }

    @Test
    fun `an outgoing store cancellation propagates before activation`() {
        setActiveProfile("work", context)
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { context.encryptedPreferences } throws CancellationException("Profile switch cancelled")

        assertThrows(CancellationException::class.java) { executeProfileSwitch("home", context) }

        assertEquals("work", getActiveProfile(context))
        assertNull(context.profileLastUsed("home"))
    }

    private fun assertOutgoingStoreFailure(encrypted: Boolean, accessError: Exception? = null) {
        setActiveProfile("work", context)
        context.writeProfileEntries(listOf("work" to "Work", "home" to "Home"))
        val secure = mockk<SharedPreferences>()
        val secureEditor = mockk<SharedPreferences.Editor>()
        every { secure.edit() } returns secureEditor
        var commitsSucceed = false
        var encryptedCommits = 0
        every { secureEditor.commit() } answers {
            encryptedCommits++
            !encrypted || commitsSucceed
        }
        var stoppedServices = 0
        val switchingContext = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val preferences = super.getSharedPreferences(name, mode)
                if (encrypted || name != "preferences_work") return preferences
                return object : SharedPreferences by preferences {
                    override fun edit(): SharedPreferences.Editor {
                        val editor = preferences.edit()
                        return object : SharedPreferences.Editor by editor {
                            override fun commit() = commitsSucceed && editor.commit()
                        }
                    }
                }
            }

            override fun stopService(name: Intent): Boolean {
                stoppedServices++
                return true
            }
        }
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { switchingContext.encryptedPreferences } answers {
            if (!commitsSucceed && accessError != null) throw accessError
            secure
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("rewind_work", "Rewind", NotificationManager.IMPORTANCE_LOW))
        notifications.notify(1, Notification.Builder(context, "rewind_work").build())

        assertFalse(executeRegisteredProfileSwitch("home", switchingContext))

        assertEquals("work", getActiveProfile(context))
        assertEquals(setOf(1), notifications.activeNotifications.orEmpty().map { it.id }.toSet())
        assertEquals(0, stoppedServices)
        assertEquals(if (encrypted && accessError == null) 1 else 0, encryptedCommits)
        assertNull(context.profileLastUsed("home"))
        profileChannelIds("home").forEach { assertNull(notifications.getNotificationChannel(it)) }

        commitsSucceed = true
        assertTrue(executeRegisteredProfileSwitch("home", switchingContext))

        assertEquals("home", getActiveProfile(context))
        assertEquals(2, stoppedServices)
        assertTrue(notifications.activeNotifications.orEmpty().isEmpty())
    }

    private class FailingProfileSelectionContext(base: Context) : ContextWrapper(base) {
        var stoppedServices = 0
            private set
        var selectionCommits = 0
            private set

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val preferences = super.getSharedPreferences(name, mode)
            if (name != "profile_preferences") return preferences
            return object : SharedPreferences by preferences {
                override fun edit(): SharedPreferences.Editor {
                    val editor = preferences.edit()
                    return object : SharedPreferences.Editor by editor {
                        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                            editor.putString(key, value)
                        }

                        override fun commit(): Boolean {
                            selectionCommits++
                            val committed = editor.commit()
                            // Android updates the in-memory value even if commit returns false.
                            return committed && selectionCommits > 1
                        }
                    }
                }
            }
        }

        override fun stopService(name: Intent): Boolean {
            stoppedServices++
            return true
        }
    }
}
