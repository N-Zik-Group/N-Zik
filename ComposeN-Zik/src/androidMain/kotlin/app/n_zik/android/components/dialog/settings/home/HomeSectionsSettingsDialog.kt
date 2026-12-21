package app.n_zik.android.components.dialog.settings.home

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.json.JSONArray

import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.components.dialog.common.selection.ToggleItem
import app.n_zik.android.components.dialog.common.selection.ToggleListDialog
import app.n_zik.android.components.settings.common.navigation.SettingsNestedOption
import app.n_zik.android.components.ui.screens.home.feed.sections.defaultHomeSectionOrder
import app.n_zik.android.components.ui.screens.home.feed.sections.homeSectionOrder
import app.n_zik.android.components.ui.screens.home.feed.sections.showHomeHistoryKey
import app.n_zik.android.components.ui.screens.home.feed.sections.showQuickAccessKey
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.quickPicksSectionOrderKey
import app.n_zik.android.core.settings.showAlbumsForYouKey
import app.n_zik.android.core.settings.showAllHitsKey
import app.n_zik.android.core.settings.showChartsKey
import app.n_zik.android.core.settings.showCoverAndRemixesKey
import app.n_zik.android.core.settings.showFeaturedPlaylistsKey
import app.n_zik.android.core.settings.showForgottenFavoritesKey
import app.n_zik.android.core.settings.showFreshFindsOldFavoritesKey
import app.n_zik.android.core.settings.showFreshNewMusicKey
import app.n_zik.android.core.settings.showFromTheCommunityKey
import app.n_zik.android.core.settings.showGenericYtmSectionsKey
import app.n_zik.android.core.settings.showLivePerformancesKey
import app.n_zik.android.core.settings.showMixedForYouKey
import app.n_zik.android.core.settings.showMonthlyPlaylistsKey
import app.n_zik.android.core.settings.showMoodsAndGenresKey
import app.n_zik.android.core.settings.showMoodsKey
import app.n_zik.android.core.settings.showMusicVideosForYouKey
import app.n_zik.android.core.settings.showMyTopPlaylistKey
import app.n_zik.android.core.settings.showNewAlbumsArtistsKey
import app.n_zik.android.core.settings.showNewAlbumsKey
import app.n_zik.android.core.settings.showNewReleasesKey
import app.n_zik.android.core.settings.showPlaylistMightLikeKey
import app.n_zik.android.core.settings.showRelatedAlbumsKey
import app.n_zik.android.core.settings.showSimilarArtistsKey
import app.n_zik.android.core.settings.showTipsKey
import app.n_zik.android.core.settings.showTodaysBiggestHitsKey
import app.n_zik.android.core.settings.showTopMusicVideosKey
import app.n_zik.android.core.settings.showTrendingCommunityPlaylistsKey
import app.n_zik.android.core.settings.showTrendingInShortsKey
import app.n_zik.android.core.settings.showTrendingSongsForYouKey
import app.n_zik.android.core.settings.showYourDailyDiscoverKey

internal data class HomeSectionDef(
    val id: String,
    val preferenceKey: String,
    val iconRes: Int,
    val labelRes: Int,
    val defaultValue: Boolean
)

