package app.n_zik.android.components.settings.ai

import android.content.Context
import androidx.core.content.edit
import app.n_zik.android.components.dialog.settings.home.HomeSectionsSettingsDialog
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.core.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.core.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.core.settings.enableQuickPicksPageKey
import app.n_zik.android.core.settings.maxStatisticsItemsCustomValueKey
import app.n_zik.android.core.settings.maxStatisticsItemsKey
import app.n_zik.android.core.settings.playEventsTypeKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.putEnum
import app.n_zik.android.core.settings.recommendationsNumberKey
import app.n_zik.android.core.settings.selectedCountryCodeKey
import app.n_zik.android.core.settings.showChartsKey
import app.n_zik.android.core.settings.showMonthlyPlaylistInQuickPicksKey
import app.n_zik.android.core.settings.showMoodsAndGenresKey
import app.n_zik.android.core.settings.showMyTopPlaylistKey
import app.n_zik.android.core.settings.showNewAlbumsArtistsKey
import app.n_zik.android.core.settings.showNewAlbumsKey
import app.n_zik.android.core.settings.showPlaylistMightLikeKey
import app.n_zik.android.core.settings.showRelatedAlbumsKey
import app.n_zik.android.core.settings.showSimilarArtistsKey
import app.n_zik.android.core.settings.showStatsListeningTimeKey
import app.n_zik.android.core.settings.showTipsKey
import app.n_zik.android.enums.preferences.LocalRecommandationsNumber
import app.n_zik.android.enums.library.MaxStatisticsItems
import app.n_zik.android.enums.library.MaxTopPlaylistItems
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.enums.preferences.RecommendationsNumber
import app.n_zik.android.widget.refreshHomeWidgets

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
        putEnum("LocalRecommandationsNumber", LocalRecommandationsNumber.SixQ)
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
