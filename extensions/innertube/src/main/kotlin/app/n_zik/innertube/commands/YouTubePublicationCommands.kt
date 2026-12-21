package app.n_zik.innertube.commands

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.call.body
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YouTubeAction
import app.n_zik.innertube.YouTubePlaylistEditor
import app.n_zik.innertube.YouTubeSession
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.clients.bindAccount
import app.n_zik.innertube.clients.route
import app.n_zik.innertube.hasYouTubeAuthCookie
import app.n_zik.innertube.innerTubeX
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.BrowseResponse
import app.n_zik.innertube.models.CreatePlaylistResponse
import app.n_zik.innertube.publicYouTubePlaylistId
import app.n_zik.innertube.requests.PlaylistPage
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.collectPlaylistSongs

/** Runs playlist and favorite mutations and checks the provider's publication responses. */
internal object YouTubePublicationCommands {
    suspend fun createPlaylist(title: String) = runCatching {
        Innertube.createPlaylist(title = title).innertubeBody<CreatePlaylistResponse>().playlistId
    }.onFailure {
        InnertubeLogger.e("YtMusic", "createPlaylist error", it)
    }

    suspend fun deletePlaylist(playlistId: String) = runCatching {
        Innertube.deletePlaylist(playlistId = playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "deletePlaylist error", it)
    }

