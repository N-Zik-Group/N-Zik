package app.n_zik.android.feature.library.options

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

/** The statistics preference retains its own enum identity and stored names. */
enum class MaxStatisticsItems : LibraryItemLimit {
    `10`,
    `20`,
    `30`,
    `40`,
    `50`,
    `70`,
    `90`,
    `100`,
    `150`,
    `200`,
    Custom,
    Unlimited
}

/** Common limit resolution and labels for two independently persisted library settings. */
sealed interface LibraryItemLimit : TextView {
    private val storedName: String
        get() = when (this) {
            is MaxStatisticsItems -> name
            is MaxTopPlaylistItems -> name
        }

    override val text: String
        @Composable get() = storedName

    private val isCustom: Boolean
        get() = this == MaxStatisticsItems.Custom || this == MaxTopPlaylistItems.Custom

    private val isUnlimited: Boolean
        get() = this == MaxStatisticsItems.Unlimited || this == MaxTopPlaylistItems.Unlimited

    /** Custom limits have a minimum of one. Unlimited requests all rows. */
    fun toInt(customValue: Int): Int = when {
        isCustom -> customValue.coerceAtLeast(1)
        isUnlimited -> Int.MAX_VALUE
        else -> storedName.toInt()
    }

    /** Label for the value selector. */
    @Composable
    fun optionLabel(): String = when {
        isCustom -> stringResource(R.string.statistics_items_limit_custom)
        isUnlimited -> stringResource(R.string.statistics_items_limit_unlimited)
        else -> storedName
    }

    /** The settings row includes the currently configured custom count. */
    @Composable
    fun displayName(customValue: Int): String =
        if (isCustom) stringResource(R.string.statistics_items_limit_custom_value, customValue)
        else optionLabel()
}
