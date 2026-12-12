package app.n_zik.innertube.utils

import java.security.MessageDigest

import io.ktor.utils.io.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.SectionListRenderer
import app.n_zik.innertube.requests.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.ArtistItemsPage
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage
import app.n_zik.innertube.YtMusic

internal fun PlaylistPage.firstSongContinuation(): String? {
    val tokens = listOfNotNull(songsContinuation, continuation).distinct()
    require(tokens.size <= 1) { "Conflicting first playlist continuation tokens" }
    return tokens.singleOrNull()
}

/** Membership changes require a known identity for every raw entry, including repeats. */
fun PlaylistPage.hasCompleteMembership(): Boolean =
    songsContinuation == null && continuation == null && guestBrowseLocale == null &&
        loadedEntries == songs.size && (declaredSongCount == null || declaredSongCount == loadedEntries) &&
        (songs.isNotEmpty() || explicitlyEmpty)

/** Follows all advertised song pages, preserving the original order and occurrences. */
suspend fun PlaylistPage.collectPlaylistSongs(
    maxPages: Int,
    loadNext: suspend (String) -> PlaylistContinuationPage,
): List<Innertube.SongItem> = collectPlaylistSnapshot(maxPages, loadNext).songs

internal suspend fun PlaylistPage.collectPlaylistSnapshot(
    maxPages: Int,
    loadNext: suspend (String) -> PlaylistContinuationPage,
): PlaylistPage {
    require(guestBrowseLocale == null) { "Guest mix tracks cannot be used as a complete playlist snapshot" }
    require(loadedEntries >= songs.size) { "Invalid playlist entry count" }
    var entries = loadedEntries
    val result = songs.toMutableList()
    val seen = mutableSetOf<String>()
    var token = firstSongContinuation()
    while (token != null) {
        require(token.isNotBlank() && seen.size < maxPages && seen.add(token)) { "Invalid playlist pagination" }
        val next = loadNext(token)
        require(next.loadedEntries in next.songs.size..(Int.MAX_VALUE - entries)) { "Invalid playlist entry count" }
        entries += next.loadedEntries
        result.addAll(next.songs)
        token = next.continuation
    }
    val snapshot = copy(songs = result, loadedEntries = entries, songsContinuation = null, continuation = null)
    require(snapshot.hasCompleteMembership()) { "Incomplete playlist membership" }
    return snapshot
}

@JvmName("getPlaylistCompleted")
suspend fun Result<PlaylistPage>.completed(): Result<PlaylistPage> = runCatching {
    val page = getOrThrow()
    page.collectPlaylistSnapshot(maxPages = 1000) { token ->
        var fetched = YtMusic.getPlaylistContinuation(token, browseRequest = page.browseRequest)
        repeat(2) { attempt ->
            fetched.exceptionOrNull()?.let { failure ->
                if (failure is CancellationException) throw failure
                delay(1000L * (attempt + 1))
                fetched = YtMusic.getPlaylistContinuation(token, browseRequest = page.browseRequest)
            }
        }
        fetched.getOrThrow()
    }
}.onFailure { if (it is CancellationException) throw it }

@JvmName("getArtistItemsPageCompleted")
suspend fun Result<ArtistItemsPage>.completed(
    canContinue: () -> Boolean = { true },
): Result<ArtistItemsPage> = runCatching {
    getOrThrow().collectArtistItems(canContinue) { YtMusic.getArtistItemsContinuation(it) }
}.onFailure { if (it is CancellationException) throw it }

internal suspend fun ArtistItemsPage.collectArtistItems(
    canContinue: () -> Boolean,
    request: suspend (String) -> Result<ArtistItemsContinuationPage?>,
): ArtistItemsPage {
    val loaded = items.toMutableList()
    var token = continuation
    val seen = continuationHistory()
    suspend fun next(continuation: String): ArtistItemsContinuationPage? {
        currentCoroutineContext().ensureActive()
        if (!canContinue()) throw CancellationException("Artist browse access changed")
        return request(continuation).getOrElse {
            if (it is CancellationException) throw it
            null
        }
    }

    while (token != null && token.isNotBlank() && token !in seen) {
        var page = next(token)
        for (attempt in 1..2) {
            if (page != null) break
            delay(1_000L * attempt)
            page = next(token)
        }
        if (page == null) break
        currentCoroutineContext().ensureActive()
        if (!canContinue()) throw CancellationException("Artist browse access changed")
        loaded += page.items
        seen += token
        token = page.continuation
    }
    return copy(items = loaded, continuation = token, completedContinuations = seen)
}

internal fun SectionListRenderer.findSectionByTitle(text: String): SectionListRenderer.Content? {
    return contents?.find { content ->
        val title = content
            .musicCarouselShelfRenderer
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.title
            ?: content
                .musicShelfRenderer
                ?.title

        title
            ?.runs
            ?.firstOrNull()
            ?.text == text
    }
}

internal fun SectionListRenderer.findSectionByStrapline(text: String): SectionListRenderer.Content? {
    return contents?.find { content ->
        content
            .musicCarouselShelfRenderer
            ?.header
            ?.musicCarouselShelfBasicHeaderRenderer
            ?.strapline
            ?.runs
            ?.firstOrNull()
            ?.text == text
    }
}

internal inline fun <R> runCatchingNonCancellable(block: () -> R): Result<R>? {
    val result = runCatching(block)
    return when (result.exceptionOrNull()) {
        is CancellationException -> null
        else -> result
    }
}

internal inline fun <T> runCatchingCancellable(block: () -> T) =
    runCatching(block).takeIf { it.exceptionOrNull() !is CancellationException }

infix operator fun <T : Innertube.Item> Innertube.ItemsPage<T>?.plus(other: Innertube.ItemsPage<T>) =
    other.copy(
        title = other.title?.takeIf { it.isNotBlank() } ?: this?.title,
        items = (this?.items?.plus(other.items ?: emptyList()) ?: other.items)
            ?.distinctBy { if (it.key.isEmpty()) System.identityHashCode(it).toString() else it.key }
    )

fun parseCookieString(cookie: String): Map<String, String> =
    cookie.split("; ")
        .filter { it.isNotEmpty() }
        .mapNotNull { part ->
            val splitIndex = part.indexOf('=')
            if (splitIndex == -1) null
            else part.substring(0, splitIndex).trim() to part.substring(splitIndex + 1).trim()
        }
        .toMap()

fun ByteArray.toHex(): String = joinToString(separator = "") { eachByte -> "%02x".format(eachByte) }
fun sha1(str: String): String = MessageDigest.getInstance("SHA-1").digest(str.toByteArray()).toHex()
