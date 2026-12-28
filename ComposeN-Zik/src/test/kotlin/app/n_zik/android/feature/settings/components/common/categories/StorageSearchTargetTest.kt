package app.n_zik.android.feature.settings.components.common.categories

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StorageSearchTargetTest {
    @Test
    fun `a stale link never opens a new generation of the profile`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val registry = SettingsTargetRegistry()
        val key = "data.cache.size"
        val owner = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        assertFalse(registry.prepareStorageSearch(context, key, listOf(key, owner.generation + "-old", owner.id), false))
        assertNull(registry.storageEntryTarget)
        assertNull(registry.storageProfileTarget)
        assertTrue(registry.prepareStorageSearch(context, key, listOf(key, owner.generation, owner.id), false))
        assertEquals(owner, registry.storageProfileTarget)
        assertEquals(key, registry.storageEntryTarget)
    }

    @Test
    fun `only profile routes select storage and cleanup retains its own sheet`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        val registry = SettingsTargetRegistry()
        val key = "storage.breakdown"
        assertTrue(registry.prepareStorageSearch(context, key, listOf(key), false))
        assertNull(registry.storageProfileTarget)
        assertNull(registry.storageEntryTarget)
        assertTrue(registry.prepareStorageSearch(context, key, listOf(key, owner.generation, owner.id), true))
        assertEquals(owner, registry.storageProfileTarget)
        assertNull(registry.storageEntryTarget)
        for (entry in listOf("data.cache.size", "embedded.auto_backup.interval", "other.on_device.scan")) {
            val active = SettingsTargetRegistry()
            assertTrue(active.prepareStorageSearch(context, entry, listOf(entry), false))
            assertEquals(owner, active.storageProfileTarget)
            assertEquals(entry, active.storageEntryTarget)
        }
    }
}
