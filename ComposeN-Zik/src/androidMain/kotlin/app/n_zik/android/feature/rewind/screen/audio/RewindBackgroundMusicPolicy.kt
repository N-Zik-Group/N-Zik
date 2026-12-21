package app.n_zik.android.feature.rewind.screen.audio

import java.util.Random

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.rewind.screen.data.RewindData
import app.n_zik.android.feature.rewind.screen.data.TopAlbum
import app.n_zik.android.feature.rewind.screen.data.TopSong

/** Session pool cap: no repetition while the pool is not exhausted (spec: cap 30). */
const val REWIND_BGM_POOL_CAP = 30

/** Minimum duration between settles before starting a new track load. */
const val REWIND_BGM_SETTLE_DEBOUNCE_MS = 800L

/** Remaining time reserved at the end of a downloaded track. */
const val REWIND_BGM_MIN_REMAINING_MS = 20_000L

/** Defaults to the next page near the dead zone; a positive offset can already refer to the landing page after a forward swipe. */
fun scrollTargetPage(page: Int, offset: Float, deadZone: Float = 0.05f): Int = when {
    offset < -deadZone -> page + 1 // first half of a forward scroll
    offset > deadZone -> page // second half of a forward scroll (the landing page) or first half of a backward one (the settle path re-targets)
    else -> page + 1 // just started: the deck flows forward
}

/** A request made during the fade wins over the default standby page. */
fun fadeTailPreparePage(deferredPage: Int?, defaultNextPage: Int): Int =
    deferredPage ?: defaultNextPage

/** Only the last settled page can use the standby, and only if its track is not already active. */
fun standbySwapPage(currentPage: Int, standbyHoldPage: Int?, activeTrackPage: Int?): Int? =
    if (currentPage < 0 || standbyHoldPage != currentPage || activeTrackPage == currentPage) {
        null
    } else {
        currentPage
    }

/** Shuffles downloaded and streamed tracks separately so complete local files are picked first. */
fun buildBackgroundPool(
    songs: List<Song>,
    isDownloaded: (String) -> Boolean,
    cap: Int = REWIND_BGM_POOL_CAP,
    random: Random = Random()
): List<Song> {
    val distinct = songs.distinctBy { it.id }.filter { it.id.isNotBlank() }
    val downloaded = distinct.filter { isDownloaded(it.id) }.shuffled(random)
    val streamed = distinct.filter { !isDownloaded(it.id) }.shuffled(random)
    return (downloaded + streamed).take(cap)
}

/** Card P → pool[P mod pool.size] (cyclic; null on an empty pool = silence). */
fun trackForPage(pool: List<Song>, page: Int): Song? =
    if (pool.isEmpty()) null else pool[page.mod(pool.size)]

/** Identifies a card's own track or the album whose first track supplies it. */
sealed interface BgmContentTrack {
    /** Play [songId] directly; the deck data already holds the song. */
    data class SongTrack(val songId: String) : BgmContentTrack

    /** Fetch [albumId]'s track list (one metadata call, no playback tracking) and play its first track. */
    data class AlbumTrack(val albumId: String) : BgmContentTrack

    /** No content to tie to: roll from the pool. */
    data object None : BgmContentTrack
}

/** Uses the top entry on single-item cards and rolls among the visible entries on list cards. */
fun contentTrackForPage(
    data: RewindData,
    page: Int,
    random: Random = Random()
): BgmContentTrack = when (page) {
    // The important single-item cards: always the period's #1
    3 -> songTrack(data.topSongs.getOrNull(0))
    5 -> songTrackId(artistTopSongId(data.topSongs, data.topArtists.getOrNull(0)?.artist))
    11 -> albumTrack(data.topAlbums.getOrNull(0))
    15 -> songTrack(data.topSongs.getOrNull(0))
    // The list cards: a random one of the five items they display
    4 -> {
        val candidates = data.topArtists
            .take(5)
            .mapNotNull { artist -> artistTopSongId(data.topSongs, artist.artist) }
        songTrackId(candidates.roll(random))
    }
    6 -> songTrack(data.topSongs.take(5).roll(random))
    // Deep cuts: the card lists topSongs.drop(5).take(5)
    7 -> songTrack(data.topSongs.drop(5).take(5).roll(random))
    12 -> albumTrack(data.topAlbums.take(5).roll(random))
    else -> BgmContentTrack.None
}

/** A random element of the list (its [java.util.Random], consistent with the pool), or null when empty. */
private fun <T> List<T>.roll(random: Random): T? = if (isEmpty()) null else get(random.nextInt(size))

private fun songTrack(entry: TopSong?): BgmContentTrack =
    entry?.song?.id?.takeIf { it.isNotBlank() }?.let { BgmContentTrack.SongTrack(it) } ?: BgmContentTrack.None

private fun songTrackId(id: String?): BgmContentTrack =
    id?.takeIf { it.isNotBlank() }?.let { BgmContentTrack.SongTrack(it) } ?: BgmContentTrack.None

private fun albumTrack(entry: TopAlbum?): BgmContentTrack =
    entry?.album?.id?.takeIf { it.isNotBlank() }?.let { BgmContentTrack.AlbumTrack(it) } ?: BgmContentTrack.None

/** Strips the modified prefix on both sides so renamed artists still match their songs. */
private fun artistTopSongId(topSongs: List<TopSong>, artist: Artist?): String? {
    val name = artist?.name?.removePrefix(MODIFIED_PREFIX)?.trim()?.takeIf { it.isNotEmpty() }
        ?: return null
    return topSongs.firstOrNull { entry ->
        entry.song.artistsText
            ?.split(',')
            ?.map { it.trim().removePrefix(MODIFIED_PREFIX) }
            ?.any { it.equals(name, ignoreCase = true) } == true
    }?.song?.id?.takeIf { it.isNotBlank() }
}

/** A settle [elapsedSinceLastSettleMs] after the previous one switches tracks only past the debounce. */
fun shouldSwitchTrack(
    elapsedSinceLastSettleMs: Long,
    debounceMs: Long = REWIND_BGM_SETTLE_DEBOUNCE_MS
): Boolean = elapsedSinceLastSettleMs >= debounceMs

/** Favors the middle of downloaded tracks while leaving [minRemainingMs]; streams start at zero because cached ranges are unknown. */
fun startOffset(
    durationMs: Long,
    isDownloaded: Boolean,
    random: Random,
    minRemainingMs: Long = REWIND_BGM_MIN_REMAINING_MS
): Long {
    if (!isDownloaded) return 0L
    if (durationMs <= minRemainingMs) return 0L
    val hi = durationMs - minRemainingMs
    val a = random.nextLong().and(Long.MAX_VALUE) % (hi + 1)
    val b = random.nextLong().and(Long.MAX_VALUE) % (hi + 1)
    return ((a + b) / 2).coerceIn(0L, hi)
}

/** Tells the controller whether main playback should pause or resume background audio. */
sealed interface BgmYieldDecision {
    /** The main player started: both background players pause (position kept). */
    data object PauseAll : BgmYieldDecision

    /** The main player stopped: the active background player resumes. */
    data object ResumeActive : BgmYieldDecision

    /** No state change. */
    data object None : BgmYieldDecision
}

fun bgmYieldDecision(wasMainPlaying: Boolean, isMainPlaying: Boolean): BgmYieldDecision = when {
    !wasMainPlaying && isMainPlaying -> BgmYieldDecision.PauseAll
    wasMainPlaying && !isMainPlaying -> BgmYieldDecision.ResumeActive
    else -> BgmYieldDecision.None
}
