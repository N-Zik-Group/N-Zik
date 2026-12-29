package app.n_zik.android.playback.radio

import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import timber.log.Timber

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.playback.nextPageContinuation

internal sealed interface RadioPageResume {
    val playlistId: String?
    val generated: Boolean
    val canResume: Boolean
}

internal data class BufferedRadioPage(
    override val playlistId: String?,
    override val generated: Boolean,
    val items: List<MediaItem>,
    val cursor: RadioPageCursor?,
) : RadioPageResume {
    override val canResume: Boolean get() = true
}

internal data class RadioInitialRetry(override val playlistId: String?) : RadioPageResume {
    override val generated: Boolean get() = isGeneratedFeed(playlistId)
    override val canResume: Boolean get() = true
}

internal data class RadioPageCursor(
    override val playlistId: String?,
    val token: String,
    val completedTokens: Set<String>,
    override val generated: Boolean,
    val stoppedOnCycle: Boolean = false,
    val finitePrefix: List<Innertube.SongItem> = emptyList(),
) : RadioPageResume {
    override val canResume: Boolean get() = !stoppedOnCycle
}

internal data class RadioPageBatch(
    val playlistId: String?,
    val songs: List<Innertube.SongItem>,
    val cursor: RadioPageCursor?,
    val generated: Boolean,
    val failedInitialRequest: RadioInitialRetry? = null,
    val continuationFailed: Boolean = false,
    val filters: List<Innertube.RadioFilter> = emptyList(),
) {
    val resume: RadioPageResume? get() = cursor ?: failedInitialRequest
    val finiteIncomplete: Boolean get() = !generated && resume != null
}

private fun isGeneratedFeed(playlistId: String?): Boolean =
    playlistId == null || playlistId.removePrefix("VL").startsWith("RD")

internal suspend fun loadUpNextPages(
    videoId: String,
    playlistId: String?,
    cursor: RadioPageCursor?,
    params: String? = null,
    recoverEmptySeed: Boolean = false,
    initialPage: suspend (String?) -> Result<Innertube.NextPage>? = { id ->
        Innertube.nextPage(videoId = videoId, playlistId = id, params = params)
    },
    ownsRequest: suspend () -> Boolean,
): RadioPageBatch {
    if (!ownsRequest()) throw CancellationException("Up Next scope changed")
    var requestedPlaylistId = playlistId
    val first = if (cursor != null) null else {
        val (requestedId, result) = loadSeed(videoId, playlistId, recoverEmptySeed, initialPage, ownsRequest)
        requestedPlaylistId = requestedId
        if (result?.isFailure == true ||
            !isGeneratedFeed(requestedPlaylistId) && result?.getOrNull()?.itemsPage == null
        ) {
            val retry = RadioInitialRetry(requestedPlaylistId)
            return RadioPageBatch(requestedPlaylistId, emptyList(), null, retry.generated, failedInitialRequest = retry)
        }
        result?.getOrNull()
    }
    val feedPlaylistId = cursor?.playlistId ?: first?.playlistId ?: requestedPlaylistId
        ?: first?.itemsPage?.items?.firstOrNull()?.info?.endpoint?.playlistId
    val generated = cursor?.generated ?: isGeneratedFeed(feedPlaylistId)
    return collectUpNextPages(first?.itemsPage, feedPlaylistId, generated, cursor, ownsRequest) {
        Innertube.nextPageContinuation(it)
    }.copy(filters = first?.radioFilters.orEmpty())
}

private suspend fun loadInitial(
    playlistId: String?,
    initialPage: suspend (String?) -> Result<Innertube.NextPage>?,
    ownsRequest: suspend () -> Boolean,
): Result<Innertube.NextPage>? {
    val result = initialPage(playlistId)
    currentCoroutineContext().ensureActive()
    if (!ownsRequest()) throw CancellationException("Up Next scope changed")
    val error = result?.exceptionOrNull()
    if (error is CancellationException) throw error
    return result
}

private suspend fun loadSeed(
    videoId: String,
    playlistId: String?,
    recoverEmptySeed: Boolean,
    initialPage: suspend (String?) -> Result<Innertube.NextPage>?,
    ownsRequest: suspend () -> Boolean,
): Pair<String?, Result<Innertube.NextPage>?> {
    var requestedPlaylistId = playlistId
    var result = loadInitial(requestedPlaylistId, initialPage, ownsRequest)
    val seed = result?.getOrNull()
    val songs = seed?.itemsPage?.items.orEmpty()
    if (requestedPlaylistId == null && seed != null && !seed.followedAutomix &&
        seed.itemsPage?.continuation == null && (songs.isNotEmpty() || recoverEmptySeed)
    ) {
        val discovered = songs.singleOrNull()?.info?.endpoint?.playlistId?.takeIf(String::isNotBlank)
        if (songs.all { it.key == videoId } && seed.playlistId != "RDAMVM$videoId") {
            requestedPlaylistId = "RDAMVM$videoId"
            val mix = loadInitial(requestedPlaylistId, initialPage, ownsRequest)?.getOrNull()
            val expanded = mix?.let { expandedMix(it, seed, songs, videoId, requestedPlaylistId) }
            if (expanded == null) requestedPlaylistId = null else result = Result.success(expanded)
        } else if (discovered != null && songs.single().key != videoId && seed.radioFilters.isEmpty()) {
            requestedPlaylistId = discovered
            result = loadInitial(requestedPlaylistId, initialPage, ownsRequest)
        }
    }
    return requestedPlaylistId to result
}

