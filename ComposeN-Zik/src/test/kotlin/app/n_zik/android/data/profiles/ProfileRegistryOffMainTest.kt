package app.n_zik.android.data.profiles

import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.parseProfileEntries
import app.n_zik.android.data.profiles.preferences.profileDisplayNameKey
import app.n_zik.android.data.profiles.runtime.executeRegisteredProfileSwitch
import app.n_zik.android.data.profiles.storage.invalidateProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity

class ProfileRegistryOffMainTest {
    @TempDir
    lateinit var files: File

    private val registry get() = files.resolve(PROFILE_NAMES_FILE_NAME)
    private val preferences = ConcurrentHashMap<String, String>()
    private val commitThreads = CopyOnWriteArrayList<Thread>()
    private var failNextCommit = false

    @Test
    fun `concurrent creates validate the live registry and commit off the caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val context = context()
        val changes = listOf("New Profile", " new profile ").map { name ->
            async { ProfileRegistry.add(context, name, "Base") }
        }.awaitAll()

        val saved = changes.filterIsInstance<ProfileNameChange.Saved>().single()
        assertTrue(saved.id.startsWith("profile-"))
        assertEquals(1, changes.count { it == ProfileNameChange.InvalidName })
        val displayName = checkNotNull(preferences[profileDisplayNameKey(saved.id)])
        assertEquals(listOf(saved.id to displayName), parseProfileEntries(registry.readText()))
        assertNotEquals(caller, commitThreads.single())
    }

    @Test
    fun `rename checks the confirmation owner after deletion and recreation`() = runBlocking {
        val context = context()
        registry.writeText("work")
        val original = checkNotNull(profileStorageIdentity(context, "work"))
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            invalidateProfileStorageIdentity(context, "work")
            registry.writeText("")
        }
        assertEquals(ProfileNameChange.MissingProfile, ProfileRegistry.rename(context, original, "Other", "Base"))
        assertEquals("", registry.readText())
        assertNull(preferences[profileDisplayNameKey("work")])

        registry.writeText("work\tRecreated")
        preferences[profileDisplayNameKey("work")] = "Recreated"
        assertEquals(false, executeRegisteredProfileSwitch(original, context))
        assertEquals(ProfileNameChange.MissingProfile, ProfileRegistry.rename(context, original, "Other", "Base"))
        assertEquals("work\tRecreated", registry.readText())
        assertEquals("Recreated", preferences[profileDisplayNameKey("work")])
    }

    @Test
    fun `rename preserves legacy ids and the implicit base and rejects a stale account selection`() = runBlocking {
        val context = context()
        registry.writeText("work\ntravel")
        preferences[activeProfileKey] = DEFAULT_PROFILE_ID
        val base = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        val work = checkNotNull(profileStorageIdentity(context, "work"))

        assertEquals(ProfileNameChange.Unchanged, ProfileRegistry.rename(context, base, " Base ", "Base"))
        assertNull(preferences[profileDisplayNameKey(DEFAULT_PROFILE_ID)])
        assertEquals(ProfileNameChange.MissingProfile, ProfileRegistry.rename(context, work, "Other", "Base", requireSelected = true))
        assertEquals(ProfileNameChange.InvalidName, ProfileRegistry.rename(context, work, " default ", "Base"))
        assertEquals(ProfileNameChange.Saved("work"), ProfileRegistry.rename(context, work, " Other ", "Base"))
        assertEquals(listOf("work" to "Other", "travel" to ""), parseProfileEntries(registry.readText()))
        assertEquals("Other", preferences[profileDisplayNameKey("work")])
        assertEquals(DEFAULT_PROFILE_ID, preferences[activeProfileKey])
        assertEquals(work, profileStorageIdentity(context, "work"))
    }

    @Test
    fun `a rename recovers an interrupted archive publication before saving the new name`() = runBlocking {
        val context = context()
        registry.writeText("work\tFrom archive")
        preferences[profileDisplayNameKey("work")] = "Before import"
        val owner = checkNotNull(profileStorageIdentity(context, "work"))
        val pendingNames = files.resolve(ProfileStateArchive.PENDING_NAMES_FILE)
        DataOutputStream(pendingNames.outputStream()).use { marker ->
            marker.writeBoolean(false)
            marker.writeInt(1)
            marker.writeUTF("work")
            marker.writeUTF("From archive")
            marker.writeInt(0)
        }

        assertEquals(ProfileNameChange.Saved("work"), ProfileRegistry.rename(context, owner, "After import", "Base"))
        assertTrue(!pendingNames.exists())
        assertEquals("After import", preferences[profileDisplayNameKey("work")])
        assertEquals(listOf("work" to "After import"), parseProfileEntries(registry.readText()))
    }

    @Test
    fun `write errors preserve the existing registry and the previously saved names`() {
        val context = context()
        registry.writeText("work\tBefore")
        preferences[profileDisplayNameKey("work")] = "Before"
        val work = checkNotNull(profileStorageIdentity(context, "work"))
        failNextCommit = true

        assertThrows(IOException::class.java) {
            runBlocking { ProfileRegistry.rename(context, work, "After", "Base") }
        }
        assertEquals("Before", preferences[profileDisplayNameKey("work")])
        assertEquals("work\tBefore", registry.readText())

        assertTrue(files.resolve("$PROFILE_NAMES_FILE_NAME.tmp").mkdir())
        assertThrows(IOException::class.java) {
            runBlocking { ProfileRegistry.rename(context, work, "After", "Base") }
        }
        assertThrows(IOException::class.java) {
            runBlocking { ProfileRegistry.add(context, "New", "Base") }
        }
        assertEquals(mapOf(profileDisplayNameKey("work") to "Before"), preferences)
        assertEquals("work\tBefore", registry.readText())
    }

    @Test
    fun `a refused deletion keeps the selected profile registered`() = runBlocking {
        val context = context()
        registry.writeText("work")
        preferences[activeProfileKey] = "work"
        val work = checkNotNull(profileStorageIdentity(context, "work"))

        assertEquals(false, ProfileRegistry.delete(context, work))
        assertEquals("work", registry.readText())
        assertEquals("work", preferences[activeProfileKey])
    }

    private fun context(): Context {
        val context = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        every { context.filesDir } returns files
        every { context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE) } returns prefs
        every { prefs.getString(any(), any()) } answers { preferences[firstArg<String>()] ?: secondArg<String?>() }
        every { prefs.edit() } answers {
            val editor = mockk<SharedPreferences.Editor>()
            val pending = mutableMapOf<String, String?>()
            every { editor.putString(any(), any()) } answers {
                pending[firstArg()] = secondArg()
                editor
            }
            every { editor.remove(any()) } answers {
                pending[firstArg()] = null
                editor
            }
            every { editor.commit() } answers {
                commitThreads += Thread.currentThread()
                pending.forEach { (key, value) ->
                    if (value == null) preferences.remove(key) else preferences[key] = value
                }
                (!failNextCommit).also { failNextCommit = false }
            }
            editor
        }
        return context
    }
}
