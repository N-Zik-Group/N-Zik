package app.n_zik.android.feature.settings.components.data.space

import java.io.File
import java.io.IOException
import java.util.UUID

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.parseProfileEntries
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.invalidateProfileStorageIdentity

class StorageProfileSnapshotTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context = mockk<Context>()
    private lateinit var files: File
    private lateinit var registry: File

    @Before
    fun setUp() {
        files = temporary.root.canonicalFile
        registry = files.resolve(PROFILE_NAMES_FILE_NAME)
        every { context.filesDir } returns files
    }

    @Test
    fun `each lock parses the registry once and retains only ordered safe identities`() {
        val contents = "travel\tTrip\n../bad\ndefault\n__reserved\nhome\ntravel\tDuplicate"
        registry.writeText(contents)
        val generation = UUID.randomUUID().toString()
        temporary.newFolder("profile-storage-generations").resolve("travel").writeText(generation)

        mockkStatic(::parseProfileEntries) {
            every { parseProfileEntries(any()) } answers {
                assertTrue(Thread.holdsLock(DatabaseRestoreJournal))
                callOriginal()
            }
            val snapshot = StorageProfileSnapshot(context, files)
            verify(exactly = 1) { parseProfileEntries(contents) }
            assertFalse(Thread.holdsLock(DatabaseRestoreJournal))
            assertEquals(
                listOf(
                    ProfileStorageIdentity(DEFAULT_PROFILE_ID, "legacy"),
                    ProfileStorageIdentity("travel", generation),
                    ProfileStorageIdentity("home", "legacy"),
                ),
                snapshot.identities.values.toList(),
            )
            assertEquals(true, snapshot.ifUnchanged { Thread.holdsLock(DatabaseRestoreJournal) })
            verify(exactly = 2) { parseProfileEntries(contents) }
        }
    }

    @Test
    fun `a missing registry leaves the base profile and changes invalidate the scan`() {
        val base = StorageProfileSnapshot(context, files)
        assertEquals(setOf(DEFAULT_PROFILE_ID), base.identities.keys)
        registry.writeText("home")
        assertNull(base.ifUnchanged { true })

        val populated = StorageProfileSnapshot(context, files)
        assertTrue(registry.delete())
        assertNull(populated.ifUnchanged { true })
    }

    @Test
    fun `a recreated profile invalidates the scan even when its ID stays registered`() {
        registry.writeText("home\ntravel")
        val snapshot = StorageProfileSnapshot(context, files)
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            invalidateProfileStorageIdentity(context, "travel")
        }
        assertNull(snapshot.ifUnchanged { true })
    }

    @Test
    fun `invalid and unreadable generation markers fail the check instead of becoming legacy`() {
        registry.writeText("travel")
        val snapshot = StorageProfileSnapshot(context, files)
        val marker = temporary.newFolder("profile-storage-generations").resolve("travel")
        marker.writeText("invalid")
        assertThrows(IllegalArgumentException::class.java) { StorageProfileSnapshot(context, files) }
        assertTrue(marker.delete())
        assertTrue(marker.mkdir())
        assertThrows(IOException::class.java) { snapshot.ifUnchanged { true } }
    }

    @Test
    fun `a registry outside the locked files directory cannot supply identities`() {
        val other = temporary.newFolder("other").canonicalFile
        other.resolve(PROFILE_NAMES_FILE_NAME).writeText("travel")
        assertThrows(IllegalArgumentException::class.java) { StorageProfileSnapshot(context, other) }
    }
}
