package app.n_zik.android.utils.formatting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat

/** Formats the already rounded slider or progress value using the active app locale. */
@Composable
internal fun percentLabel(percent: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { NumberFormat.getPercentInstance(locale) }
    return formatter.format(percent / 100.0)
}

@Composable
internal fun precisePercentLabel(fraction: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 } }
    return formatter.format(fraction.toDouble())
}

/** Android BassBoost takes strength in thousandths. Preserve playback's truncation for saved values. */
internal fun bassBoostStrengthUnits(strength: Float): Short = (strength * 1000f).toInt().toShort()

@Composable
internal fun bassBoostStrengthLabel(strength: Float, includePercentSign: Boolean = true): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, includePercentSign) {
        val format = if (includePercentSign) NumberFormat.getPercentInstance(locale) else NumberFormat.getNumberInstance(locale)
        format.apply { maximumFractionDigits = 1 }
    }
    val units = bassBoostStrengthUnits(strength)
    return formatter.format(if (includePercentSign) units / 1000.0 else units / 10.0)
}
