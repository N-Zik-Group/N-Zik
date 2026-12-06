package app.n_zik.android.bridge.library

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import timber.log.Timber

import app.n_zik.android.bridge.BRIDGE_SERVER_TAG
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.handleAlbumBookmark
import app.n_zik.android.bridge.handleAlbumLike
import app.n_zik.android.bridge.handleArtistFollow
import app.n_zik.android.bridge.handlePlaylistBookmark
import app.n_zik.android.bridge.handlePlaylistPin
import app.n_zik.android.bridge.handleSongLike
import app.n_zik.android.bridge.respondError

/** Registers the children of the authenticated library route. */
internal fun Route.registerLibraryRoutes(
    libraryProvider: LibraryProvider,
    songRecommendations: () -> SongRecommendationsState,
) {
    get("songs") { call.handleSongs(libraryProvider) }
    get("songs/recommendations") { call.respond(LibraryMapping.recommendations(songRecommendations())) }
    get("playlists") { call.handlePlaylists(libraryProvider) }
    get("playlists/{id}/songs") { call.handlePlaylistSongs(libraryProvider) }
    get("playlists/{id}/artwork") { call.handlePlaylistArtwork(libraryProvider) }
    get("rewind") { call.respond(libraryProvider.rewindState()) }
    get("dislikeMode") { call.respond(libraryProvider.dislikeMode()) }
    get("albums") { call.handleAlbums(libraryProvider) }
    get("albums/{id}/songs") {
        val id = call.parameters["id"].orEmpty()
        call.respondTracks("Unknown album") { libraryProvider.albumSongs(id) }
    }
    get("albums/{id}/artwork") {
        val id = call.parameters["id"].orEmpty()
        call.respondArtwork { size -> libraryProvider.albumArtwork(id, size) }
    }
    get("artists") { call.handleArtists(libraryProvider) }
    get("artists/{id}/songs") {
        val id = call.parameters["id"].orEmpty()
        call.respondTracks("Unknown artist") { libraryProvider.artistSongs(id) }
    }
    get("artists/{id}/artwork") {
        val id = call.parameters["id"].orEmpty()
        call.respondArtwork { size -> libraryProvider.artistArtwork(id, size) }
    }
    get("cache") { call.respond(libraryProvider.cacheSpace()) }
    get("locate") { call.handleLocate(libraryProvider) }

    post("songs/{id}/like") { call.handleSongLike(libraryProvider) }
    post("albums/{id}/bookmark") { call.handleAlbumBookmark(libraryProvider) }
    post("albums/{id}/like") { call.handleAlbumLike(libraryProvider) }
    post("artists/{id}/follow") { call.handleArtistFollow(libraryProvider) }
    post("playlists/{id}/pin") { call.handlePlaylistPin(libraryProvider) }
    post("playlists/{id}/bookmark") { call.handlePlaylistBookmark(libraryProvider) }
}

private suspend fun ApplicationCall.handlePlaylistArtwork(libraryProvider: LibraryProvider) {
    val id = LibraryQueries.parsePlaylistId(parameters["id"])
    val result = id?.let { libraryProvider.playlistArtwork(it) } ?: ArtworkResult.NotFound
    when (result) {
        is ArtworkResult.Image -> {
            val type = runCatching { ContentType.parse(result.contentType) }
                .onFailure { Timber.tag(BRIDGE_SERVER_TAG).w(it, "Invalid playlist artwork content type") }
                .getOrDefault(ContentType.Image.JPEG)
            response.header(HttpHeaders.CacheControl, BridgeContract.ARTWORK_CACHE_CONTROL)
            respondBytes(result.bytes, type)
        }

        ArtworkResult.NotFound -> respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "No custom cover")
        ArtworkResult.UpstreamFailed ->
            respondError(HttpStatusCode.BadGateway, BridgeErrorCode.AUDIO_UPSTREAM_FAILED, "The artwork could not be fetched")
    }
}
