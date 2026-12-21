package app.n_zik.android.core.settings

import android.content.Context
import android.content.SharedPreferences
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.core.settings.preferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PauseOnHeadphoneDisconnectTest {

    private lateinit var context: Context
    private lateinit var sharedPreferences: SharedPreferences

    @BeforeEach
    fun setup() {
        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)

        mockkStatic("app.n_zik.android.core.runtime.ApplicationContextKt")
        every { appContext() } returns context

        mockkStatic("app.n_zik.android.core.settings.PreferencesKt")
        every { context.preferences } returns sharedPreferences
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun `isPauseOnHeadphoneDisconnectEnabled returns false when preference is false`() {
        every { sharedPreferences.getBoolean(pauseOnHeadphoneDisconnectKey, true) } returns false

        val result = isPauseOnHeadphoneDisconnectEnabled()

        assertFalse(result)
    }

    @Test
    fun `isPauseOnHeadphoneDisconnectEnabled returns true when preference is true`() {
        every { sharedPreferences.getBoolean(pauseOnHeadphoneDisconnectKey, true) } returns true

        val result = isPauseOnHeadphoneDisconnectEnabled()

        assertTrue(result)
    }

    @Test
    fun `isPauseOnHeadphoneDisconnectEnabled defaults to true`() {
        every { sharedPreferences.getBoolean(pauseOnHeadphoneDisconnectKey, true) } returns true

        val result = isPauseOnHeadphoneDisconnectEnabled()

        assertTrue(result)
    }

}
