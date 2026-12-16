package app.n_zik.android.components.ui.screens.rescue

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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class RescueThemeGrantTest {
    private val recent by lazy {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("recent", Context.MODE_PRIVATE)
    }
    private val grants = mutableMapOf<String, Long>()
    private val released = mutableListOf<String>()

    private fun save(uri: String, profile: String = "one", prefs: SharedPreferences = recent) =
        rememberRescueExport(prefs, profile, uri, grants::get, take = {
            if (uri == "denied") throw SecurityException()
            check(grants.put(uri, 10L) == null)
        }, release = {
            released += it
            grants.remove(it)
        })

    @Test
    fun `release owned read access only after the final profile replaces it`() {
        assertTrue(save("a"))
        assertTrue(save("a"))
        assertTrue(save("a", "two"))
        assertTrue(save("b"))
        assertTrue(released.isEmpty())
        assertTrue(save("b", "two"))
        assertEquals(listOf("a"), released)
    }

    @Test
    fun `preexisting and reacquired grants stay untouched`() {
        grants["a"] = 1L
        assertTrue(save("a"))
        assertTrue(save("b"))
        grants["b"] = 11L
        assertTrue(save("c"))
        assertTrue(released.isEmpty())
    }

    @Test
    fun `failed saves and refused grants preserve the previous export`() {
        assertTrue(save("a"))
        assertFalse(save("denied"))
        val failing = object : SharedPreferences by recent {
            override fun edit(): SharedPreferences.Editor {
                val editor = recent.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun putString(key: String, value: String?): SharedPreferences.Editor {
                        editor.putString(key, value)
                        return this
                    }
                    override fun commit(): Boolean {
                        editor.apply()
                        return false
                    }
                }
            }
        }
        assertFalse(save("b", prefs = failing))
        assertEquals("a", recent.getString("one", null))
        assertEquals(listOf("b"), released)
        assertTrue(save("c"))
        assertEquals(listOf("b", "a"), released)
    }
}
