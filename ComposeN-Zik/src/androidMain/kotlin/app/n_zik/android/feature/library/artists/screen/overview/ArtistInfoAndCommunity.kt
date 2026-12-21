package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.feature.metadata.components.community.InfoAndCommunity
import app.n_zik.android.feature.library.albums.screen.community.Translate
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper
import app.n_zik.android.models.Artist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.requests.artist.ArtistPage

internal fun LazyListScope.artistInfoAndCommunity(
    localArtist: Artist?,
    description: String?,
    translate: Translate,
    translator: Translator,
    languageDestination: Language?,
    mbPausedSeconds: Long,
    mbSyncing: Boolean,
    onResyncClick: () -> Unit,
    onInsightsClick: () -> Unit,
) {
    item("info_and_community") {
        InfoAndCommunity(
            modifier = Modifier.animateItem(placementSpec = null).animateContentSize(),
            rating = localArtist?.rating,
            ratingVotes = localArtist?.ratingVotes,
            year = localArtist?.beginYear?.toString(),
            countryCode = localArtist?.countryCode,
            keywords = localArtist?.keywords,
            links = localArtist?.links,
            bio = localArtist?.wikipediaBio ?: description,
            translate = translate,
            translator = translator,
            languageDestination = languageDestination,
            lastSyncAt = localArtist?.mbLastFetch,
            lastSyncFailed = localArtist?.mbLastFetch != null && localArtist?.genres == null,
            pausedForSeconds = mbPausedSeconds,
            isSyncing = mbSyncing,
            onResyncClick = onResyncClick,
            onInsightsClick = onInsightsClick,
        )
    }
}

private const val ARTIST_INSIGHTS_ROUTE = "artistInsights"

internal fun LazyListScope.artistOverviewInfoAndCommunity(
    query: String,
    artistPage: ArtistPage,
    localArtist: Artist?,
    translate: Translate,
    translator: Translator,
    languageDestination: Language?,
    mbPausedSeconds: Long,
    mbSyncing: Boolean,
    scope: CoroutineScope,
    navController: NavController,
    onMbSyncingChange: (Boolean) -> Unit,
    onMbPausedSecondsChange: (Long) -> Unit,
) {
    if (query.isNotBlank()) return
    artistInfoAndCommunity(
        localArtist = localArtist,
        description = artistPage.description,
        translate = translate,
        translator = translator,
        languageDestination = languageDestination,
        mbPausedSeconds = mbPausedSeconds,
        mbSyncing = mbSyncing,
        onResyncClick = {
            val id = localArtist?.id ?: artistPage.artist.key
            scope.launch(NzikDispatchers.DATA) {
                onMbSyncingChange(true)
                try {
                    val success = MBMetadataHelper.Default.onArtistViewed(id, force = true)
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
        },
        onInsightsClick = {
            val id = localArtist?.id ?: artistPage.artist.key
            navController.navigate("$ARTIST_INSIGHTS_ROUTE/$id")
        },
    )
}
