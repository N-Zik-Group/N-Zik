package app.n_zik.android.components.ui.screens.artist

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator

import app.n_zik.android.components.musicbrainz.InfoAndCommunity
import app.n_zik.android.components.ui.screens.album.Translate
import app.n_zik.android.models.Artist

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
