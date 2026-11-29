package app.n_zik.android.playback.services.automotive.browse.handlers

import app.n_zik.android.playback.services.automotive.session.retainScannedAutoSongs

import kotlin.time.Duration.Companion.days

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.components.ui.screens.home.quickpicks.QUICK_PICKS_GRID_ROWS
import app.n_zik.android.components.ui.screens.home.quickpicks.fillQuickPicksRecommendationSlots
import app.n_zik.android.core.database.Database
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.LocalRecommandationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.playEventsTypeKey
import app.n_zik.android.utils.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.relatedPage

/** Mirrors the phone Quick Picks assembly while discovery is available online. */
class QuickPicksBrowseHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId == AutoSessionConstants.ID_QUICK_PICKS

    private companion object {
        /** Same all-time window the app uses for the MostPlayed trending. */
        val ALL_TIME_FROM_MS = 18250.days.inWholeMilliseconds

        /** Same default related-page seed the app uses when there is no local history. */
        const val DEFAULT_RELATED_SEED = "4NRXx6U8ABQ"

        // A car list has no grid viewport; use the phone's portrait grid as the baseline.
        const val INITIAL_RECOMMENDATION_SLOTS = 2 * QUICK_PICKS_GRID_ROWS
    }

    // Bound each provider attempt so a slow car network cannot stall discovery.
    private suspend fun <T> fetchSection( label: String, attemptTimeout: Long = 5_000, block: suspend () -> T ): T? {
        val first = withTimeoutOrNull(attemptTimeout) { runCatching { block() }.getOrNull() }
        if (first != null) return first
        Timber.tag("QuickPicksBrowseHandler").w("$label empty or timed out after ${attemptTimeout}ms — retrying once")
        delay(1_000)
        return withTimeoutOrNull(attemptTimeout) { runCatching { block() }.getOrNull() }
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        if (!access.online) return emptyList()
        val luckyItem = MediaItem.Builder()
            .setMediaId(AutoSessionConstants.ID_LUCKY_SHUFFLE)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(context.getString(R.string.automotive_action_lucky_shuffle))
                    .setArtworkUri(drawableUri(context, R.drawable.smart_shuffle))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()

        // Same settings the in-app row reads
        val prefs = appContext().preferences
        val playEventType = prefs.getEnum(playEventsTypeKey, PlayEventsType.MostPlayed)
        val parentalControl = AutoParentalControl(context)
        val localCount = prefs.getEnum("LocalRecommandationsNumber", LocalRecommandationsNumber.SixQ).value
        val useLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse

        // 1. Local trending — same queries, filters and count as the app
        val trendingList = when (playEventType) {
            PlayEventsType.MostPlayed ->
                database.eventTable.findSongsMostPlayedBetween( from = ALL_TIME_FROM_MS, limit = localCount ).first()
            PlayEventsType.LastPlayed ->
                database.eventTable.findSongsLastPlayed( limit = localCount ).first()
            PlayEventsType.CasualPlayed ->
                database.eventTable.findSongsMostPlayedBetween( from = 0, limit = 100 ).first()
        }.let { songs ->
            val distinct = retainScannedAutoSongs(context, songs).distinctBy { it.id }
                .filter { parentalControl.allowsTitle(it.title) }
            if (playEventType == PlayEventsType.CasualPlayed) distinct.shuffled().take(localCount)
            else distinct.take(localCount)
        }

        val keepFirstHistorySong = playEventType != PlayEventsType.CasualPlayed
        val seed = trendingList.map(Song::id).hashCode()
        val historySlots = fillQuickPicksRecommendationSlots(
            previous = emptyList(),
            history = trendingList,
            online = emptyList(),
            historyPending = false,
            onlinePending = true,
            keepFirstHistorySong = keepFirstHistorySong,
            seed = seed,
            initialSlots = INITIAL_RECOMMENDATION_SLOTS,
        )

        // Resolve both online sources before publishing a single browse snapshot.
        val (ytmQuickPicks, relatedSongs) = coroutineScope {
            val ytmDeferred = if (access.online && useLogin) {
                async {
                    fetchSection("ytm quick picks") {
                        if (!access.online) emptyList() else YtMusic.getQuickPicks(setLogin = true).getOrNull()?.map { it.asSong } ?: emptyList()
                    } ?: emptyList()
                }
            } else null
            val relatedDeferred = async {
                fetchSection("related page") {
                    if (!access.online) emptyList() else Innertube.relatedPage(
                        videoId = trendingList.firstOrNull { !it.isLocal }?.id ?: DEFAULT_RELATED_SEED,
                        setLogin = useLogin
                    )?.getOrNull()?.songs ?: emptyList()
                } ?: emptyList()
            }
            ytmDeferred?.await().orEmpty() to relatedDeferred.await()
        }

        val suggestions = (ytmQuickPicks + relatedSongs.map { it.asSong })
            .filter { parentalControl.allowsTitle(it.title) }
        val candidateList = fillQuickPicksRecommendationSlots(
            previous = historySlots,
            history = trendingList,
            online = suggestions,
            historyPending = false,
            onlinePending = false,
            keepFirstHistorySong = keepFirstHistorySong,
            seed = seed,
            initialSlots = INITIAL_RECOMMENDATION_SLOTS,
        ).filterNotNull()

        Timber.tag("QuickPicksBrowseHandler").d(
            "Quick picks loaded -> local: ${trendingList.size}, ytb: ${ytmQuickPicks.size}, " +
                "related: ${relatedSongs.size}, total: ${candidateList.size}, personalized: $useLogin"
        )

        if (!access.online) return emptyList()
        val items = candidateList.map { song -> CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal) }
        if (!access.online) return emptyList()
        return (listOf(luckyItem) + items).distinctBy { it.mediaId }
    }
}
