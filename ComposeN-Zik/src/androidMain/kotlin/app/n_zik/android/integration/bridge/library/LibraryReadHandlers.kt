package app.n_zik.android.integration.bridge.library

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes

import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.command.LocateResponse
import app.n_zik.android.integration.bridge.server.respondError
import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.library.LibraryLists
import app.n_zik.android.bridge.library.ListKind
import app.n_zik.android.bridge.library.ListRef
import app.n_zik.android.bridge.library.ListResolution

/** Contract §10.4 `/library/locate` (since 1.10.0): `trackId` plus the parameters of a list reference (`kind`, `id`, `filter`, `sort`, `reverse`, `period`, `text`); `index` is `-1` when the track is not in the list. */
internal suspend fun ApplicationCall.handleLocate(libraryProvider: LibraryProvider) {
    val params = request.queryParameters
    val trackId = params["trackId"]
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Missing trackId")
    val kind = ListKind.entries.firstOrNull { it.name.lowercase() == params["kind"] }
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid kind")
    val reverse = LibraryQueries.parseReverse(params["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    val ref = ListRef(kind, params["id"], params["filter"], params["sort"], reverse, params["period"], params["text"])
    when (val resolved = LibraryLists.resolve(libraryProvider, ref)) {
        is ListResolution.Found -> respond(LocateResponse(LibraryLists.indexOf(resolved.tracks, trackId), resolved.tracks.size))
        ListResolution.Invalid -> respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid list")
        ListResolution.Unknown -> respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown list")
    }
}

/** Contract §10 `/library/songs` (since 1.6): pagination, `filter`, `sort`, `reverse`, `period`, then search. */
internal suspend fun ApplicationCall.handleSongs(libraryProvider: LibraryProvider) {
    val params = request.queryParameters
    val page = LibraryQueries.parsePage(params["offset"], params["limit"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pagination")
    val text = LibraryQueries.songsText(params["query"])
    if (text != null && text.length > BridgeContract.LIBRARY_QUERY_MAX_LENGTH) {
        return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Query too long")
    }
    val filter = LibraryQueries.parseSongFilter(params["filter"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid filter")
    val sort = LibraryQueries.parseSongSort(params["sort"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid sort")
    val reverse = LibraryQueries.parseReverse(params["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    // Absent `period` keeps the phone's own Top period: only a present value is validated
    val period = when (val raw = params["period"]) {
        null -> null
        else -> LibraryQueries.parseTopPeriod(raw)
            ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid period")
    }
    val tracks = LibraryQueries.searchSongs(libraryProvider.songs(filter, sort, reverse, period), text)
    respond(LibraryQueries.paginate(tracks, page))
}

/** Contract §10 `/library/playlists/{id}/songs` (since 1.6): pagination, `sort`, `reverse`; since 1.7.2, `text` and `totalDurationMs`. */
internal suspend fun ApplicationCall.handlePlaylistSongs(libraryProvider: LibraryProvider) {
    val id = LibraryQueries.parsePlaylistId(parameters["id"])
    val page = pageOrReject() ?: return
    val sort = LibraryQueries.parsePlaylistSongSort(request.queryParameters["sort"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid sort")
    val reverse = LibraryQueries.parseReverse(request.queryParameters["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    val text = LibraryQueries.playlistText(request.queryParameters["text"])
    if (text != null && text.length > BridgeContract.LIBRARY_QUERY_MAX_LENGTH) {
        return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Query too long")
    }
    val all = id?.let { libraryProvider.playlistSongs(it, sort, reverse) }
        ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "Unknown playlist")
    val tracks = LibraryQueries.searchSongs(all, text)
    respond(
        LibraryQueries.paginate(tracks, page, total = all.size).copy(
            totalDurationMs = LibraryQueries.totalDurationMsOf(all),
        ),
    )
}

/** Contract §1 pagination parameters, or `null` once a `400` has been answered. */
private suspend fun ApplicationCall.pageOrReject(): PageRequest? {
    val page = LibraryQueries.parsePage(request.queryParameters["offset"], request.queryParameters["limit"])
    if (page == null) respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pagination")
    return page
}

/** Contract §10 `/library/playlists` (since 1.6): pagination, `filter`, `sort`, `reverse`; since 1.7.2, `rewind` (applied and persisted by the phone) and `text` (the phone's search, `total` kept pre-`text`). */
internal suspend fun ApplicationCall.handlePlaylists(libraryProvider: LibraryProvider) {
    val params = request.queryParameters
    val page = LibraryQueries.parsePage(params["offset"], params["limit"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pagination")
    val filter = LibraryQueries.parsePlaylistsFilter(params["filter"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid filter")
    val sort = LibraryQueries.parsePlaylistSort(params["sort"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid sort")
    val reverse = LibraryQueries.parseReverse(params["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    // Absent `rewind` keeps the phone's own setting; a present value is always validated
    val rewind = when (val raw = params["rewind"]) {
        null -> null
        else -> LibraryQueries.parseRewindFilter(raw)
            ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid rewind filter")
    }
    val text = LibraryQueries.playlistText(params["text"])
    if (text != null && text.length > BridgeContract.LIBRARY_QUERY_MAX_LENGTH) {
        return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Query too long")
    }
    val all = libraryProvider.playlists(filter, sort, reverse, rewind)
    val shown = LibraryQueries.searchPlaylists(all, text)
    respond(LibraryQueries.paginate(shown, page, total = all.size))
}

/** Contract §10 `/library/albums` (since 1.6): pagination, `filter`, `sort` and `reverse`. */
internal suspend fun ApplicationCall.handleAlbums(libraryProvider: LibraryProvider) {
    val params = request.queryParameters
    val page = LibraryQueries.parsePage(params["offset"], params["limit"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pagination")
    val filter = LibraryQueries.parseCollectionFilter(params["filter"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid filter")
    val sort = LibraryQueries.parseAlbumSort(params["sort"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid sort")
    val reverse = LibraryQueries.parseReverse(params["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    respond(LibraryQueries.paginate(libraryProvider.albums(filter, sort, reverse), page))
}

/** Contract §10 `/library/artists` (since 1.6): pagination, `filter`, `sort` and `reverse`. */
internal suspend fun ApplicationCall.handleArtists(libraryProvider: LibraryProvider) {
    val params = request.queryParameters
    val page = LibraryQueries.parsePage(params["offset"], params["limit"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pagination")
    val filter = LibraryQueries.parseCollectionFilter(params["filter"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid filter")
    val sort = LibraryQueries.parseArtistSort(params["sort"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid sort")
    val reverse = LibraryQueries.parseReverse(params["reverse"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid reverse")
    respond(LibraryQueries.paginate(libraryProvider.artists(filter, sort, reverse), page))
}

/** Tracks of one playlist, album or artist; [load] gives `null` when it is unknown (`404`). */
internal suspend inline fun ApplicationCall.respondTracks(notFound: String, load: () -> List<TrackDto>?) {
    val page = pageOrReject() ?: return
    val tracks = load() ?: return respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, notFound)
    // Since 1.10.0: the whole list's duration, the album / artist header of the phone
    respond(LibraryQueries.paginate(tracks, page).copy(totalDurationMs = LibraryQueries.totalDurationMsOf(tracks)))
}

/** Contract §10 artwork: the image bytes with their real type, `404` without one, `502` when the upstream failed. */
internal suspend inline fun ApplicationCall.respondArtwork(load: (Int) -> ArtworkResult) {
    val size = LibraryQueries.parseArtworkSize(request.queryParameters["size"])
        ?: return respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid artwork size")
    when (val result = load(size)) {
        is ArtworkResult.Image -> {
            val type = runCatching { ContentType.parse(result.contentType) }.getOrDefault(ContentType.Image.JPEG)
            response.header(HttpHeaders.CacheControl, BridgeContract.ARTWORK_CACHE_CONTROL)
            respondBytes(result.bytes, type)
        }
        ArtworkResult.NotFound -> respondError(HttpStatusCode.NotFound, BridgeErrorCode.NOT_FOUND, "No artwork")
        ArtworkResult.UpstreamFailed ->
            respondError(HttpStatusCode.BadGateway, BridgeErrorCode.AUDIO_UPSTREAM_FAILED, "The artwork could not be fetched")
    }
}
