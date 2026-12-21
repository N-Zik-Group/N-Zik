package app.n_zik.android.integration.bridge.library

import app.n_zik.android.bridge.state.TrackLike
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream

import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.integration.bridge.server.respondError
import app.n_zik.android.bridge.library.AlbumBookmarkResponse
import app.n_zik.android.bridge.library.AlbumLike
import app.n_zik.android.bridge.library.AlbumLikeResponse
import app.n_zik.android.bridge.library.ArtistFollow
import app.n_zik.android.bridge.library.ArtistFollowResponse
import app.n_zik.android.bridge.library.PlaylistBookmarkResponse
import app.n_zik.android.bridge.library.PlaylistPinResponse
import app.n_zik.android.bridge.library.SongLikeResponse

/**
 * The body of a §10.2 write: one small JSON object carrying a single value for [key].
 * `null` when the body is missing, over the size cap, not a JSON object, or the key is
 * absent or not a primitive. The handler answers `400 BAD_REQUEST`.
 */
private suspend fun ApplicationCall.writeBody(key: String): JsonPrimitive? {
    val body = receiveBoundedText(BridgeContract.MAX_LIBRARY_WRITE_BODY_BYTES) ?: return null
    val json = runCatching { BridgeJson.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
    return json[key] as? JsonPrimitive
}

/** Contract §10.2 `/library/songs/{id}/like` (since 1.7): the explicit like state. */
internal suspend fun ApplicationCall.handleSongLike(libraryProvider: LibraryProvider) {
    val songId = parameters["id"].orEmpty()
    val state = writeBody("state")?.contentOrNull?.let { TrackLike.parse(it) }
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid state")
    val result = libraryProvider.setSongLike(songId, state)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown track")
    respond(SongLikeResponse(result))
}

/** Contract §10.2 `/library/albums/{id}/bookmark` (since 1.7): the explicit bookmark. */
internal suspend fun ApplicationCall.handleAlbumBookmark(libraryProvider: LibraryProvider) {
    val albumId = parameters["id"].orEmpty()
    val bookmarked = writeBody("bookmarked")?.booleanOrNull
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid bookmarked")
    val result = libraryProvider.setAlbumBookmark(albumId, bookmarked)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown album")
    respond(AlbumBookmarkResponse(result))
}

/** Contract §10.2 `/library/albums/{id}/like` (since 1.7.2): the explicit album tri-state. */
internal suspend fun ApplicationCall.handleAlbumLike(libraryProvider: LibraryProvider) {
    val albumId = parameters["id"].orEmpty()
    val state = writeBody("state")?.contentOrNull?.let { AlbumLike.parse(it) }
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid state")
    val result = libraryProvider.setAlbumLike(albumId, state)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown album")
    respond(AlbumLikeResponse(result))
}

/** Contract §10.2 `/library/artists/{id}/follow` (since 1.7): the explicit follow state. */
internal suspend fun ApplicationCall.handleArtistFollow(libraryProvider: LibraryProvider) {
    val artistId = parameters["id"].orEmpty()
    val state = writeBody("state")?.contentOrNull?.let { ArtistFollow.parse(it) }
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid state")
    val result = libraryProvider.setArtistFollow(artistId, state)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown artist")
    respond(ArtistFollowResponse(result))
}

/** Contract §10.2 `/library/playlists/{id}/pin` (since 1.7): the explicit pin. */
internal suspend fun ApplicationCall.handlePlaylistPin(libraryProvider: LibraryProvider) {
    val playlistId = parameters["id"]?.toLongOrNull()
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid playlist id")
    val pinned = writeBody("pinned")?.booleanOrNull
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pinned")
    val result = libraryProvider.setPlaylistPin(playlistId, pinned)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown playlist")
    respond(PlaylistPinResponse(result))
}

/** Contract §10.2 `/library/playlists/{id}/bookmark` (since 1.7.2): the explicit bookmark (the phone's `isYoutubePlaylist`). */
internal suspend fun ApplicationCall.handlePlaylistBookmark(libraryProvider: LibraryProvider) {
    val playlistId = parameters["id"]?.toLongOrNull()
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid playlist id")
    val bookmarked = writeBody("bookmarked")?.booleanOrNull
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid bookmarked")
    val result = libraryProvider.setPlaylistBookmark(playlistId, bookmarked)
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown playlist")
    respond(PlaylistBookmarkResponse(result))
}

/** The request body as text, or `null` when it exceeds [maxBytes]; never buffers more than that. */
internal suspend fun ApplicationCall.receiveBoundedText(maxBytes: Int): String? {
    val declared = request.contentLength()
    if (declared != null && declared > maxBytes) return null
    val channel = receiveChannel()
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8_192)
    while (true) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > maxBytes) return null
    }
    return out.toString(Charsets.UTF_8.name())
}
