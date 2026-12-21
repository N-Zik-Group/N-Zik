package app.n_zik.android.utils

import app.n_zik.android.utils.ui.appNavBarPresentForRoute

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppNavBarRouteTest {

    // The home tab count is irrelevant for every non-home route; 5 is the realistic full set.
    private val fullHomeTabCount = 5

    @Test
    fun `routes without a navigation bar report no bar`() {
        val routes = listOf(
            "album/{id}",
            "artistInsights/{id}",
            "albumInsights/{id}",
            "playlist/{id}?params={params}",
            "localPlaylist/{id}",
            "podcast/{id}",
            "mood",
            "moodsPage",
            "newAlbums",
            "history",
            "artistAlbums/{id}?params={params}",
            "artistVideos/{id}?params={params}",
            "artistPlaylists/{id}?params={params}",
            "queue",
            "rewind?year={year}&month={month}&scope={scope}",
            "rewindHome",
            "easterOne",
            "easterTwo",
            "updater",
            "settings?tab={tab}&focus={focus}",
            "unknownRoute",
            // bare prefixes and declared-but-unregistered routes pin the else-branch default
            "search",
            "artist",
            "settings",
            "rewind",
            "games",
            "videoOrSongInfo",
        )
        routes.forEach { route ->
            assertFalse(appNavBarPresentForRoute(route, fullHomeTabCount), "expected no bar for route=$route")
        }
        assertFalse(appNavBarPresentForRoute(null, fullHomeTabCount))
    }

    @Test
    fun `routes with a navigation bar report the bar`() {
        val routes = listOf(
            "home",
            "artist/{id}",
            "search?text={text}",
            "searchResults/{query}",
            "statistics",
        )
        routes.forEach { route ->
            assertTrue(appNavBarPresentForRoute(route, fullHomeTabCount), "expected bar for route=$route")
        }
    }

    @Test
    fun `settings destinations never reserve the absent app navigation bar`() {
        val routes = listOf(
            "settings",
            "settings?tab={tab}&focus={focus}",
            "settings?tab=0&focus=",
            "settings?tab=1&focus=burger",
        )
        for (activeHomeTabCount in listOf(0, 1, 2, 5)) {
            routes.forEach { route ->
                assertFalse(
                    appNavBarPresentForRoute(route, activeHomeTabCount),
                    "expected no settings bar for route=$route and home tabs=$activeHomeTabCount",
                )
            }
        }
    }

    @Test
    fun `artist and search prefixes do not leak into lookalike routes`() {
        assertTrue(appNavBarPresentForRoute("artist/{id}", fullHomeTabCount))
        assertFalse(appNavBarPresentForRoute("artistInsights/{id}", fullHomeTabCount))
        assertFalse(appNavBarPresentForRoute("artistAlbums/{id}?params={params}", fullHomeTabCount))
        assertTrue(appNavBarPresentForRoute("search?text={text}", fullHomeTabCount))
        assertTrue(appNavBarPresentForRoute("searchResults/{query}", fullHomeTabCount))
        assertFalse(appNavBarPresentForRoute("searchFoo/x", fullHomeTabCount))
    }

    @Test
    fun `home only reports the bar with two or more active tabs`() {
        // The bar is only drawn with two or more tab buttons, so a single remaining
        // tab (incl. the all-disabled quickpicks fallback) must not reserve its space.
        assertFalse(appNavBarPresentForRoute("home", 0))
        assertFalse(appNavBarPresentForRoute("home", 1))
        assertTrue(appNavBarPresentForRoute("home", 2))
        assertTrue(appNavBarPresentForRoute("home", 5))
    }

    @Test
    fun `local artist details do not reserve navigation bar space`() {
        assertFalse(appNavBarPresentForRoute("artist/{id}", fullHomeTabCount, "LOCAL_ARTIST_DEVICE_1"))
        assertFalse(appNavBarPresentForRoute("artist/{id}", fullHomeTabCount, "local:42"))
        assertTrue(appNavBarPresentForRoute("artist/{id}", fullHomeTabCount, "UC123"))
    }

}
