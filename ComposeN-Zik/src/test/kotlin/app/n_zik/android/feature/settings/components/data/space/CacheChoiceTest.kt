package app.n_zik.android.feature.settings.components.data.space

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CacheChoiceTest {
    private val preferences: SharedPreferences
        get() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("choice", Context.MODE_PRIVATE)

    @Test
    fun `a bounded download limit accepts equality and refuses to discard existing bytes`() {
        val size = ExoPlayerDiskDownloadCacheMaxSize.`32MB`
        val prefs = preferences
        assertEquals(CacheSaveResult.Saved, prefs.saveCacheChoice("limit", size) { size.bytes })
        assertEquals(CacheSaveResult.LimitBlocked, prefs.saveCacheChoice("limit", size) { size.bytes + 1 })
        val disabled = ExoPlayerDiskDownloadCacheMaxSize.Disabled
        assertEquals(CacheSaveResult.LimitBlocked, prefs.saveCacheChoice("limit", disabled) { 1L })
        assertEquals(size.name, prefs.getString("limit", null))
        assertEquals(CacheSaveResult.Saved, prefs.saveCacheChoice("limit", disabled) { 0L })
        assertEquals(disabled.name, prefs.getString("limit", null))
    }

    @Test
    fun `image settings and unbounded limits never scan downloads`() {
        val prefs = preferences
        assertEquals(CacheSaveResult.Saved, prefs.saveCacheChoice("image", true) { error("Unexpected scan") })
        assertTrue(prefs.getBoolean("image", false))
        val unlimited = ExoPlayerDiskDownloadCacheMaxSize.Unlimited
        assertEquals(CacheSaveResult.Saved, prefs.saveCacheChoice("limit", unlimited) { error("Unexpected scan") })
        assertEquals(unlimited.name, prefs.getString("limit", null))
    }

    @Test
    fun `failed commits undo both parts of custom sizes and restore absent values`() {
        val prefs = preferences
        assertTrue(prefs.edit().putString("mode", "prior").putInt("size", 64).putBoolean("image", true).commit())
        val failing = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val delegate = prefs.edit()
                return object : SharedPreferences.Editor by delegate {
                    override fun commit(): Boolean {
                        delegate.commit()
                        return false
                    }
                }
            }
        }
        val mode = ExoPlayerDiskCacheMaxSize.Custom
        assertEquals(CacheSaveResult.Failed, failing.saveCacheChoice("mode", mode, "size" to 96) { error("Scan") })
        assertEquals("prior", prefs.getString("mode", null))
        assertEquals(64, prefs.getInt("size", -1))
        assertEquals(CacheSaveResult.Failed, failing.saveCacheChoice("absent", mode, "new" to 96) { error("Scan") })
        assertFalse(prefs.contains("absent"))
        assertFalse(prefs.contains("new"))
        assertEquals(CacheSaveResult.Failed, failing.saveCacheChoice("image", false) { error("Scan") })
        assertTrue(prefs.getBoolean("image", false))
    }
}
