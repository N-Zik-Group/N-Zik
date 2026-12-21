package app.n_zik.android.feature.settings.components.common.controls

import androidx.compose.ui.text.input.KeyboardType
import java.text.NumberFormat
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LocalizedSliderInputTest {
    @Test
    fun `manual input requests a signed keyboard only for ranges allowing negatives`() {
        assertEquals(KeyboardType.NumberSigned, sliderInputKeyboardType(-1f..1f, integerOnly = true))
        assertEquals(KeyboardType.DecimalSigned, sliderInputKeyboardType(-20f..20f, integerOnly = false))
        assertEquals(KeyboardType.Number, sliderInputKeyboardType(0f..100f, integerOnly = true))
        assertEquals(KeyboardType.Decimal, sliderInputKeyboardType(0f..1f, integerOnly = false))
    }

    @Test
    fun `manual input accepts the localized value shown by the slider`() {
        val arabic = Locale.forLanguageTag("ar-EG")
        val formatted = NumberFormat.getNumberInstance(arabic).format(-5.5)
        assertEquals(-5.5f, parseSliderInput(formatted, arabic))
        assertEquals(5.5f, parseSliderInput("5,5", Locale.FRANCE))
        assertEquals(5.5f, parseSliderInput("5.5", Locale.FRANCE))
    }

    @Test
    fun `manual settings convert percentages and depth into slider units`() {
        assertEquals(.3725f, parseSliderSettingValue("37,25", Locale.FRANCE, 100f, 0f..1f))
        assertEquals(0.5f, parseSliderSettingValue("50", Locale.US, 100f, 0f..1f))
        assertEquals(1.5f, parseSliderSettingValue("75", Locale.US, 50f, 0f..2f))
        assertEquals(0.5f, parseSliderSettingValue("24", Locale.US, 48f, 0f..1f))
        assertEquals(1f, parseSliderSettingValue("101", Locale.US, 100f, 0f..1f))
        assertNull(parseSliderSettingValue("50x", Locale.US, 100f, 0f..1f))
    }

    @Test
    fun `integer settings accept only representable whole input within their range`() {
        fun silence(text: String) = parseSliderSettingValue(text, Locale.FRANCE, 1f, 1f..2000f, true)
        assertNull(silence("2,9"))
        assertNull(silence("2500"))
        assertNull(silence("0"))
        assertEquals(1f, silence("1"))
        assertEquals(2000f, silence("2000"))
        assertEquals(.25f, parseSliderSettingValue("25", Locale.FRANCE, 100f, 0f..1f, true))
    }

    @Test
    fun `partial and non-finite numbers are rejected`() {
        assertNull(parseSliderInput("5,5 dB", Locale.FRANCE))
        assertNull(parseSliderInput("NaN", Locale.US))
    }
}