internal fun buildSectionDefs(): Map<String, HomeSectionDef> = mapOf(
    "quick_access" to HomeSectionDef("quick_access", showQuickAccessKey, R.drawable.discover, R.string.recommendations_quick_access, true),
    "tips" to HomeSectionDef("tips", showTipsKey, R.drawable.person, R.string.recommendations_quick_picks_title, true),
    "history" to HomeSectionDef("history", showHomeHistoryKey, R.drawable.history, R.string.library_history_title, true),
    "charts" to HomeSectionDef("charts", showChartsKey, R.drawable.trending, R.string.recommendations_charts_title, true),
    "related_albums" to HomeSectionDef("related_albums", showRelatedAlbumsKey, R.drawable.album, R.string.album_related_title, true),
    "similar_artists" to HomeSectionDef("similar_artists", showSimilarArtistsKey, R.drawable.people, R.string.artist_similar_title, true),
    "new_albums_artists" to HomeSectionDef("new_albums_artists", showNewAlbumsArtistsKey, R.drawable.alternative_version, R.string.recommendations_followed_artists_new_albums_title, true),
    "new_albums" to HomeSectionDef("new_albums", showNewAlbumsKey, R.drawable.album, R.string.recommendations_new_albums_title, true),
    "playlists_might_like" to HomeSectionDef("playlists_might_like", showPlaylistMightLikeKey, R.drawable.playlist, R.string.recommendations_playlists_title, true),
    "moods_genres" to HomeSectionDef("moods_genres", showMoodsAndGenresKey, R.drawable.moods, R.string.recommendations_moods_and_genres_title, true),
    "my_top" to HomeSectionDef("my_top", showMyTopPlaylistKey, R.drawable.person, R.string.recommendations_personal_top_title, true),
    "rewind" to HomeSectionDef("rewind", showMonthlyPlaylistsKey, R.drawable.musical_notes, R.string.rewind_title, true),
    "fresh_finds_old_favorites" to HomeSectionDef("fresh_finds_old_favorites", showFreshFindsOldFavoritesKey, R.drawable.trending, R.string.recommendations_fresh_finds_old_favorites_title, true),
    "mixed_for_you" to HomeSectionDef("mixed_for_you", showMixedForYouKey, R.drawable.playlist, R.string.recommendations_mixed_for_you_title, true),
    "forgotten_favorites" to HomeSectionDef("forgotten_favorites", showForgottenFavoritesKey, R.drawable.person, R.string.recommendations_forgotten_favorites_title, true),
    "your_daily_discover" to HomeSectionDef("your_daily_discover", showYourDailyDiscoverKey, R.drawable.discover, R.string.recommendations_daily_discover_title, true),
    "fresh_new_music" to HomeSectionDef("fresh_new_music", showFreshNewMusicKey, R.drawable.trending, R.string.recommendations_fresh_new_music_title, true),
    "new_releases" to HomeSectionDef("new_releases", showNewReleasesKey, R.drawable.album, R.string.recommendations_new_releases_title, true),
    "albums_for_you" to HomeSectionDef("albums_for_you", showAlbumsForYouKey, R.drawable.album, R.string.recommendations_albums_for_you_title, true),
    "todays_biggest_hits" to HomeSectionDef("todays_biggest_hits", showTodaysBiggestHitsKey, R.drawable.trending, R.string.recommendations_todays_biggest_hits_title, true),
    "all_hits" to HomeSectionDef("all_hits", showAllHitsKey, R.drawable.trending, R.string.recommendations_all_hits_title, true),
    "featured_playlists" to HomeSectionDef("featured_playlists", showFeaturedPlaylistsKey, R.drawable.featured_playlist, R.string.recommendations_featured_playlists_title, true),
    "trending_community_playlists" to HomeSectionDef("trending_community_playlists", showTrendingCommunityPlaylistsKey, R.drawable.playlist, R.string.recommendations_trending_community_playlists_title, true),
    "from_the_community" to HomeSectionDef("from_the_community", showFromTheCommunityKey, R.drawable.people, R.string.recommendations_community_title, true),
    "trending_songs_for_you" to HomeSectionDef("trending_songs_for_you", showTrendingSongsForYouKey, R.drawable.trending, R.string.recommendations_trending_songs_title, true),
    "top_music_videos" to HomeSectionDef("top_music_videos", showTopMusicVideosKey, R.drawable.video, R.string.recommendations_top_music_videos_title, true),
    "cover_and_remixes" to HomeSectionDef("cover_and_remixes", showCoverAndRemixesKey, R.drawable.musical_notes, R.string.recommendations_covers_and_remixes_title, true),
    "trending_in_shorts" to HomeSectionDef("trending_in_shorts", showTrendingInShortsKey, R.drawable.trending, R.string.recommendations_trending_shorts_title, true),
    "music_videos_for_you" to HomeSectionDef("music_videos_for_you", showMusicVideosForYouKey, R.drawable.video, R.string.recommendations_music_videos_title, true),
    "live_performances" to HomeSectionDef("live_performances", showLivePerformancesKey, R.drawable.person, R.string.recommendations_live_performances_title, true),
    "moods" to HomeSectionDef("moods", showMoodsKey, R.drawable.moods, R.string.recommendations_moods_title, true),
    "generic_ytm_sections" to HomeSectionDef("generic_ytm_sections", showGenericYtmSectionsKey, R.drawable.trending, R.string.recommendations_section_other_youtube_title, true)
)

