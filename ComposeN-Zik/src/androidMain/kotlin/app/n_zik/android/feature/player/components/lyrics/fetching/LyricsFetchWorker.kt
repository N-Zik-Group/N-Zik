package app.n_zik.android.feature.player.components.lyrics.fetching

import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.betterlyrics.BetterLyrics
import app.n_zik.android.betterlyrics.TTMLParser
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.feature.player.components.lyrics.rendering.parseSyncedSentences
import app.n_zik.android.models.Lyrics
import app.n_zik.android.playback.services.streaming.isCanonicalRemotePlaybackKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.lyrics
import app.n_zik.innertube.requests.playback.timedLyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

internal class LyricsPreloadInterrupted : Exception()

private const val TAG = "LyricsFetcher"
private const val DURATION_WAIT_MILLIS = 5_000L

/** Keeps provider work and UI callbacks in the caller’s per-song coroutine. */
class LyricsFetchWorker(
    private val dataDispatcher: CoroutineDispatcher = NzikDispatchers.DATA,
    private val mediaDispatcher: CoroutineDispatcher = NzikDispatchers.MEDIA,
    private val uiDispatcher: CoroutineDispatcher = NzikDispatchers.UI,
    // Injection avoids mocking suspend functions returning Kotlin Result.
    private val searchLrcLib: suspend (String, String, String?, Duration) -> Result<LrcLib.LyricsVariants>? =
        LrcLib::searchLyrics,
    private val kuGouLyrics: suspend (String, String, Long) -> Result<KuGou.Lyrics?>? =
        { artist, title, duration -> KuGou.lyrics(artist, title, duration) },
    private val innertubeLyrics: suspend (String) -> Result<String?>? =
        { videoId -> Innertube.lyrics(videoId) },
    private val youtubeMusicLyrics: suspend (String) -> String? = { videoId ->
        Innertube.timedLyrics(videoId)?.let(LyricsFileCodec::fromYouTubeMusic)
    },
) {
    private enum class Lookup(
        val provider: LyricsProvider,
        val label: Int,
        val brand: Int,
        val type: LyricsType
    ) {
        BetterKaraoke(LyricsProvider.BetterLyrics, R.string.lyrics_provider_betterlyrics_karaoke_label,
            R.string.lyrics_brand_betterlyrics, LyricsType.Karaoke),
        BetterSynced(LyricsProvider.BetterLyrics, R.string.lyrics_provider_betterlyrics_synced_label,
            R.string.lyrics_brand_betterlyrics, LyricsType.Synced),
        LrcSynced(LyricsProvider.LrcLib, R.string.lyrics_provider_lrclib_synced_label,
            R.string.lyrics_brand_lrclib, LyricsType.Synced),
        KuGouSynced(LyricsProvider.KuGou, R.string.lyrics_provider_kugou_synced_label,
            R.string.lyrics_brand_kugou, LyricsType.Synced),
        YouTubeMusicSynced(LyricsProvider.YouTubeMusic, R.string.lyrics_provider_youtube_music_synced_label,
            R.string.lyrics_brand_youtube_music, LyricsType.Synced),
        LrcUnsynced(LyricsProvider.LrcLib, R.string.lyrics_provider_lrclib_unsynced_label,
            R.string.lyrics_brand_lrclib, LyricsType.Unsynced),
        YouTubeUnsynced(LyricsProvider.YouTube, R.string.lyrics_provider_youtube_unsynced_label,
            R.string.onboarding_accounts_youtube, LyricsType.Unsynced)
    }

    /** Observe the current cache and attempt an ordered, mode-specific lookup when needed. */
    suspend fun fetch(
        context: Context,
        mediaId: String,
        lyricsType: LyricsType,
        artistName: String?,
        title: String?,
        mediaMetadata: MediaMetadata,
        durationProvider: () -> Long,
        playerEnableLyricsPopupMessage: Boolean,
        onLyricsUpdated: (Lyrics?) -> Unit,
        onErrorUpdated: (Boolean) -> Unit,
        onCheckedLrcUpdated: (Boolean) -> Unit,
        onCheckedKugouUpdated: (Boolean) -> Unit,
        onCheckedInnertubeUpdated: (Boolean) -> Unit,
        onFetchingStateChanged: (Boolean) -> Unit,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet(),
        forceAutoRetry: Boolean = false,
    ) = withContext(dataDispatcher) {
        val callbacks = FetchCallbacks(
            context, playerEnableLyricsPopupMessage, onLyricsUpdated, onErrorUpdated, onCheckedLrcUpdated,
            onCheckedKugouUpdated, onCheckedInnertubeUpdated, onFetchingStateChanged,
        )
        val track = LookupTrack(mediaId, lyricsType, artistName.orEmpty(), title.orEmpty(), mediaMetadata, durationProvider)
        // Room emissions from our own writes must not retry a stale row during this collection.
        val attempted = mutableSetOf<Lookup>()
        val hasTitle = !title.isNullOrBlank()
        val timedById = LyricsProvider.YouTubeMusic in enabledProviders && mediaId.isCanonicalRemotePlaybackKey()
        var pendingAutoRetry = forceAutoRetry
        Database.lyricsTable.findAllBySongId(mediaId).collect { allLyrics ->
            val needs = LyricsDecisionMaker.evaluateFetchNeeds(
                mediaId = mediaId,
                lyricsType = lyricsType,
                allLyrics = allLyrics,
                globalLastKaraokeAttemptMediaId = globalLastKaraokeAttemptMediaId,
                globalLastSyncedAttemptMediaId = globalLastSyncedAttemptMediaId,
                globalLastUnSyncedAttemptMediaId = globalLastUnSyncedAttemptMediaId,
                now = System.currentTimeMillis(),
                forceAutoRetry = pendingAutoRetry,
                hasTrackTitle = hasTitle,
                canFetchTimedById = timedById,
            )
            val cached = needs.currentLyrics
            val lookups = lookupsFor(lyricsType, needs).filter { lookup ->
                lookup.provider in enabledProviders && lookup !in attempted && lookup.eligible(hasTitle, timedById)
            }
            withContext(uiDispatcher) { callbacks.started(cached, lookups.isNotEmpty(), hasTitle) }
            if (lookups.isEmpty()) return@collect
            val refreshWordTimedCache = shouldRefreshWordTimings(lyricsType, pendingAutoRetry, cached)
            pendingAutoRetry = false
            try {
                val found = findLyrics(
                    track, lookups, needs, allLyrics, attempted, refreshWordTimedCache, callbacks,
                )
                withContext(uiDispatcher) { callbacks.completed(found, cached) }
            } finally {
                withContext(uiDispatcher) { onFetchingStateChanged(false) }
            }
        }
    }

    private fun Lookup.eligible(hasTitle: Boolean, timedById: Boolean) = when (this) {
        Lookup.YouTubeMusicSynced -> timedById
        Lookup.YouTubeUnsynced -> true
        else -> hasTitle
    }

    private fun shouldRefreshWordTimings(lyricsType: LyricsType, pendingAutoRetry: Boolean, cached: Lyrics?) =
        lyricsType == LyricsType.Auto && !pendingAutoRetry &&
            cached?.type == LyricsType.Karaoke.name && hasWordTimings(cached.data.orEmpty())

    private class LookupTrack(
        val mediaId: String,
        val mode: LyricsType,
        val artist: String,
        val title: String,
        val metadata: MediaMetadata,
        val durationProvider: () -> Long,
    )

    private suspend fun findLyrics(
        track: LookupTrack,
        lookups: List<Lookup>,
        needs: FetchNeeds,
        allLyrics: List<Lyrics>,
        attempted: MutableSet<Lookup>,
        refreshWordTimedCache: Boolean,
        callbacks: FetchCallbacks,
    ): Boolean {
        val needsMetadata = lookups.any { it != Lookup.YouTubeUnsynced && it != Lookup.YouTubeMusicSynced }
        val duration = if (needsMetadata) awaitDuration(track.durationProvider) else 0L
        val album = if (needsMetadata) track.metadata.albumTitle?.toString()
            ?: Database.albumTable.findBySongId(track.mediaId).firstOrNull()?.title else null
        val lrcLibLyrics = lrcVariants(track, album, duration)
        val interrupted = mutableSetOf<LyricsType>()
        for ((index, lookup) in lookups.withIndex()) {
            val lyrics = lookupLyrics(
                lookup, track.mode, track.mediaId, track.artist, track.title, album, duration,
                { interrupted.add(lookup.type) }, lrcLibLyrics,
            )?.takeUnless { refreshWordTimedCache && it.type != LyricsType.Karaoke.name }
            currentCoroutineContext().ensureActive()
            attempted.add(lookup)
            val found = acceptLyrics(lyrics, track.mode, lookup, needs, allLyrics)
            val finishedFormat = lookups.getOrNull(index + 1)?.type != lookup.type
            if (found || lookup.finished(finishedFormat, interrupted, track.title.isNotBlank())) {
                markAttempted(track.mediaId, lookup.type)
            }
            withContext(uiDispatcher) { callbacks.checked(lookup, found, lyrics, attempted) }
            if (found) {
                if (lookup == Lookup.BetterKaraoke && lyrics?.type == LyricsType.Synced.name) {
                    markAttempted(track.mediaId, LyricsType.Synced)
                }
                // Suppress remaining candidates for this observation only.
                attempted.addAll(lookups)
                return true
            }
        }
        return false
    }

    private fun lrcVariants(track: LookupTrack, album: String?, duration: Long): suspend () -> LrcLib.LyricsVariants? {
        var variants: LrcLib.LyricsVariants? = null
        return {
            // Retry at the plain-text fallback if the previous search failed.
            variants ?: searchLrcLib(track.artist, track.title, album, duration.milliseconds)?.getOrThrow()
                ?.also { variants = it }
        }
    }

    private suspend fun acceptLyrics(
        lyrics: Lyrics?,
        lyricsType: LyricsType,
        lookup: Lookup,
        needs: FetchNeeds,
        allLyrics: List<Lyrics>,
    ): Boolean {
        // A line-only BetterLyrics result must not replace a fresh synced row.
        val keepCachedSync = lyricsType == LyricsType.Auto && lookup == Lookup.BetterKaraoke &&
            lyrics?.type == LyricsType.Synced.name && !needs.needSyncedFetch &&
            allLyrics.any { it.type == LyricsType.Synced.name && !it.data.isNullOrBlank() }
        return lyrics != null && (keepCachedSync || saveLyricsSafe(lyrics))
    }

    // An ID-only miss leaves metadata-based providers eligible when the title arrives.
    private fun Lookup.finished(last: Boolean, interrupted: Set<LyricsType>, hasTitle: Boolean) =
        last && type !in interrupted && (hasTitle || this != Lookup.YouTubeMusicSynced)

    private inner class FetchCallbacks(
        private val context: Context,
        private val playerEnableLyricsPopupMessage: Boolean,
        private val onLyricsUpdated: (Lyrics?) -> Unit,
        private val onErrorUpdated: (Boolean) -> Unit,
        private val onCheckedLrcUpdated: (Boolean) -> Unit,
        private val onCheckedKugouUpdated: (Boolean) -> Unit,
        private val onCheckedInnertubeUpdated: (Boolean) -> Unit,
        private val onFetchingStateChanged: (Boolean) -> Unit,
    ) {
        fun started(cached: Lyrics?, fetching: Boolean, hasTitle: Boolean) {
            onLyricsUpdated(cached)
            onFetchingStateChanged(fetching)
            if (!fetching && cached == null && hasTitle) {
                onErrorUpdated(true)
                markAllChecked()
            }
        }

        fun completed(found: Boolean, cached: Lyrics?) {
            onErrorUpdated(!found && cached == null)
            if (!found) markAllChecked()
        }

        private fun markAllChecked() {
            onCheckedLrcUpdated(true)
            onCheckedKugouUpdated(true)
            onCheckedInnertubeUpdated(true)
        }

        fun checked(lookup: Lookup, found: Boolean, lyrics: Lyrics?, attempted: Set<Lookup>) {
            when (lookup.provider) {
                LyricsProvider.BetterLyrics, LyricsProvider.LrcLib -> onCheckedLrcUpdated(true)
                LyricsProvider.KuGou -> onCheckedKugouUpdated(true)
                LyricsProvider.YouTube, LyricsProvider.YouTubeMusic -> onCheckedInnertubeUpdated(true)
            }
            if (playerEnableLyricsPopupMessage) showResult(lookup, found, lyrics, attempted)
        }

        private fun showResult(lookup: Lookup, found: Boolean, lyrics: Lyrics?, attempted: Set<Lookup>) {
            val brand = context.getString(lookup.brand)
            val syncedFallback = found && lyrics != null && !hasWordTimings(lyrics.data.orEmpty()) &&
                Lookup.BetterKaraoke in attempted && lookup.type != LyricsType.Unsynced
            if (syncedFallback) {
                val message = context.getString(
                    R.string.lyrics_karaoke_unavailable_synced_fallback_format,
                    context.getString(R.string.lyrics_brand_betterlyrics),
                    brand,
                )
                Toaster.w("$message. ${context.getString(R.string.lyrics_karaoke_upgrade_hint)}")
            } else {
                val label = context.getString(lookup.label, brand)
                if (found) Toaster.s(R.string.lyrics_provider_found_format, label)
                else Toaster.e(R.string.lyrics_provider_missing_format, label, duration = Toast.LENGTH_LONG)
            }
        }
    }
    /** A single download lookup must not update playback attempts or observe Room indefinitely. */
    internal suspend fun preload(
        mode: LyricsType,
        enabled: Set<LyricsProvider>,
        mediaId: String,
        artist: String,
        title: String,
        duration: Long,
        cached: Set<String> = emptySet(),
        eligible: () -> Boolean = { true },
    ): Lyrics? {
        fun missing(type: LyricsType) = (mode == LyricsType.Auto || mode == type) && type.name !in cached
        val needs = FetchNeeds(
            currentLyrics = null,
            needKaraokeFetch = missing(LyricsType.Karaoke),
            needSyncedFetch = missing(LyricsType.Synced),
            needUnsyncedFetch = missing(LyricsType.Unsynced),
        )
        var variants: LrcLib.LyricsVariants? = null
        for (lookup in lookupsFor(mode, needs)) {
            if (lookup.provider !in enabled) continue
            if (lookup == Lookup.YouTubeMusicSynced || lookup == Lookup.YouTubeUnsynced) {
                if (!mediaId.isCanonicalRemotePlaybackKey()) continue
            } else if (title.isBlank()) continue
            if (!eligible()) throw LyricsPreloadInterrupted()
            val result = lookupLyrics(lookup, mode, mediaId, artist, title, null, duration) {
                variants ?: searchLrcLib(artist, title, null, duration.milliseconds)?.getOrThrow()?.also { variants = it }
            }
            if (!eligible()) throw LyricsPreloadInterrupted()
            if (result != null && result.type !in cached) return result
        }
        return null
    }

    private fun lookupsFor(type: LyricsType, needs: FetchNeeds): List<Lookup> = buildList {
        if ((type == LyricsType.Auto || type == LyricsType.Karaoke) && needs.needKaraokeFetch) {
            add(Lookup.BetterKaraoke)
        }
        if (needs.needSyncedFetch) {
            if (type == LyricsType.Synced ||
                (!needs.needKaraokeFetch && needs.currentLyrics?.type == LyricsType.Synced.name)
            ) {
                add(Lookup.BetterSynced)
            }
            add(Lookup.LrcSynced)
            add(Lookup.KuGouSynced)
            add(Lookup.YouTubeMusicSynced)
        }
        if (needs.needUnsyncedFetch) {
            add(Lookup.LrcUnsynced)
            add(Lookup.YouTubeUnsynced)
        }
    }

    private fun markAttempted(mediaId: String, type: LyricsType) {
        when (type) {
            LyricsType.Karaoke -> globalLastKaraokeAttemptMediaId = mediaId
            LyricsType.Synced -> globalLastSyncedAttemptMediaId = mediaId
            LyricsType.Unsynced -> globalLastUnSyncedAttemptMediaId = mediaId
            LyricsType.Auto -> Unit
        }
    }

    private suspend fun lookupLyrics(
        lookup: Lookup,
        mode: LyricsType,
        mediaId: String,
        artist: String,
        title: String,
        album: String?,
        duration: Long,
        onInterrupted: () -> Unit = {},
        lrcLibLyrics: suspend () -> LrcLib.LyricsVariants?,
    ): Lyrics? {
        val text = try {
            when (lookup) {
                Lookup.BetterKaraoke, Lookup.BetterSynced -> fetchBetterLyrics(
                    artist, title, album, duration, synced = lookup == Lookup.BetterSynced
                )
                Lookup.LrcSynced -> lrcLibLyrics()?.synced?.text
                Lookup.KuGouSynced -> if (duration > 0) {
                    kuGouLyrics(artist, cleanPrefix(title), duration / 1000)?.getOrThrow()?.value
                } else {
                    null
                }
                Lookup.LrcUnsynced -> lrcLibLyrics()?.plain?.let { lrc -> lrc.plainText.ifBlank { lrc.text } }
                Lookup.YouTubeUnsynced -> innertubeLyrics(mediaId)?.getOrThrow()
                Lookup.YouTubeMusicSynced -> youtubeMusicLyrics(mediaId)
            }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            onInterrupted()
            Timber.tag(TAG).w(timeout, "%s lookup timed out", lookup)
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (generateSequence<Throwable>(failure) { it.cause }.take(8).any { it is IOException }) onInterrupted()
            Timber.tag(TAG).w("%s lookup failed (%s)", lookup, failure.javaClass.simpleName)
            null
        }
        if (text.isNullOrBlank()) return null
        if (lookup.type != LyricsType.Unsynced) {
            val hasTimedLyrics = withContext(mediaDispatcher) {
                parseSyncedSentences(text).any { it.text.isNotBlank() }
            }
            if (!hasTimedLyrics) return null
        }
        val type = if (lookup == Lookup.BetterKaraoke && mode == LyricsType.Auto && !hasWordTimings(text)) {
            LyricsType.Synced
        } else {
            lookup.type
        }
        return Lyrics(songId = mediaId, type = type.name, data = text)
    }

    private fun hasWordTimings(text: String): Boolean =
        text.lineSequence().any { it.trimStart().startsWith("<") && ':' in it && '>' in it }

    private suspend fun awaitDuration(readDuration: () -> Long): Long =
        withTimeoutOrNull(DURATION_WAIT_MILLIS) {
            var duration = withContext(uiDispatcher) { readDuration() }
            while (duration == C.TIME_UNSET) {
                delay(100)
                duration = withContext(uiDispatcher) { readDuration() }
            }
            duration
        } ?: 0L

    private suspend fun fetchBetterLyrics(
        artist: String,
        title: String,
        album: String?,
        duration: Long,
        synced: Boolean
    ): String? {
        val ttml = BetterLyrics.fetchTTML(
            artist = artist,
            title = cleanPrefix(title),
            duration = duration.milliseconds.inWholeSeconds.toInt(),
            album = album
        ) ?: return null
        return withContext(mediaDispatcher) {
            val lines = TTMLParser.parseTTML(ttml)
            val output = if (synced) {
                lines.filterNot { it.isBackground }.map {
                    it.copy(words = emptyList(), agent = null, backgroundLines = emptyList())
                }
            } else {
                lines
            }
            TTMLParser.toLRC(output)
        }
    }

    /** Recheck inside the write transaction so a concurrent manual edit always wins. */
    private suspend fun upsertUnlessEdited(lyrics: Lyrics) = Database.transaction {
        val stored = lyricsTable.findBySongIdAndType(lyrics.songId, lyrics.type).firstOrNull()
        if (stored?.isEdited == true && !stored.data.isNullOrEmpty()) return@transaction
        lyricsTable.upsert(
            Lyrics(
                songId = lyrics.songId,
                type = lyrics.type,
                data = lyrics.data,
                lastFetchedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun saveLyricsSafe(lyrics: Lyrics): Boolean = try {
        upsertUnlessEdited(lyrics)
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (constraint: SQLiteConstraintException) {
        Timber.tag(TAG).w(constraint, "Lyrics song row not ready, retrying in five seconds")
        delay(5000)
        try {
            upsertUnlessEdited(lyrics)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.tag(TAG).e(failure, "Could not save lyrics after retry")
            false
        }
    } catch (failure: Exception) {
        Timber.tag(TAG).e(failure, "Could not save lyrics")
        false
    }
}
