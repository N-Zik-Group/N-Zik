package app.n_zik.android.components.navigation.graph

import app.n_zik.android.enums.navigation.NavRoutes

/** Routes where the player sheet and mini-player slide out of view. */
internal fun isMiniplayerHiddenRoute(currentRoute: String?): Boolean =
    currentRoute?.let { route ->
        route == NavRoutes.rewind.name ||
            route.startsWith("${NavRoutes.rewind.name}?") ||
            route?.substringBefore('?') == NavRoutes.updater.name ||
            route == NavRoutes.notifications.name ||
            route.substringBefore('?') == NavRoutes.themeStore.name ||
            route.substringBefore('?') == NavRoutes.themeStoreNew.name ||
            route.substringBefore('/') == NavRoutes.themeStoreDetail.name ||
            route.substringBefore('/') == NavRoutes.themeStoreCreator.name ||
            route == NavRoutes.themeStoreCreatorSettings.name ||
            route.substringBefore('/') == NavRoutes.themeStoreSubmission.name
    } ?: false
