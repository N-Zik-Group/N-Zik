package app.n_zik.android.design.theme.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ShakeSensitivityTheme(
    @field:StringRes override val textId: Int,
    val thresholdG: Float
): TextView {

    Disabled(R.string.theme_shake_sensitivity_disabled, 0f),
    VeryHigh(R.string.theme_shake_sensitivity_very_high, 1.0f),
    High(R.string.theme_shake_sensitivity_high, 2.2f),
    Medium(R.string.theme_shake_sensitivity_medium, 3.5f),
    Low(R.string.theme_shake_sensitivity_low, 5.0f);
}
