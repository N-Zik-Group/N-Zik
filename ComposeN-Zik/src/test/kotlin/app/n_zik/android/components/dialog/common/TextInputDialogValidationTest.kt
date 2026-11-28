package app.n_zik.android.components.dialog.common

import android.app.Application
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TextInputDialogValidationTest {
    @Test fun `rejected edit does not prevent saving the accepted value`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val dialog = object : TextInputDialog(InputDialogConstraints.ALL) {
            override val dialogTitle: String
                @Composable get() = ""
            override val keyboardOption = KeyboardOptions.Default
            override var value = TextFieldValue("Existing title")
            override var isActive = true
        }

        assertFalse(dialog.onValueChanged("Rejected\npaste"))
        assertTrue(dialog.errorMessage.isNotEmpty())

        dialog.onSet(dialog.value.text)
        assertTrue(dialog.errorMessage.isEmpty())

        dialog.onSet("   ")
        assertTrue(dialog.errorMessage.isNotEmpty())
    }
}