object HomeSectionsSettingsDialog : ContentFramedDialog {

    /** Exact searchable options from the same definitions used by this dialog. */
    internal fun searchOptions(): List<SettingsNestedOption> = buildSectionDefs().values.map { SettingsNestedOption(it.id, it.labelRes) }


    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.home_sections_title)

    override var isActive: Boolean by mutableStateOf(false)

    private fun serializeOrder(order: List<String>): String {
        val arr = JSONArray()
        order.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun loadPrefs(prefs: SharedPreferences): Pair<MutableList<String>, MutableList<Boolean>> {
        val orderSerialized = prefs.getString(quickPicksSectionOrderKey, "") ?: ""
        val order = homeSectionOrder(orderSerialized).toMutableList()
        val toggles = order.map { id ->
            val def = buildSectionDefs()[id]
            if (def != null) prefs.getBoolean(def.preferenceKey, def.defaultValue) else true
        }.toMutableList()
        return order to toggles
    }

    private fun savePrefs(prefs: SharedPreferences, order: List<String>, toggles: Map<String, Boolean>) {
        val editor = prefs.edit()
        editor.putString(quickPicksSectionOrderKey, serializeOrder(order))
        buildSectionDefs().forEach { (id, def) ->
            editor.putBoolean(def.preferenceKey, toggles[id] ?: def.defaultValue)
        }
        editor.apply()
    }

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        val prefs = remember { context.preferences }
        val sectionDefs = remember { buildSectionDefs() }

        val initial = remember { loadPrefs(prefs) }

        var workingOrder by remember { mutableStateOf(initial.first) }
        var workingToggles by remember { mutableStateOf(initial.second) }

        val lazyListState = rememberLazyListState()

        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val order = workingOrder.toMutableList()
            val toggles = workingToggles.toMutableList()
            val fromIndex = order.indexOf(fromKey)
            val toIndex = order.indexOf(toKey)
            if (fromIndex != -1 && toIndex != -1) {
                val item = order.removeAt(fromIndex)
                order.add(toIndex, item)
                val checkedItem = toggles.removeAt(fromIndex)
                toggles.add(toIndex, checkedItem)
                workingOrder = order
                workingToggles = toggles
            }
        }

        val sectionItems = workingOrder.mapNotNull { sectionId ->
            val def = sectionDefs[sectionId] ?: return@mapNotNull null
            ToggleItem(
                id = def.id,
                iconRes = def.iconRes,
                label = stringResource(def.labelRes),
                preferenceKey = def.preferenceKey,
                defaultValue = def.defaultValue
            )
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            items = sectionItems,
            lazyListState = lazyListState,
            onMove = moveItem,
            enforceMinOneChecked = true,
            checkedStatesOverride = workingToggles.toList(),
            onCheckedChange = { index, newValue ->
                val newToggles = workingToggles.toMutableList()
                newToggles[index] = newValue
                workingToggles = newToggles
            },
            onReset = {
                workingOrder = defaultHomeSectionOrder.toMutableList()
                workingToggles = defaultHomeSectionOrder.map { id ->
                    sectionDefs[id]?.defaultValue ?: true
                }.toMutableList()
            },
            onCancel = {
                hideDialog()
            },
            onConfirm = {
                val toggleMap = mutableMapOf<String, Boolean>()
                workingOrder.forEachIndexed { index, id ->
                    toggleMap[id] = workingToggles[index]
                }
                savePrefs(prefs, workingOrder, toggleMap)
                Toaster.s(R.string.settings_preference_saved_message)
                hideDialog()
            }
        )
    }
    fun reset(context: Context) {
        val prefs = context.preferences
        val defaultToggles = buildSectionDefs().mapValues { it.value.defaultValue }
        savePrefs(prefs, defaultHomeSectionOrder, defaultToggles)
    }
}
