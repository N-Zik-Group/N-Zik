package app.n_zik.android.feature.settings.components.ai

import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.maxStatisticsItemsCustomValueKey
import app.n_zik.android.data.settings.maxStatisticsItemsKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.selectedCountryCodeKey
import app.n_zik.android.data.settings.showChartsKey
import app.n_zik.android.data.settings.showMonthlyPlaylistInQuickPicksKey
import app.n_zik.android.data.settings.showMoodsAndGenresKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey
import app.n_zik.android.data.settings.showNewAlbumsArtistsKey
import app.n_zik.android.data.settings.showNewAlbumsKey
import app.n_zik.android.data.settings.showPlaylistMightLikeKey
import app.n_zik.android.data.settings.showRelatedAlbumsKey
import app.n_zik.android.data.settings.showSimilarArtistsKey
import app.n_zik.android.data.settings.showStatsListeningTimeKey
import app.n_zik.android.data.settings.showTipsKey
import app.n_zik.android.data.settings.options.LocalRecommendationsNumber
import app.n_zik.android.feature.library.options.MaxStatisticsItems
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.integration.widgets.refreshHomeWidgets
import app.n_zik.android.data.settings.options.LOCAL_RECOMMENDATIONS_NUMBER_KEY

/** Restores the original AI defaults once for the active profile. */
internal fun applyAiDefaults(context: Context) {
    HomeSectionsSettingsDialog.reset(context)
    context.preferences.edit {
        remove(HOME_SHORTCUTS_KEY)
        putEnum(playEventsTypeKey, PlayEventsType.MostPlayed)
        putBoolean(showTipsKey, true)
        putBoolean(showRelatedAlbumsKey, true)
        putBoolean(showSimilarArtistsKey, true)
        putBoolean(showNewAlbumsArtistsKey, true)
        putBoolean(showNewAlbumsKey, true)
        putBoolean(showPlaylistMightLikeKey, true)
        putBoolean(showMoodsAndGenresKey, true)
        putBoolean(showMonthlyPlaylistInQuickPicksKey, true)
        putBoolean(showChartsKey, true)
        putBoolean(enableQuickPicksPageKey, true)
        putEnum(LOCAL_RECOMMENDATIONS_NUMBER_KEY, LocalRecommendationsNumber.SixQ)
        putEnum(recommendationsNumberKey, RecommendationsNumber.Adaptive)
        putBoolean(showMyTopPlaylistKey, true)
        putBoolean(showStatsListeningTimeKey, true)
        putEnum(maxStatisticsItemsKey, MaxStatisticsItems.`10`)
        putInt(maxStatisticsItemsCustomValueKey, 10)
        putEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
        putInt(MaxTopPlaylistItemsCustomValueKey, 10)
        remove(selectedCountryCodeKey)
    }
    refreshHomeWidgets(context)
}
