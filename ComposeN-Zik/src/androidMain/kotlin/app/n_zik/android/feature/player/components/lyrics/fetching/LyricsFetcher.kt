package app.n_zik.android.feature.player.components.lyrics.fetching

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CoroutineScope

import app.n_zik.android.R
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.playback.services.streaming.isCanonicalLocalPlaybackKey
import app.n_zik.android.core.media.playerTrackName

// The Room flow serializes attempts for the selected song.
internal var globalLastKaraokeAttemptMediaId: String? = null
internal var globalLastSyncedAttemptMediaId: String? = null
internal var globalLastUnSyncedAttemptMediaId: String? = null

/** Makes the selected providers eligible for a new attempt. */
fun resetGlobalAttemptForType(type: LyricsType) {
    when (type) {
        LyricsType.Karaoke -> globalLastKaraokeAttemptMediaId = null
        LyricsType.Synced -> globalLastSyncedAttemptMediaId = null
        LyricsType.Unsynced -> globalLastUnSyncedAttemptMediaId = null
        LyricsType.Auto -> {
            globalLastKaraokeAttemptMediaId = null
            globalLastSyncedAttemptMediaId = null
            globalLastUnSyncedAttemptMediaId = null
        }
    }
}

@Composable
internal fun LyricsFetcher(
    mediaId: String,
    lyricsType: LyricsType,
    checkLyrics: Boolean,
    artistName: String?,
    title: String?,
    mediaMetadata: MediaMetadata,
    durationProvider: () -> Long,
    @Suppress("UNUSED_PARAMETER") coroutineScope: CoroutineScope, // Kept for API compatibility; the fetch chain runs under this effect's structured scope
    playerEnableLyricsPopupMessage: Boolean,
    onLyricsUpdated: (Lyrics?) -> Unit,
    onErrorUpdated: (Boolean) -> Unit,
    onCheckedLrcUpdated: (Boolean) -> Unit,
    onCheckedKugouUpdated: (Boolean) -> Unit,
    onCheckedInnertubeUpdated: (Boolean) -> Unit,
    onFetchingStateChanged: (Boolean) -> Unit,
    enabledProviders: Set<LyricsProvider>,
    onProviderSelectionChanged: () -> Unit
) {
    if (LocalThemePreview.current != null) {
        LaunchedEffect(mediaId, lyricsType) {
            onLyricsUpdated(ThemePreviewDemo.lyrics(mediaId, lyricsType))
            onFetchingStateChanged(false)
        }
        return
    }
    val context = LocalContext.current
    val connected by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val offline by OfflineMode.rememberEnabled()
    val online = connected && !offline
    var previousLyricsType by remember { mutableStateOf(lyricsType) }
    var previousCheckLyrics by remember { mutableStateOf(checkLyrics) }
    var previousProviders by remember { mutableStateOf(enabledProviders) }
    val lookupTitle = playerTrackName(
        title, context.getString(R.string.metadata_unknown_title),
        isLocal = mediaId.substringAfterLast('/').isCanonicalLocalPlaybackKey(),
    )
    LaunchedEffect(mediaId, lyricsType, checkLyrics, lookupTitle, artistName, mediaMetadata.albumTitle, enabledProviders, online) {
        val explicitlyRetried = checkLyrics != previousCheckLyrics
        if (explicitlyRetried) {
            resetGlobalAttemptForType(LyricsType.Auto)
            previousCheckLyrics = checkLyrics
            onLyricsUpdated(null)
        }

        if (lyricsType != previousLyricsType) {
            resetGlobalAttemptForType(LyricsType.Auto)
            previousLyricsType = lyricsType
            onLyricsUpdated(null)
        }

        if (enabledProviders != previousProviders) {
            resetGlobalAttemptForType(LyricsType.Auto)
            previousProviders = enabledProviders
            onProviderSelectionChanged()
        }

        LyricsFetchWorker().fetch(
            context = context,
            mediaId = mediaId,
            lyricsType = lyricsType,
            artistName = artistName,
            title = lookupTitle,
            mediaMetadata = mediaMetadata,
            durationProvider = durationProvider,
            playerEnableLyricsPopupMessage = playerEnableLyricsPopupMessage,
            onLyricsUpdated = onLyricsUpdated,
            onErrorUpdated = onErrorUpdated,
            onCheckedLrcUpdated = onCheckedLrcUpdated,
            onCheckedKugouUpdated = onCheckedKugouUpdated,
            onCheckedInnertubeUpdated = onCheckedInnertubeUpdated,
            onFetchingStateChanged = onFetchingStateChanged,
            enabledProviders = if (online) enabledProviders else emptySet(),
            forceAutoRetry = explicitlyRetried,
        )
    }
}
