package app.n_zik.android.bridge.library

import android.content.Context
import app.n_zik.android.core.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.core.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.core.settings.Preference
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.enums.library.MaxTopPlaylistItems
import app.n_zik.android.enums.library.StatisticsType

internal fun bridgeTopPlaylist(appContext: Context, period: TopPeriod?): Pair<Long, Int> {
    val prefs = appContext.preferences
    val periodType = period?.statisticsType() ?: prefs.getEnum(
        Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD.key,
        Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD.default,
    )
    val limit = prefs.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
        .toInt(prefs.getInt(MaxTopPlaylistItemsCustomValueKey, 10))
    return periodType.timeStampInMillis() to limit
}

/** The phone's period behind a wire value, so the bridge tops out exactly like the phone's own screens. */
private fun TopPeriod.statisticsType() = when (this) {
    TopPeriod.TODAY -> StatisticsType.Today
    TopPeriod.WEEK -> StatisticsType.OneWeek
    TopPeriod.MONTH -> StatisticsType.OneMonth
    TopPeriod.THREE_MONTHS -> StatisticsType.ThreeMonths
    TopPeriod.SIX_MONTHS -> StatisticsType.SixMonths
    TopPeriod.YEAR -> StatisticsType.OneYear
    TopPeriod.ALL_TIME -> StatisticsType.All
}
