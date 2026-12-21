package app.n_zik.android.data.migration

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.R
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.core.maintenance.DedupGroupRecord
import app.n_zik.android.core.maintenance.DedupGroupStatus
import app.n_zik.android.core.maintenance.DedupSkipReason
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Merges same-name artist rows only after verifying a canonical identity for the group. */
object SameNameArtistDedup {
    /** Shared log tag (the [InnertubeSongTruthResolver] uses it too). */
    internal const val TAG = "SameNameArtistDedup"


    /** Songs per row the song-based fallback may try (network budget). */
    private const val SONGS_PER_ROW = 3

    /** Schedules the sweep on [NzikDispatchers.DATA] and retries on a later launch if it fails. */
    fun run(context: Context) {
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            runCatching { runPass(context) }
                .onFailure { e ->
                    Timber.tag(TAG).e(e, "Same-name artist dedup failed (will retry on next launch)")
                }
        }
    }

    /** Returns the per-group results for the maintenance record written by the boot chain. */
    internal suspend fun runPass(context: Context): DedupResult {
        val result = runDedup(
            artistTable = Database.artistTable,
            mapTable = Database.songArtistMapTable,
            resolver = InnertubeArtistSearchResolver(),
            songTruthResolver = InnertubeSongTruthResolver(),
            skipStore = PrefsSkipStore(context),
            online = NetworkQualityHelper.isNetworkAvailable(context),
        )
        Timber.tag(TAG).i(
            "Same-name artist dedup: groups=%d resolved=%d songResolved=%d merged=%d flagged=%d skipped=%d deferred=%d localKept=%d",
            result.groups, result.resolved, result.songResolved, result.merged, result.flagged,
            result.skipped, result.deferred, result.localKept,
        )
        if (result.merged > 0) {
            withContext(NzikDispatchers.UI) {
                runCatching {
                    Toaster.s(context.resources.getQuantityString(R.plurals.artist_deduplication_result_count, result.merged, result.merged))
                }.onFailure { e ->
                    Timber.tag(TAG).w(e, "Dedup succeeded but toast failed")
                }
            }
        }
        return result
    }

    /** Sweeps Room rows using the supplied artist resolver and per-row song fallback. */
    internal suspend fun runDedup(
        artistTable: ArtistTable,
        mapTable: SongArtistMapTable,
        resolver: ArtistSearchResolver,
        songTruthResolver: SongTruthResolver,
        skipStore: SkipStore?,
        online: Boolean,
    ): DedupResult {
        val groupNames = artistTable.sameNameGroups()
        Timber.tag(TAG).i("Identified %d same-name group(s)", groupNames.size)

        var resolved = 0
        var songResolved = 0
        var merged = 0
        var flagged = 0
        var skipped = 0
        var deferred = 0
        var localKept = 0
        // Per-group outcome captured in every terminal branch (name, status, merge/flag
        // counters or skip reason) so the boot chain can persist it - the per-group
        // detail exists only in the Timber logs otherwise.
        val records = mutableListOf<DedupGroupRecord>()

        for (groupName in groupNames) {
            val rows = artistTable.allByNameIgnoreCase(groupName)
            val onlineRows = rows.filter { !isDeviceArtistId(it.id) && !it.id.startsWith("LOCAL_ARTIST_") }
            val ytRows = onlineRows.filterNot { it.id.startsWith(MODIFIED_PREFIX) }
            val localCount = rows.size - onlineRows.size
            localKept += localCount
            if (localCount > 0) {
                Timber.tag(TAG).d(
                    "group '%s': %d local row(s) kept (user-localized, excluded from the merge)",
                    groupName, localCount,
                )
            }
            // Keep local rows and explicitly selected identities outside the merge.
            if (ytRows.size < 2) continue
            // A whole group renamed by the user is custom data: untouchable.
            if (groupName.startsWith(MODIFIED_PREFIX)) {
                skipped++
                records += DedupGroupRecord(groupName, DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.CUSTOM_NAME)
                Timber.tag(TAG).d("group '%s': skipped (custom name)", groupName)
                continue
            }
            if (!online) {
                skipped++
                records += DedupGroupRecord(groupName, DedupGroupStatus.SKIPPED, skipReason = DedupSkipReason.OFFLINE)
                Timber.tag(TAG).d("group '%s': skipped (offline)", groupName)
                continue
            }
            // A group already judged, whose composition did not change, keeps its
            // verdict: its remaining rows were flagged on purpose (possible
            // homonyms), re-searching them would only burn the network budget.
            // A fallback-judged composition also carries the selected songs:
            // a changed selection is new evidence and re-opens the group.
            val remembered = skipStore?.rememberedComposition(groupName)
            if (remembered != null) {
                val rowIds = rows.mapTo(mutableSetOf()) { it.id }
                val songIds = ytRows.flatMap { row -> rowFallbackSongs(row.id, mapTable) }
                    .mapTo(mutableSetOf()) { it.id }
                if (remembered.rows == rowIds && (remembered.songs == null || remembered.songs == songIds)) {
                    deferred++
                    records += DedupGroupRecord(groupName, DedupGroupStatus.DEFERRED)
                    Timber.tag(TAG).d(
                        "group '%s': deferred (already judged, composition unchanged, no search)",
                        groupName,
                    )
                    continue
                }
            }
            runCatching {
                val found = resolver.searchArtist(groupName)
                if (found != null) {
                    val outcome = mergeGroup(groupName, ytRows, found, artistTable, mapTable)
                    resolved++
                    merged += outcome.merged
                    flagged += outcome.flagged
                    records += DedupGroupRecord(
                        groupName, DedupGroupStatus.RESOLVED,
                        mergedRows = outcome.merged, flaggedRows = outcome.flagged,
                    )
                    rememberRemainingComposition(groupName, artistTable, mapTable, skipStore, fallbackJudged = false)
                    return@runCatching
                }
                // Song-based fallback: the primary artist search found nothing,
                // so each row is proven by its own songs. A merge needs the
                // UNANIMOUS agreement of every row on one single browse id.
                Timber.tag(TAG).d("group '%s': no artist match or failed artist search, proving each row by its songs", groupName)
                // Resolve the rows one by one and stop as soon as unanimity is
                // impossible (a row with no candidate, or a row whose browse id
                // differs from the first): the remaining rows' songs never
                // reach the network.
                var truth: ResolvedArtist? = null
                for (row in ytRows) {
                    val candidate = songTruthResolver.resolveSongs(groupName, row, rowFallbackSongs(row.id, mapTable))
                    if (truth == null) {
                        if (candidate == null) break
                        truth = candidate
                    } else if (candidate?.browseId != truth.browseId) {
                        truth = null
                        break
                    }
                }
                if (truth == null) {
                    // Disagreement between rows (homonyms), or a row no song can
                    // prove (unattributed UGC): nothing moves, and the
                    // composition is remembered like flagged rows - a pure
                    // network failure is NOT remembered (onFailure below).
                    skipped++
                    records += DedupGroupRecord(
                        groupName, DedupGroupStatus.SKIPPED,
                        skipReason = DedupSkipReason.NO_UNANIMOUS_CANDIDATE,
                    )
                    rememberRemainingComposition(groupName, artistTable, mapTable, skipStore, fallbackJudged = true)
                    Timber.tag(TAG).d(
                        "group '%s': song fallback without unanimous candidate, skipped",
                        groupName,
                    )
                    return@runCatching
                }
                val outcome = mergeGroup(groupName, ytRows, truth, artistTable, mapTable)
                songResolved++
                merged += outcome.merged
                flagged += outcome.flagged
                records += DedupGroupRecord(
                    groupName, DedupGroupStatus.SONG_RESOLVED,
                    mergedRows = outcome.merged, flaggedRows = outcome.flagged,
                )
                rememberRemainingComposition(groupName, artistTable, mapTable, skipStore, fallbackJudged = true)
                Timber.tag(TAG).d("group '%s': songResolved, unanimous browse id %s", groupName, truth.browseId)
            }.onFailure { e ->
                skipped++
                records += DedupGroupRecord(
                    groupName, DedupGroupStatus.SKIPPED,
                    skipReason = DedupSkipReason.NETWORK_FAILURE,
                )
                Timber.tag(TAG).w(e, "group '%s': resolution failed, skipped (retried on next launch)", groupName)
            }
            // Space out consecutive metadata searches.
            delay((1000L..5000L).random())
        }

        return DedupResult(
            groupNames.size, resolved, songResolved, merged, flagged,
            skipped, deferred, localKept,
            records,
        )
    }

    /**
     * The songs the song-based fallback may try for [artistId]: at most
     * [SONGS_PER_ROW], songs with a non-blank CLEANED title (prefixes can make
     * a raw title look non-blank while its query degenerates - "e:" cleans to
     * ""), in Song.ROWID order - the order of [SongArtistMapTable.allSongsByDirect].
     *
     * The [Song.isYoutubeSong] flag is deliberately NOT part of the filter: it is
     * never set to true anywhere in production (defaults to false, no setter
     * exists), so filtering on it would silently empty every list in the field.
     * Candidate validity comes from the same-song confirmation and the artist
     * page's name equality, never from the source flag.
     *
     * Maintenance: if a production setter for [Song.isYoutubeSong] ever appears,
     * revisit this filter.
     */
    private suspend fun rowFallbackSongs(artistId: String, mapTable: SongArtistMapTable): List<Song> =
        mapTable.allSongsByDirect(artistId)
            .filter { !it.id.startsWith(LOCAL_KEY_PREFIX) && it.cleanTitle().isNotBlank() }
            .take(SONGS_PER_ROW)

    /**
     * Remembers the group's current composition so the next launch skips it
     * without network while nothing changes; a fully resolved group (fewer
     * than 2 rows left) forgets its entry.
     *
     * A [fallbackJudged] verdict also carries the selected songs (see
     * [RememberedComposition]): a changed selection re-opens the group.
     */
    private suspend fun rememberRemainingComposition(
        groupName: String,
        artistTable: ArtistTable,
        mapTable: SongArtistMapTable,
        skipStore: SkipStore?,
        fallbackJudged: Boolean,
    ) {
        val remaining = artistTable.allByNameIgnoreCase(groupName)
        if (remaining.size < 2) {
            skipStore?.remember(groupName, null)
            return
        }
        val ytRemaining = remaining.filter { !isDeviceArtistId(it.id) && !it.id.startsWith("LOCAL_ARTIST_") }
        val songs = if (fallbackJudged)
            ytRemaining.flatMap { row -> rowFallbackSongs(row.id, mapTable) }
                .mapTo(mutableSetOf()) { it.id }
        else
            null
        skipStore?.remember(groupName, RememberedComposition(remaining.mapTo(mutableSetOf()) { it.id }, songs))
    }

    /** Merges every mergeable YouTube row of the group into the truth row — the row whose id is the search browse id, or a freshly created canonical row. */
    private suspend fun mergeGroup(
        groupName: String,
        rows: List<Artist>,
        found: ResolvedArtist,
        artistTable: ArtistTable,
        mapTable: SongArtistMapTable,
    ): GroupMerge {
        val truthId = found.browseId
        if ((isDeviceArtistId(truthId) || truthId.startsWith("LOCAL_ARTIST_"))) return GroupMerge(0, 0)
        val canonicalName = "$MODIFIED_PREFIX$groupName"
        // The truth row can also already exist UNDER A DIFFERENT NAME (its real
        // channel name, outside the same-name group): it is still the truth by
        // id, and it must be found for the name pin below.
        val existingTruth = rows.firstOrNull { it.id == truthId }
            ?: artistTable.findByIdDirect(truthId)

        if (existingTruth == null) {
            // The canonical artist is missing from the DB: create it. No rich data
            // carry-over - background fetches fill it in afterwards.
            Database.transaction {
                artistTable.insertIgnore(
                    Artist(
                        id = truthId,
                        name = canonicalName,
                        thumbnailUrl = found.thumbnailUrl,
                    )
                )
            }
        } else if (existingTruth.name?.startsWith(MODIFIED_PREFIX) != true && existingTruth.name != canonicalName) {
            // Pin the truth row's name to the group name, marked custom:
            // StreamResolver then keeps it (retainIfModified) and DbCleanup never
            // judges its links. A name the user already customized is left alone.
            Database.transaction {
                artistTable.upsert(existingTruth.copy(name = canonicalName))
            }
        }

        // Image safety on the stored images (see the class KDoc for the rule):
        // the truth row's picture is the reference when it has one, otherwise the
        // group's strict-majority picture; a tie or a lone row without picture in
        // a conflicting group is doubt -> flagged, never merged.
        val truthImage = existingTruth?.thumbnailUrl
        val storedImages = rows.mapNotNull { it.thumbnailUrl }
        val imagesConflict = storedImages.distinct().size > 1
        val majorityImage = if (imagesConflict)
            storedImages.groupBy { it }
                .maxByOrNull { entry -> entry.value.size }
                ?.takeIf { it.value.size * 2 > storedImages.size }
                ?.key
        else
            null

        var merged = 0
        var flagged = 0
        for (row in rows) {
            if (row.id == truthId || isDeviceArtistId(row.id) || row.id.startsWith("LOCAL_ARTIST_")) continue
            val rowImage = row.thumbnailUrl
            val isFlagged = when {
                // D4: a row without a picture is neutral only in a group with no
                // image conflict; in a conflicting group it is doubt -> flagged,
                // whatever the truth row carries.
                rowImage == null -> imagesConflict
                truthImage != null -> rowImage != truthImage
                !imagesConflict -> false
                else -> rowImage != majorityImage
            }
            if (isFlagged) {
                flagged++
                Timber.tag(TAG).d(
                    "group '%s': row %s image conflicts with the group, flagged (not merged)",
                    groupName, row.id,
                )
                continue
            }

            Database.transaction {
                if (mapTable.allSongsByDirect(row.id).any { it.id.startsWith(LOCAL_KEY_PREFIX) }) {
                    flagged++
                    return@transaction
                }
                // A song already linked to the truth row keeps that link: drop the
                // duplicate link first, otherwise the re-link UPDATE below would
                // violate the (songId, artistId) primary key.
                mapTable.dropLinksAlreadyOn(row.id, truthId)
                // Re-link every remaining song of the duplicate row onto the truth
                // row BEFORE the row disappears: no song can be left orphaned.
                mapTable.updateArtistId(row.id, truthId)
                // The user's heart/dissent moves with the songs: carry the follow
                // and the dislike over onto the truth row when it does not carry them.
                val truth = artistTable.findByIdDirect(truthId)
                if (truth != null) {
                    val carryFollow = truth.bookmarkedAt == null && row.bookmarkedAt != null
                    val carryDislike = truth.dislikedAt == null && row.dislikedAt != null
                    if (carryFollow || carryDislike) {
                        artistTable.upsert(
                            truth.copy(
                                bookmarkedAt = truth.bookmarkedAt ?: row.bookmarkedAt,
                                dislikedAt = truth.dislikedAt ?: row.dislikedAt,
                            )
                        )
                    }
                }
                artistTable.deleteById(row.id)
                merged++
                Timber.tag(TAG).d("group '%s': merged row %s into %s", groupName, row.id, truthId)
            }
        }

        return GroupMerge(merged, flagged)
    }
}

/** Records each group's terminal outcome and the totals for the Maintenance sheet. */
internal data class DedupResult(
    val groups: Int,
    val resolved: Int,
    val songResolved: Int,
    val merged: Int,
    val flagged: Int,
    val skipped: Int,
    val deferred: Int,
    val localKept: Int,
    val records: List<DedupGroupRecord> = emptyList(),
)

/** Per-group merge outcome. */
private data class GroupMerge(
    val merged: Int,
    val flagged: Int,
)