private fun expandedMix(
    mix: Innertube.NextPage,
    seed: Innertube.NextPage,
    songs: List<Innertube.SongItem>,
    videoId: String,
    requestedPlaylistId: String?,
): Innertube.NextPage? {
    if (mix.itemsPage?.continuation == null && mix.itemsPage?.items.orEmpty().none { it.key != videoId }) return null
    val page = requireNotNull(mix.itemsPage)
    val tracks = songs.take(1) + page.items.orEmpty().filterNot { it.key == videoId }
    return mix.copy(
        itemsPage = page.copy(items = tracks),
        playlistId = requestedPlaylistId,
        radioFilters = mix.radioFilters.ifEmpty { seed.radioFilters },
    )
}

internal suspend fun collectUpNextPages(
    first: Innertube.ItemsPage<Innertube.SongItem>?,
    playlistId: String?,
    generated: Boolean,
    cursor: RadioPageCursor?,
    ownsRequest: suspend () -> Boolean,
    loadNext: suspend (String) -> Result<Innertube.ItemsPage<Innertube.SongItem>>?,
): RadioPageBatch {
    val completed = cursor?.completedTokens.orEmpty().toMutableSet()
    val songs = (cursor?.finitePrefix ?: first?.items.orEmpty()).toMutableList()
    val seen = songs.mapNotNullTo(HashSet()) { it.occurrenceId() }
    var token = cursor?.token ?: first?.continuation
    var stoppedOnCycle = cursor?.stoppedOnCycle == true
    var continuationFailed = false
    while (token != null && !stoppedOnCycle && (!generated || songs.isEmpty())) {
        val next = loadContinuation(token, ownsRequest, loadNext)
        if (next == null) {
            Timber.tag("NZikRadio").w("Unable to load Up Next continuation")
            continuationFailed = true
            break
        }
        appendPage(songs, seen, next.items.orEmpty())
        if (next.continuation == token || next.continuation?.let(completed::contains) == true) {
            Timber.tag("NZikRadio").w("Repeated Up Next continuation")
            stoppedOnCycle = true
            break
        }
        completed.add(token)
        token = next.continuation
        // Generated pages are filtered against the live queue before requesting another batch.
        if (generated) break
    }
    return radioBatch(playlistId, generated, token, completed, stoppedOnCycle, songs.toList(), continuationFailed)
}

private fun Innertube.SongItem.occurrenceId() =
    (setVideoId ?: info?.endpoint?.playlistSetVideoId)?.takeIf(String::isNotBlank)

private suspend fun loadContinuation(
    token: String,
    ownsRequest: suspend () -> Boolean,
    loadNext: suspend (String) -> Result<Innertube.ItemsPage<Innertube.SongItem>>?,
): Innertube.ItemsPage<Innertube.SongItem>? {
    currentCoroutineContext().ensureActive()
    if (!ownsRequest()) throw CancellationException("Up Next scope changed")
    val response = loadNext(token)
    currentCoroutineContext().ensureActive()
    if (!ownsRequest()) throw CancellationException("Up Next scope changed")
    return response?.getOrNull()
}

private fun appendPage(
    songs: MutableList<Innertube.SongItem>,
    seen: MutableSet<String>,
    page: List<Innertube.SongItem>,
) {
    // Without a playlist entry ID, only an identical boundary row indicates overlap.
    val boundary = songs.lastOrNull()
    page.forEachIndexed { index, song ->
        val id = song.occurrenceId()
        val overlap = if (id != null) !seen.add(id) else index == 0 && song == boundary
        if (!overlap) songs += song
    }
}

private fun radioBatch(
    playlistId: String?,
    generated: Boolean,
    token: String?,
    completed: Set<String>,
    stoppedOnCycle: Boolean,
    tracks: List<Innertube.SongItem>,
    continuationFailed: Boolean,
): RadioPageBatch {
    val pending = token?.let {
        RadioPageCursor(
            playlistId, it, completed, generated, stoppedOnCycle,
            finitePrefix = if (!generated && !stoppedOnCycle) tracks else emptyList(),
        )
    }
    return RadioPageBatch(
        playlistId,
        if (!generated && pending != null) emptyList() else tracks,
        pending,
        generated,
        continuationFailed = continuationFailed,
    )
}
