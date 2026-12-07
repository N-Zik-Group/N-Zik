@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.layout.add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray

import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.quickPicksSectionOrderKey

private val defaultQuickPicksSectionOrder = listOf(
    "tips",
    "fresh_finds_old_favorites",
    "mixed_for_you",
    "forgotten_favorites",
    "your_daily_discover",
    "fresh_new_music",
    "new_releases",
    "new_albums_artists",
    "new_albums",
    "albums_for_you",
    "related_albums",
    "my_top",
    "rewind",
    "similar_artists",
    "todays_biggest_hits",
    "all_hits",
    "playlists_might_like",
    "featured_playlists",
    "trending_community_playlists",
    "from_the_community",
    "trending_songs_for_you",
    "top_music_videos",
    "cover_and_remixes",
    "trending_in_shorts",
    "music_videos_for_you",
    "live_performances",
    "moods",
    "moods_genres",
    "generic_ytm_sections",
    "charts"
)

@Composable
internal fun rememberQuickPicksSectionOrder(): List<String> {
    val context = LocalContext.current
    return remember {
        val prefs = context.preferences
        val orderSerialized = prefs.getString(quickPicksSectionOrderKey, "") ?: ""
        if (orderSerialized.isBlank()) {
            defaultQuickPicksSectionOrder
        } else {
            try {
                val arr = JSONArray(orderSerialized)
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    list.add(arr.getString(i))
                }
                val validIds = defaultQuickPicksSectionOrder
                val result = list.filter { it in validIds }.toMutableList()
                for (id in validIds) {
                    if (id !in result) result.add(id)
                }
                result
            } catch (_: Exception) {
                defaultQuickPicksSectionOrder
            }
        }
    }
}
