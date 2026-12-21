package app.n_zik.android.components.navigation.rail

import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.navigation.NavigationBarPosition

/** Configured side navigation always owns the header, including routes without tabs. */
internal fun sideNavigationOwnsHeader(
    position: NavigationBarPosition,
): Boolean = position == NavigationBarPosition.Left || position == NavigationBarPosition.Right

/** Skeleton places its clearance around content, leaving its side overlay at screen coordinates. */
internal fun sidePageOwnsTopInset(route: String?): Boolean = route?.substringBefore('/')?.substringBefore('?') in setOf(
    NavRoutes.home.name, NavRoutes.settings.name, NavRoutes.artist.name, NavRoutes.statistics.name,
    NavRoutes.search.name, NavRoutes.searchResults.name, NavRoutes.playlist.name, NavRoutes.podcast.name,
    NavRoutes.history.name, NavRoutes.localPlaylist.name, NavRoutes.mood.name, NavRoutes.moodsPage.name,
    NavRoutes.newAlbums.name, NavRoutes.bridgeServer.name, NavRoutes.listenTogether.name, NavRoutes.profiles.name,
    NavRoutes.notifications.name,
    NavRoutes.themeStore.name,
    NavRoutes.themeStoreNew.name,
    NavRoutes.themeStoreDetail.name,
    NavRoutes.themeStoreCreator.name,
    NavRoutes.themeStoreCreatorSettings.name,
    NavRoutes.themeStoreSubmission.name,
)
