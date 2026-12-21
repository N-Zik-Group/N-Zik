package app.n_zik.android.components.navigation.graph

import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import timber.log.Timber
import app.n_zik.android.components.navigation.chrome.chromeComposable
import app.n_zik.android.components.settings.appearance.preview.THEME_STORE_CREATOR_TAB
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreSection
import app.n_zik.android.components.settings.appearance.preview.creators.CREATOR_PROFILE_TARGET_ARGUMENT
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfileSettings
import app.n_zik.android.components.settings.appearance.preview.creators.ThemeStoreCreatorTarget
import app.n_zik.android.components.settings.appearance.preview.submissions.ThemeSubmissionPage
import app.n_zik.android.components.settings.common.registry.UPDATER_SETTINGS_TARGET_ARGUMENT
import app.n_zik.android.components.ui.screens.artist.catalog.ArtistAlbums
import app.n_zik.android.components.ui.screens.artist.catalog.ArtistPlaylists
import app.n_zik.android.components.ui.screens.artist.catalog.ArtistVideos
import app.n_zik.android.components.ui.screens.bridge.BridgeServerScreen
import app.n_zik.android.components.ui.screens.bridge.BridgeSettingsTargetArgument
import app.n_zik.android.components.ui.screens.listentogether.ListenTogetherScreen
import app.n_zik.android.components.ui.screens.profiles.ProfileScreen
import app.n_zik.android.components.ui.screens.rewind.RewindHomeScreen
import app.n_zik.android.components.ui.screens.rewind.RewindScreen
import app.n_zik.android.components.ui.screens.settings.SettingsScreen
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.library.StatisticsType
import app.n_zik.android.models.Mood
import app.n_zik.android.ui.screens.history.HistoryScreen
import app.n_zik.android.ui.screens.localplaylist.LocalPlaylistScreen
import app.n_zik.android.ui.screens.mood.MoodScreen
import app.n_zik.android.ui.screens.mood.MoodsPageScreen
import app.n_zik.android.ui.screens.newreleases.NewreleasesScreen
import app.n_zik.android.ui.screens.search.SearchScreen
import app.n_zik.android.ui.screens.searchresult.SearchResultScreen
import app.n_zik.android.ui.screens.statistics.StatisticsScreen
import app.n_zik.android.updater.ui.UpdateScreen

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalAnimationApi::class,
    ExperimentalTextApi::class,
    ExperimentalComposeUiApi::class,
    ExperimentalMaterial3Api::class,
)
@UnstableApi
internal fun NavGraphBuilder.appScreenDestinations(
    navController: NavHostController,
    miniPlayer: @Composable () -> Unit,
) {
    chromeComposable(
        route = "${NavRoutes.settings.name}?tab={tab}&focus={focus}",
        arguments = listOf(
            navArgument(
                name = "tab",
                builder = {
                    type = NavType.IntType
                    defaultValue = 0
                }
            ),
            navArgument(
                name = "focus",
                builder = {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        )
    ) { navBackStackEntry ->
        val tab = navBackStackEntry.arguments?.getInt("tab", 0) ?: 0
        val focus = navBackStackEntry.arguments?.getString("focus", "") ?: ""

        SettingsScreen(
            navController = navController,
            miniPlayer = miniPlayer,
            initialTab = tab,
            focus = focus,
        )
    }

    chromeComposable(route = NavRoutes.statistics.name) {
        StatisticsScreen(
            navController = navController,
            statisticsType = StatisticsType.Today,
            miniPlayer = miniPlayer,
        )
    }

    // Rewind home: yearly/monthly entry point to the deck
    chromeComposable(route = NavRoutes.rewindHome.name) {
        RewindHomeScreen(
            navController = navController,
            miniPlayer = miniPlayer,
        )
    }

    // Listen Together room screen (spec-listen-together)
    chromeComposable(route = NavRoutes.listenTogether.name) {
        ListenTogetherScreen(
            navController = navController,
            miniPlayer = miniPlayer,
        )
    }

    chromeComposable(route = NavRoutes.notifications.name) {
        app.n_zik.android.components.ui.screens.notifications.NotificationsScreen(navController, miniPlayer)
    }
    chromeComposable(
        route = "${NavRoutes.themeStore.name}?tab={tab}&target={target}",
        arguments = listOf(
            navArgument("tab") { type = NavType.StringType; defaultValue = "" },
            navArgument("target") { type = NavType.StringType; defaultValue = "" },
        ),
    ) { entry ->
        app.n_zik.android.components.settings.appearance.preview.ThemeStoreScreen(
            navController,
            miniPlayer,
            startInCreatorTab = entry.arguments?.getString("tab") == THEME_STORE_CREATOR_TAB,
            creatorTargetKey = entry.arguments?.getString("target"),
        )
    }

    chromeComposable(
        route = "${NavRoutes.themeStoreNew.name}?section={section}",
        arguments = listOf(navArgument("section") { type = NavType.StringType; defaultValue = "new" }),
    ) { entry ->
        val section = ThemeStoreSection.entries.firstOrNull { it.routeKey == entry.arguments?.getString("section") }
            ?: ThemeStoreSection.New
        app.n_zik.android.components.settings.appearance.preview.ThemeStoreScreen(navController, miniPlayer, section)
    }

    chromeComposable(
        route = "${NavRoutes.themeStoreDetail.name}/{themeId}/{revision}",
        arguments = listOf(
            navArgument("themeId") { type = NavType.StringType },
            navArgument("revision") { type = NavType.IntType },
        ),
    ) { entry ->
        val themeId = entry.arguments?.getString("themeId") ?: return@chromeComposable
        val revision = entry.arguments?.getInt("revision") ?: return@chromeComposable
        app.n_zik.android.components.settings.appearance.preview.ThemeStoreDetailScreen(navController, miniPlayer, themeId, revision)
    }

    chromeComposable(
        route = "${NavRoutes.themeStoreCreator.name}/{creatorId}",
        arguments = listOf(navArgument("creatorId") { type = NavType.LongType }),
    ) { entry ->
        val creatorId = entry.arguments?.getLong("creatorId") ?: return@chromeComposable
        app.n_zik.android.components.settings.appearance.preview.ThemeStoreScreen(navController, miniPlayer, creatorId = creatorId)
    }

    chromeComposable(
        route = "${NavRoutes.themeStoreCreatorSettings.name}?$CREATOR_PROFILE_TARGET_ARGUMENT={$CREATOR_PROFILE_TARGET_ARGUMENT}",
        arguments = listOf(navArgument(CREATOR_PROFILE_TARGET_ARGUMENT) {
            type = NavType.StringType
            defaultValue = ""
        }),
    ) { entry ->
        val targetKey = entry.arguments?.getString(CREATOR_PROFILE_TARGET_ARGUMENT)
        val target = ThemeStoreCreatorTarget.entries.firstOrNull { it.opensProfileEditor && it.routeKey == targetKey }
        CreatorProfileSettings(navController, miniPlayer, target)
    }

    chromeComposable(
        route = "${NavRoutes.themeStoreSubmission.name}/{themeId}",
        arguments = listOf(navArgument("themeId") { type = NavType.StringType }),
    ) { entry ->
        val themeId = entry.arguments?.getString("themeId") ?: return@chromeComposable
        ThemeSubmissionPage(navController, miniPlayer, themeId)
    }

    chromeComposable(
        route = "${NavRoutes.bridgeServer.name}?$BridgeSettingsTargetArgument={$BridgeSettingsTargetArgument}",
        arguments = listOf(navArgument(BridgeSettingsTargetArgument) {
            type = NavType.StringType
            defaultValue = ""
        }),
    ) { entry ->
        BridgeServerScreen(
            navController = navController,
            miniPlayer = miniPlayer,
            settingsTarget = entry.arguments?.getString(BridgeSettingsTargetArgument).orEmpty(),
        )
    }

    chromeComposable(
        route = "${NavRoutes.rewind.name}?year={year}&month={month}&scope={scope}",
        arguments = listOf(
            navArgument("year") { type = NavType.IntType; defaultValue = 0 },
            navArgument("month") { type = NavType.IntType; defaultValue = -1 },
            navArgument("scope") { type = NavType.StringType; defaultValue = "" },
        )
    ) { backStackEntry ->
        val year = backStackEntry.arguments?.getInt("year", 0) ?: 0
        val month = backStackEntry.arguments?.getInt("month", -1) ?: -1
        val scope = backStackEntry.arguments?.getString("scope", "") ?: ""
        RewindScreen(
            navController = navController,
            miniPlayer = miniPlayer,
            rewindYear = if (year > 0) year else null,
            rewindMonth = if (month > 0) month else null,
            rewindScope = scope,
        )
    }

    chromeComposable(route = NavRoutes.profiles.name) {
        ProfileScreen(
            navController = navController,
            miniPlayer = miniPlayer,
        )
    }

    chromeComposable(route = NavRoutes.history.name) {
        HistoryScreen(
            navController = navController,
            miniPlayer = miniPlayer,

            )
    }

    chromeComposable(
        route = "${NavRoutes.search.name}?text={text}&local={local}",
        arguments = listOf(
            navArgument(
                name = "text",
                builder = {
                    type = NavType.StringType
                    defaultValue = ""
                }
            ),
            navArgument("local") {
                type = NavType.BoolType
                defaultValue = false
            },
        )
    ) { navBackStackEntry ->
        val text = navBackStackEntry.arguments?.getString("text") ?: ""

        SearchScreen(
            navController = navController,
            miniPlayer = miniPlayer,
            initialTextInput = text,
            startWithLocalSearch = navBackStackEntry.arguments?.getBoolean("local") == true,
            onViewPlaylist = {},
            onSearch = { query ->
                Timber.tag("AppNavigation").d("onSearch")

                navController.navigate(
                    route = "${NavRoutes.searchResults.name}/${Uri.encode( query )}",
                )
                // Search history is recorded per screen by the search tabs
                // themselves (SearchHistoryStore), not here
            },
        )
    }

    chromeComposable(
        route = "${NavRoutes.searchResults.name}/{query}?tab={tab}",
        arguments = listOf(
            navArgument("query") { type = NavType.StringType },
            navArgument("tab") {
                type = NavType.IntType
                defaultValue = -1
            },
        )
    ) { navBackStackEntry ->
        val query = navBackStackEntry.arguments?.getString("query") ?: ""

        SearchResultScreen(
            navController = navController,
            miniPlayer = miniPlayer,
            query = query,
            initialTab = navBackStackEntry.arguments?.getInt("tab")?.takeIf { it in 1..2 },
            onSearchAgain = {}
        )
    }

    chromeComposable(
        route = "${NavRoutes.localPlaylist.name}/{id}?onDevice={onDevice}",
        arguments = listOf(
            navArgument(
                name = "id",
                builder = { type = NavType.LongType }
            ),
            navArgument("onDevice") { type = NavType.BoolType; defaultValue = false },
        )
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments?.getLong("id") ?: 0L

        LocalPlaylistScreen(
            navController = navController,
            playlistId = id,
            forceOnDevice = navBackStackEntry.arguments?.getBoolean("onDevice") == true,
            miniPlayer = miniPlayer
        )
    }

    chromeComposable(
        route = NavRoutes.mood.name,
    ) { navBackStackEntry ->
        val mood: Mood? = navController.previousBackStackEntry?.savedStateHandle?.get("mood")
        if (mood != null) {
            MoodScreen(
                navController = navController,
                mood = mood,
                miniPlayer = miniPlayer,
            )
        }
    }

    chromeComposable(
        route = NavRoutes.moodsPage.name
    ) { navBackStackEntry ->
        MoodsPageScreen(
            navController = navController,
            miniPlayer = miniPlayer
        )
    }

    chromeComposable(
        route = NavRoutes.newAlbums.name
    ) { navBackStackEntry ->
        NewreleasesScreen(
            navController = navController,
            miniPlayer = miniPlayer,
        )
    }

    chromeComposable(
        route = "${NavRoutes.artistAlbums.name}/{id}?params={params}",
        arguments = listOf(
            navArgument(
                name = "id",
                builder = { type = NavType.StringType }
            ),
            navArgument(
                name = "params",
                builder = {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        )
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments?.getString("id").orEmpty()
        val params = navBackStackEntry.arguments?.getString("params").orEmpty()

        ArtistAlbums( navController, id, params, miniPlayer )
    }

    chromeComposable(
        route = "${NavRoutes.artistVideos.name}/{id}?params={params}",
        arguments = listOf(
            navArgument(
                name = "id",
                builder = { type = NavType.StringType }
            ),
            navArgument(
                name = "params",
                builder = {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        )
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments?.getString("id").orEmpty()
        val params = navBackStackEntry.arguments?.getString("params").orEmpty()

        ArtistVideos( navController, id, params, miniPlayer )
    }

    chromeComposable(
        route = "${NavRoutes.artistPlaylists.name}/{id}?params={params}",
        arguments = listOf(
            navArgument(
                name = "id",
                builder = { type = NavType.StringType }
            ),
            navArgument(
                name = "params",
                builder = {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        )
    ) { navBackStackEntry ->
        val id = navBackStackEntry.arguments?.getString("id").orEmpty()
        val params = navBackStackEntry.arguments?.getString("params").orEmpty()

        ArtistPlaylists( navController, id, params, miniPlayer )
    }

    chromeComposable(
        route = "${NavRoutes.updater.name}?$UPDATER_SETTINGS_TARGET_ARGUMENT={$UPDATER_SETTINGS_TARGET_ARGUMENT}",
        arguments = listOf(navArgument(UPDATER_SETTINGS_TARGET_ARGUMENT) {
            type = NavType.StringType
            defaultValue = ""
        }),
    ) { entry ->
        UpdateScreen(navController = navController, settingsTarget = entry.arguments?.getString(UPDATER_SETTINGS_TARGET_ARGUMENT).orEmpty())
    }
}
