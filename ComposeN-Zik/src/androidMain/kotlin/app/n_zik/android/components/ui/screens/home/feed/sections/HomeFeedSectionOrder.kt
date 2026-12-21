package app.n_zik.android.components.ui.screens.home.feed.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber

import app.n_zik.android.core.settings.quickPicksSectionOrderKey
import app.n_zik.android.core.settings.rememberPreference

internal const val showQuickAccessKey = "showQuickAccess"
internal const val showHomeHistoryKey = "showHomeHistory"

internal val defaultHomeSectionOrder = listOf(
    "quick_access",
    "tips",
    "history",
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

internal fun homeSectionOrder(serialized: String): List<String> {
    if (serialized.isBlank()) return defaultHomeSectionOrder
    val saved = try {
        Json.decodeFromString<List<String>>(serialized)
    } catch (error: SerializationException) {
        Timber.tag("QuickPicks").w("Invalid section order")
        return defaultHomeSectionOrder
    }
    val result = saved.filter { it in defaultHomeSectionOrder }.distinct().toMutableList()
    if ("tips" !in result) result.add(0, "tips")
    if ("quick_access" !in result) result.add(result.indexOf("tips"), "quick_access")
    if ("history" !in result) result.add(result.indexOf("tips") + 1, "history")
    return result + (defaultHomeSectionOrder - result.toSet())
}

@Composable
internal fun rememberHomeSectionOrder(): List<String> {
    val serialized by rememberPreference(quickPicksSectionOrderKey, "")
    return remember(serialized) { homeSectionOrder(serialized) }
}