    suspend fun renamePlaylist(playlistId: String, name: String) = runCatching {
        Innertube.renamePlaylist(playlistId = playlistId, name = name)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "renamePlaylist error", it)
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) = runCatching {
        Innertube.addToPlaylist(playlistId = playlistId, videoId = videoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addToPlaylist(single) error", it)
    }

    suspend fun addPlaylistOccurrence(playlistId: String, videoId: String): Result<String?> = runCatching {
        val response = Innertube.addToPlaylist(playlistId = playlistId, videoId = videoId).body<JsonObject>()
        confirmedAddedOccurrence(response)
    }

    suspend fun <T> withIsolatedSession(session: YouTubeSession, action: suspend (InnerTube) -> T): T {
        val context = currentCoroutineContext()
        val generation = Innertube.browseSessionGeneration.value
        val current = Innertube.youtubeSessionSnapshot()
        check(hasYouTubeAuthCookie(session.cookie) &&
            session.copy(visitorData = current.visitorData, authUser = session.authUser ?: "0") == current
        ) { "Publication account changed" }
        fun allowed() = context.isActive && generation == Innertube.browseSessionGeneration.value
        check(allowed())
        val client = Innertube.transport.guardedClient(::allowed, mutation = true, route = session.route())
        val source = InnerTube(client)
        return try {
            source.locale = Innertube.innerTubeX.locale
            source.bindAccount(current)
            action(source).also { check(allowed()) }
        } finally {
            source.close()
            client.close()
        }
    }

    suspend fun changeSong(source: InnerTube, videoId: String, like: Boolean): Result<Unit> =
        runCatching { Innertube.changeFavoriteSong(source, videoId, like) }

    suspend fun changePlaylist(source: InnerTube, playlistId: String, like: Boolean): Result<Unit> =
        runCatching { Innertube.changeFavoritePlaylist(source, playlistId, like) }

    suspend fun openEditor(action: YouTubeAction, playlistId: String): YouTubePlaylistEditor {
        val id = requireNotNull(publicYouTubePlaylistId(playlistId))
        val page = action.execute { source -> readComplete(source, id, action::isCurrent) }
        return YouTubePlaylistEditor(action, id, page)
    }

    suspend fun readComplete(
        source: InnerTube,
        playlistId: String,
        current: () -> Boolean = { true },
    ): PlaylistPage {
        check(current())
        val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        val response = source.browse(YouTubeClient.WEB_REMIX, browseId = browseId, setLogin = true)
            .requireSuccess("playlist").innertubeBody<BrowseResponse>()
        val section = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
            ?: response.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
                ?.tabRenderer?.content?.sectionListRenderer
        val shelf = section?.contents?.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }
        shelf?.playlistId?.let { check(it.removePrefix("VL") == browseId.removePrefix("VL")) }
        val page = PlaylistBrowseParsing.parsePlaylistFirstPage(browseId, response)
        val songs = page.collectPlaylistSongs(maxPages = 1000) { token ->
            check(current())
            PlaylistBrowseParsing.parsePlaylistContinuation(
                source.browse(YouTubeClient.WEB_REMIX, continuation = token, setLogin = true)
                    .requireSuccess("playlistContinuation").innertubeBody(),
            )
        }
        check(current())
        return page.copy(songs = songs, loadedEntries = songs.size, songsContinuation = null, continuation = null)
    }

    suspend fun create(source: InnerTube, title: String): Result<String> = runCatching {
        Innertube.createPlaylistForPublication(source, title).innertubeBody<CreatePlaylistResponse>().playlistId
    }

    suspend fun append(source: InnerTube, playlistId: String, videoId: String): Result<String?> = runCatching {
        confirmedAddedOccurrence(Innertube.appendPlaylistForPublication(source, playlistId, videoId).body())
    }

    private fun confirmedAddedOccurrence(response: JsonObject): String? {
        validatePlaylistEdit(response)
        val results = response["playlistEditResults"] as? JsonArray
        val added = (results?.singleOrNull() as? JsonObject)?.get("playlistEditVideoAddedResult") as? JsonObject
        return added?.get("setVideoId")?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
    }

    suspend fun removePlaylistOccurrence(playlistId: String, videoId: String, occurrenceId: String): Result<Unit> = runCatching {
        validatePlaylistEdit(Innertube.removeFromPlaylist(
            playlistId = playlistId, videoId = videoId, setVideoId = occurrenceId,
        ).body())
    }

    internal fun validatePlaylistEdit(response: JsonObject, cover: Boolean = false) {
        if (cover && "status" !in response && listOf("newHeader", "header").any {
                (response[it] as? JsonObject)?.isNotEmpty() == true
            }
        ) return
        check(response["status"]?.jsonPrimitive?.contentOrNull == "STATUS_SUCCEEDED") {
            "YouTube did not confirm the playlist edit"
        }
    }

    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>) = runCatching {
        val requestedVideoIds = videoIds.take(YtMusic.PLAYLIST_SIZE_LIMIT)
        val difference = videoIds.size - requestedVideoIds.size
        if (difference > 0) {
            InnertubeLogger.w("YtMusic", "addToPlaylist warning: only adding (at most) ${YtMusic.PLAYLIST_SIZE_LIMIT} ids, (surpassed limit by $difference)")
        }
        Innertube.addToPlaylist(playlistId = playlistId, videoIds = requestedVideoIds)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addToPlaylist (list of size ${videoIds.size}) error", it)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String?) = runCatching {
        InnertubeLogger.d("YtMusic", "removeFromPlaylist params: playlistId: $playlistId, videoId: $videoId, setVideoId: $setVideoId")
        Innertube.removeFromPlaylist(playlistId = playlistId, videoId = videoId, setVideoId = setVideoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removeFromPlaylist error", it)
    }

    suspend fun addPlaylistToPlaylist(playlistId: String, videoId: String) = runCatching {
        Innertube.addPlaylistToPlaylist(playlistId = playlistId, addPlaylistId = videoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "addPlaylistToPlaylist error", it)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoIds: List<String?>) = runCatching {
        Innertube.removeFromPlaylist(playlistId = playlistId, videoId = videoId, setVideoIds = setVideoIds)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removeFromPlaylist (list of size ${setVideoIds.size}) error", it)
    }

    suspend fun subscribeChannel(channelId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "subscribeChannel channelId: $channelId")
        Innertube.subscribeChannel(channelId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "subscribeChannel error", it)
    }

    suspend fun unsubscribeChannel(channelId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "unsubscribeChannel channelId: $channelId")
        Innertube.unsubscribeChannel(channelId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "unsubscribeChannel error", it)
    }

    suspend fun likePlaylistOrAlbum(playlistId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "likePlaylistOrAlbum playlistId: $playlistId")
        Innertube.likePlaylistOrAlbum(playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "likePlaylistOrAlbum error", it)
    }

    suspend fun removelikePlaylistOrAlbum(playlistId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "removelikePlaylistOrAlbum playlistId: $playlistId")
        Innertube.removelikePlaylistOrAlbum(playlistId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removelikePlaylistOrAlbum error", it)
    }

    suspend fun likeVideoOrSong(VideoId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "likeVideoOrSong VideoId: $VideoId")
        Innertube.likeVideoOrSong(VideoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "likeVideoOrSong error", it)
    }

    suspend fun removelikeVideoOrSong(VideoId: String) = runCatching {
        InnertubeLogger.d("YtMusic", "removelikeVideoOrSong playlistIdId: $VideoId")
        Innertube.removelikeVideoOrSong(VideoId)
    }.onFailure {
        InnertubeLogger.e("YtMusic", "removelikeVideoOrSong error", it)
    }
}
