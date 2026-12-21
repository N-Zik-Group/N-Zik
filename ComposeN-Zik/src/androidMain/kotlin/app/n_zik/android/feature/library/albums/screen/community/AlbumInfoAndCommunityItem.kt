// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.albums.screen.community

import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.feature.metadata.components.community.InfoAndCommunity
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper
import app.n_zik.android.models.Album
import app.n_zik.android.core.coroutines.NzikDispatchers

private const val ALBUM_INSIGHTS_ROUTE = "albumInsights"

internal fun LazyListScope.albumInfoAndCommunityItem(
    album: Album?,
    browseId: String,
    albumArtistId: String?,
    description: String,
    translate: Translate,
    translator: Translator,
    languageDestination: Language?,
    mbPausedSeconds: Long,
    mbSyncing: Boolean,
    initialSongsLoading: Boolean,
    coroutineScope: CoroutineScope,
    onMbSyncingChange: (Boolean) -> Unit,
    onMbPausedSecondsChange: (Long) -> Unit,
    navController: NavController,
) {
    item("info_and_community") {
        InfoAndCommunity(
            modifier = Modifier.animateItem(placementSpec = null).animateContentSize(),
            rating = album?.rating,
            ratingVotes = album?.ratingVotes,
            year = album?.year,
            countryCode = null,
            keywords = album?.keywords,
            links = album?.links,
            bio = album?.wikipediaInfo ?: album?.description ?: description,
            translate = translate,
            translator = translator,
            languageDestination = languageDestination,
            lastSyncAt = album?.mbLastFetch,
            lastSyncFailed = album?.mbLastFetch != null && album?.genres == null,
            pausedForSeconds = mbPausedSeconds,
            isSyncing = mbSyncing,
            isLoading = initialSongsLoading,
            onResyncClick = {
                album?.id?.let { id ->
                    coroutineScope.launch(NzikDispatchers.DATA) {
                        onMbSyncingChange(true)
                        try {
                            val success = MBMetadataHelper.Default.onAlbumViewed(id, force = true)
                            val paused = MBMetadataHelper.Default.circuitOpenRemainingSeconds()
                            onMbPausedSecondsChange(paused)
                            when {
                                success -> Toaster.s(R.string.metadata_musicbrainz_resync_success)
                                paused > 0 -> Toaster.e(
                                    appTextResources().getString(R.string.metadata_musicbrainz_resync_paused, (paused / 60).coerceAtLeast(1))
                                )
                                else -> Toaster.e(R.string.metadata_musicbrainz_resync_error)
                            }
                        } finally {
                            onMbSyncingChange(false)
                        }
                    }
                }
            },
            onInsightsClick = {
                val path = "$ALBUM_INSIGHTS_ROUTE/${Uri.encode(browseId)}"
                val artistId = albumArtistId?.takeUnless {
                    album?.authorsText?.startsWith(MODIFIED_PREFIX, true) == true
                }
                navController.navigate(
                    if (artistId != null) "$path?artistId=${Uri.encode(artistId)}" else path
                )
            }
        )
    }
}
