package app.n_zik.innertube.utils

import java.security.MessageDigest

import io.ktor.utils.io.CancellationException
import kotlinx.coroutines.delay

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage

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
