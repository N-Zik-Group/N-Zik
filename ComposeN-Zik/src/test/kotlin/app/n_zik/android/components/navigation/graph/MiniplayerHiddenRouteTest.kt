package app.n_zik.android.components.navigation.graph

import app.n_zik.android.enums.navigation.NavRoutes
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MiniplayerHiddenRouteTest {

    @Test
    fun `rewind route hides the miniplayer`() {
        assertTrue(isMiniplayerHiddenRoute(NavRoutes.rewind.name))
    }

    @Test
    fun `rewind route with a query prefix hides the miniplayer`() {
        assertTrue(isMiniplayerHiddenRoute("${NavRoutes.rewind.name}?key=value"))
    }

    @Test
    fun `updater route hides the miniplayer`() {
        assertTrue(isMiniplayerHiddenRoute(NavRoutes.updater.name))
        assertTrue(isMiniplayerHiddenRoute("${NavRoutes.updater.name}?settingsTarget=options"))
    }

    @Test
    fun `notifications and creator settings match only exact routes`() {
        assertTrue(isMiniplayerHiddenRoute(NavRoutes.notifications.name))
        assertTrue(isMiniplayerHiddenRoute(NavRoutes.themeStoreCreatorSettings.name))
        assertFalse(isMiniplayerHiddenRoute("${NavRoutes.notifications.name}?id=1"))
        assertFalse(isMiniplayerHiddenRoute("${NavRoutes.themeStoreCreatorSettings.name}/1"))
    }

    @Test
    fun `theme store landing and creation routes accept queries`() {
        assertTrue(isMiniplayerHiddenRoute("${NavRoutes.themeStoreNew.name}?draft=1"))
        assertFalse(isMiniplayerHiddenRoute("${NavRoutes.themeStore.name}/1"))
        assertTrue(isMiniplayerHiddenRoute(NavRoutes.themeStore.name))
        assertTrue(isMiniplayerHiddenRoute("${NavRoutes.themeStore.name}?tab=creator"))
    }

    @Test
    fun `theme store detail creator and submission routes match the first path segment`() {
        for (route in listOf(NavRoutes.themeStoreDetail, NavRoutes.themeStoreCreator, NavRoutes.themeStoreSubmission)) {
            assertTrue(isMiniplayerHiddenRoute(route.name))
            assertTrue(isMiniplayerHiddenRoute("${route.name}/42?tab=preview"))
            assertFalse(isMiniplayerHiddenRoute("${route.name}?id=42"))
            assertFalse(isMiniplayerHiddenRoute("${route.name}X/42"))
        }
    }

    @Test
    fun `other routes keep the miniplayer`() {
        assertFalse(isMiniplayerHiddenRoute(NavRoutes.home.name))
        assertFalse(isMiniplayerHiddenRoute("settings"))
        assertFalse(isMiniplayerHiddenRoute("${NavRoutes.updater.name}X?settingsTarget=options"))
        assertFalse(isMiniplayerHiddenRoute("${NavRoutes.rewind.name}X"))
        assertFalse(isMiniplayerHiddenRoute("rewindX?key=value"))
    }

    @Test
    fun `null route keeps the miniplayer`() {
        assertFalse(isMiniplayerHiddenRoute(null))
    }
}
