package app.n_zik.android.data.settings.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

/** Keep the JVM enum name for saved state and the original preference key across upgrades. */
typealias LocalRecommendationsNumber = LocalRecommandationsNumber

const val LOCAL_RECOMMENDATIONS_NUMBER_KEY = "LocalRecommandationsNumber"

enum class LocalRecommandationsNumber(
    @field:StringRes override val textId: Int,
    val value: Int
) : TextView {
    OneQ(R.string.recommendations_quick_picks_count, 1),
    TwoQ(R.string.recommendations_quick_picks_count, 2),
    ThreeQ(R.string.recommendations_quick_picks_count, 3),
    FourQ(R.string.recommendations_quick_picks_count, 4),
    FiveQ(R.string.recommendations_quick_picks_count, 5),
    SixQ(R.string.recommendations_quick_picks_count, 6);
}
