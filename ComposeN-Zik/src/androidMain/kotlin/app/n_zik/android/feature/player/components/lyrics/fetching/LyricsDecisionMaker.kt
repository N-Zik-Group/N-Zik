package app.n_zik.android.feature.player.components.lyrics.fetching

import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics

/** Cached selection and provider eligibility for one lookup. */
data class FetchNeeds(
    val currentLyrics: Lyrics?,
    val needKaraokeFetch: Boolean,
    val needSyncedFetch: Boolean,
    val needUnsyncedFetch: Boolean
)

object LyricsDecisionMaker {

    /** Refresh window for fetched lyrics. */
    const val REFRESH_TTL_MILLIS: Long = 30L * 24L * 60L * 60L * 1000L

    fun evaluateFetchNeeds(
        mediaId: String,
        lyricsType: LyricsType,
        allLyrics: List<Lyrics>,
        globalLastKaraokeAttemptMediaId: String?,
        globalLastSyncedAttemptMediaId: String?,
        globalLastUnSyncedAttemptMediaId: String?,
        now: Long,
        forceAutoRetry: Boolean = false,
        hasTrackTitle: Boolean = true,
        canFetchTimedById: Boolean = false,
    ): FetchNeeds {
        val karaoke = allLyrics.availableRow(LyricsType.Karaoke)
        val synced = allLyrics.availableRow(LyricsType.Synced)
        val unsynced = allLyrics.availableRow(LyricsType.Unsynced)
        val karaokeNotAttempted = globalLastKaraokeAttemptMediaId != mediaId
        val syncedNotAttempted = globalLastSyncedAttemptMediaId != mediaId
        val unsyncedNotAttempted = globalLastUnSyncedAttemptMediaId != mediaId
        val currentLyrics = selectLyrics(lyricsType, karaoke, synced, unsynced)

        val allowTimed = hasTrackTitle || canFetchTimedById

        if (lyricsType == LyricsType.Auto) {
            val eligible = FetchNeeds(
                currentLyrics, hasTrackTitle && karaokeNotAttempted,
                allowTimed && syncedNotAttempted, hasTrackTitle && unsyncedNotAttempted,
            )
            if (currentLyrics == null || forceAutoRetry) return eligible
            return autoRefresh(eligible, currentLyrics, now)
        }

        return manualNeeds(
            lyricsType, currentLyrics, karaoke, synced, unsynced, hasTrackTitle, allowTimed,
            karaokeNotAttempted, syncedNotAttempted, unsyncedNotAttempted, now, forceAutoRetry,
        )
    }

    private fun List<Lyrics>.availableRow(type: LyricsType) =
        find { it.type == type.name && !it.data.isNullOrBlank() }

    private fun selectLyrics(lyricsType: LyricsType, karaoke: Lyrics?, synced: Lyrics?, unsynced: Lyrics?): Lyrics? =
        when (lyricsType) {
            LyricsType.Auto -> {
                // Old releases sometimes stored a line-only response as Karaoke.
                karaoke?.takeIf { it.isEdited || hasWordTimings(it.data) } ?: synced ?: karaoke ?: unsynced
            }
            LyricsType.Karaoke -> karaoke
            LyricsType.Synced -> synced ?: karaoke
            LyricsType.Unsynced -> unsynced
        }

    private fun autoRefresh(eligible: FetchNeeds, currentLyrics: Lyrics, now: Long): FetchNeeds {
        val refresh = !currentLyrics.isEdited && isTtlExpired(currentLyrics.lastFetchedAt, now)
        val searchHigherFormats = !currentLyrics.isEdited
        val isKaraoke = currentLyrics.type == LyricsType.Karaoke.name && hasWordTimings(currentLyrics.data)
        val isPlain = currentLyrics.type == LyricsType.Unsynced.name
        return eligible.copy(
            needKaraokeFetch = eligible.needKaraokeFetch && if (isKaraoke) refresh else searchHigherFormats,
            needSyncedFetch = eligible.needSyncedFetch && if (isPlain) searchHigherFormats else
                refresh && currentLyrics.type == LyricsType.Synced.name,
            needUnsyncedFetch = eligible.needUnsyncedFetch && refresh && isPlain,
        )
    }

    // Manual modes look up their requested format even if displaying a fallback.
    private fun manualNeeds(
        lyricsType: LyricsType,
        currentLyrics: Lyrics?,
        karaoke: Lyrics?,
        synced: Lyrics?,
        unsynced: Lyrics?,
        hasTrackTitle: Boolean,
        allowTimed: Boolean,
        karaokeNotAttempted: Boolean,
        syncedNotAttempted: Boolean,
        unsyncedNotAttempted: Boolean,
        now: Long,
        forceAutoRetry: Boolean,
    ): FetchNeeds {
        val needKaraokeFetch = hasTrackTitle && (lyricsType == LyricsType.Karaoke || lyricsType == LyricsType.Synced) &&
            fetchNeededFor(
                row = karaoke,
                dedupOk = karaokeNotAttempted,
                absentRowCondition = lyricsType != LyricsType.Synced || !hasWordTimings(currentLyrics?.data),
                isUnsynced = false,
                now = now,
                forceRetry = forceAutoRetry,
            )

        val needSyncedFetch = allowTimed && lyricsType == LyricsType.Synced &&
            fetchNeededFor(
                row = synced,
                dedupOk = syncedNotAttempted,
                absentRowCondition = true,
                isUnsynced = false,
                now = now,
                forceRetry = forceAutoRetry,
            )

        val needUnsyncedFetch = lyricsType == LyricsType.Unsynced &&
            fetchNeededFor(
                row = unsynced,
                dedupOk = unsyncedNotAttempted,
                absentRowCondition = true,
                isUnsynced = true,
                now = now,
                forceRetry = forceAutoRetry,
            )

        return FetchNeeds(
            currentLyrics = currentLyrics,
            needKaraokeFetch = needKaraokeFetch,
            needSyncedFetch = needSyncedFetch,
            needUnsyncedFetch = needUnsyncedFetch
        )
    }

    // Manual edits take precedence over retries and the refresh window.
    private fun fetchNeededFor(
        row: Lyrics?,
        dedupOk: Boolean,
        absentRowCondition: Boolean,
        isUnsynced: Boolean,
        now: Long,
        forceRetry: Boolean,
    ): Boolean = when {
        row == null || row.data.isNullOrEmpty() -> dedupOk && absentRowCondition
        row.isEdited -> false
        forceRetry -> dedupOk
        hasWordTimings(row.data) -> isTtlExpired(row.lastFetchedAt, now)
        isUnsynced -> isTtlExpired(row.lastFetchedAt, now)
        else -> dedupOk
    }

    private fun isTtlExpired(lastFetchedAt: Long?, now: Long): Boolean =
        lastFetchedAt == null || lastFetchedAt > now || now - lastFetchedAt >= REFRESH_TTL_MILLIS

    private fun hasWordTimings(data: String?): Boolean =
        data?.lines()?.any { it.trim().startsWith("<") && it.contains(":") && it.contains(">") } == true
}
