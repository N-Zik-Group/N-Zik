package app.n_zik.android.feature.home.screen.songs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSettingsDialog
import app.n_zik.android.design.menu.FilterMenu
import app.n_zik.android.design.menu.originLabelRes
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.home.screen.header.GlassHomeChips
import app.n_zik.android.feature.home.screen.header.GlassHomeFilterChip
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.data.settings.options.CacheType
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.settings.components.data.space.CacheSpaceIndicator
import app.n_zik.android.feature.settings.components.data.space.rememberDownloadCacheLimit
import app.n_zik.android.feature.settings.components.data.space.rememberStreamingCacheLimit
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showCachedPlaylistKey
import app.n_zik.android.data.settings.showDownloadedPlaylistKey
import app.n_zik.android.data.settings.showFavoritesPlaylistKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
internal fun HomeSongsFilters(
    builtInPlaylist: BuiltInPlaylist,
    showOnDeviceChip: Boolean,
    showOriginFilter: Boolean,
    filterBy: () -> FilterBy,
    onPlaylistChanged: (BuiltInPlaylist) -> Unit,
    onFilterChanged: (FilterBy) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding( bottom = 8.dp )
            .fillMaxWidth()
    ) {
        Column {
            val showFavoritesPlaylist by rememberPreference( showFavoritesPlaylistKey, true )
            val showCachedPlaylist by rememberPreference( showCachedPlaylistKey, true )
            val showMyTopPlaylist by rememberPreference( showMyTopPlaylistKey, true )
            val showDownloadedPlaylist by rememberPreference( showDownloadedPlaylistKey, true )
            val showHistoryPlaylist by rememberPreference(showHistoryPlaylistKey, true)
            val showDislikedChip by rememberPreference( excludeDislikedSongsKey, DislikeMode.Enabled )
            val homeSongsOrderPref by rememberPreference( homeSongsOrderKey, "" )
            val chips = remember( showFavoritesPlaylist, showCachedPlaylist, showMyTopPlaylist, showDownloadedPlaylist, showHistoryPlaylist, showOnDeviceChip, showDislikedChip, homeSongsOrderPref ) {
                val toggleMap = mapOf(
                    "favorites" to showFavoritesPlaylist,
                    "cached" to showCachedPlaylist,
                    "downloaded" to showDownloadedPlaylist,
                    "history" to showHistoryPlaylist,
                    "top" to showMyTopPlaylist,
                    "on_device" to showOnDeviceChip,
                    "disliked" to showDislikedChip.isEnabled
                )
                val builtinMap = mapOf(
                    "all" to BuiltInPlaylist.All,
                    "favorites" to BuiltInPlaylist.Favorites,
                    "cached" to BuiltInPlaylist.Offline,
                    "downloaded" to BuiltInPlaylist.Downloaded,
                    "history" to BuiltInPlaylist.History,
                    "top" to BuiltInPlaylist.Top,
                    "on_device" to BuiltInPlaylist.OnDevice,
                    "disliked" to BuiltInPlaylist.Disliked
                )
                val order = HomeSongsSettingsDialog.parseOrder(homeSongsOrderPref)
                buildList {
                    for (id in order) {
                        if (id == "all" || toggleMap[id] == true) {
                            builtinMap[id]?.let { add(it) }
                        }
                    }
                }
            }

            GlassHomeChips(
                contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                chips = chips,
                currentValue = builtInPlaylist,
                onValueUpdate = { onPlaylistChanged(it) },
                modifier = Modifier
            )

            AnimatedVisibility(
                modifier = Modifier.padding(start = 16.dp),
                visible = showOriginFilter,
                enter = fadeIn(animationSpec = tween(200)) + expandVertically(animationSpec = tween(200)),
                exit = fadeOut(animationSpec = tween(200)) + shrinkVertically(animationSpec = tween(200))
            ) {
                val menuState = LocalMenuState.current
                GlassHomeFilterChip(
                    label = {
                        Text(
                            text = stringResource(filterBy().originLabelRes)
                        )
                    },
                    selected = true,
                    shape = uiRoundnessShape(),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colorPalette().background1,
                        labelColor = colorPalette().text,
                        selectedContainerColor = colorPalette().accent,
                        selectedLabelColor = colorPalette().onAccent,
                    ),
                    onClick = {
                        menuState.display {
                            FilterMenu(selected = filterBy()) { selected ->
                                onFilterChanged(selected)
                                menuState.hide()
                            }
                        }
                    }
                )
            }

            val streamingCacheLimit = rememberStreamingCacheLimit()
            val downloadCacheLimit = rememberDownloadCacheLimit()

            val showCacheIndicator = when (builtInPlaylist) {
                BuiltInPlaylist.Offline -> streamingCacheLimit.bytes != null
                BuiltInPlaylist.Downloaded -> downloadCacheLimit.persistentMaxBytes != null
                else -> false
            }

            AnimatedVisibility(
                modifier = Modifier.padding(start = 16.dp),
                visible = showCacheIndicator
            ) {
                CacheSpaceIndicator(
                    cacheType = when (builtInPlaylist) {
                        BuiltInPlaylist.Downloaded -> CacheType.DownloadedSongs
                        BuiltInPlaylist.Offline -> CacheType.CachedSongs
                        else -> CacheType.CachedSongs
                    },
                    downloadCacheLimit = downloadCacheLimit,
                    streamingCacheLimit = streamingCacheLimit,
                )
            }
        }
    }
}
