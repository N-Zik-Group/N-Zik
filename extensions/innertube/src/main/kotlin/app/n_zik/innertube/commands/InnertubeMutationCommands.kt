package app.n_zik.innertube.commands

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.InnertubeHttpException
import app.n_zik.innertube.transport.innerTubeX

/** Low-level requests for YouTube playlist, subscription and favorite changes. */
internal class InnertubeMutationCommands(private val innertube: Innertube) {
    private val shared get() = innertube.innerTubeX

    suspend fun rate(source: InnerTube, videoId: String, rating: YouTubeRating) {
        require(Regex("[A-Za-z0-9_-]{11}").matches(videoId))
        val client = YouTubeClient.WEB_REMIX
        val response = when (rating) {
            YouTubeRating.Like -> source.likeVideo(client, videoId)
            YouTubeRating.Neutral -> source.unlikeVideo(client, videoId)
            YouTubeRating.Dislike -> source.dislikeVideo(client, videoId)
        }
        response.checkedYouTubeResult("rateVideo").requireMusicConfirmation()
    }

    suspend fun deletePrivate(source: InnerTube, track: PrivateTrack) {
        val entity = requireNotNull(track.entityId)
        require(entity.isNotBlank() && entity != track.videoId && entity.none(Char::isWhitespace))
        source.deletePrivatelyOwnedEntity(YouTubeClient.WEB_REMIX, entity)
            .checkedYouTubeResult("deletePrivate").requireMusicConfirmation()
    }

    suspend fun createPlaylist(
        client: YouTubeClient,
        title: String,
    ) = createPlaylist(shared, client, title)

    suspend fun createPlaylistForPublication(source: InnerTube, title: String) =
        createPlaylist(source, YouTubeClient.WEB_REMIX, title)

    private suspend fun createPlaylist(source: InnerTube, client: YouTubeClient, title: String) =
        source.createPlaylist(client, title).requireSuccess("createPlaylist")

    suspend fun appendPlaylistForPublication(source: InnerTube, playlistId: String, videoId: String) =
        addVideo(source, YouTubeClient.WEB_REMIX, playlistId, videoId)

    private suspend fun addVideo(source: InnerTube, client: YouTubeClient, playlistId: String, videoId: String) =
        source.addToPlaylist(client, playlistId, videoId).requireSuccess("addToPlaylist")

    suspend fun deletePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = shared.deletePlaylist(client, playlistId).requireSuccess("deletePlaylist")

    suspend fun renamePlaylist(
        client: YouTubeClient,
        playlistId: String,
        name: String,
    ) = shared.renamePlaylist(client, playlistId, name).requireSuccess("renamePlaylist")

    suspend fun addToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoIds: List<String>,
    ): HttpResponse {
        require(videoIds.isNotEmpty()) { "No videos to add" }
        var last: HttpResponse? = null
        for (videoId in videoIds) last = addVideo(shared, client, playlistId, videoId)
        return checkNotNull(last)
    }

    suspend fun removeFromPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
        setVideoIds: List<String?>,
    ): HttpResponse {
        var last: HttpResponse? = null
        for (setVideoId in setVideoIds) {
            if (setVideoId.isNullOrBlank()) continue
            last = shared.removePlaylistSong(client, playlistId, setVideoId, videoId)
                .requireSuccess("removeFromPlaylist")
        }
        return requireNotNull(last) { "A playlist occurrence ID is required for removal" }
    }

    suspend fun addPlaylistToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        addPlaylistId: String,
    ) = shared.addPlaylistToPlaylist(client, playlistId, addPlaylistId).requireSuccess("addPlaylistToPlaylist")

    suspend fun subscribeChannel(
        channelId: String,
    ) = shared.subscribeChannel(YouTubeClient.WEB_REMIX, channelId).requireSuccess("subscribeChannel")

    suspend fun unsubscribeChannel(
        channelId: String,
    ) = shared.unsubscribeChannel(YouTubeClient.WEB_REMIX, channelId).requireSuccess("unsubscribeChannel")

    suspend fun likePlaylistOrAlbum(
        playlistId: String,
    ) = shared.likePlaylist(YouTubeClient.WEB_REMIX, playlistId).requireSuccess("likePlaylist")

    suspend fun removelikePlaylistOrAlbum(
        playlistId: String,
    ) = shared.unlikePlaylist(YouTubeClient.WEB_REMIX, playlistId).requireSuccess("unlikePlaylist")

    suspend fun changeFavoriteSong(source: InnerTube, videoId: String, like: Boolean) {
        val client = YouTubeClient.WEB_REMIX
        if (like) source.likeVideo(client, videoId).requireSuccess("likeVideo")
        else source.unlikeVideo(client, videoId).requireSuccess("unlikeVideo")
    }

    suspend fun changeFavoritePlaylist(source: InnerTube, playlistId: String, like: Boolean) {
        val client = YouTubeClient.WEB_REMIX
        if (like) source.likePlaylist(client, playlistId).requireSuccess("likePlaylist")
        else source.unlikePlaylist(client, playlistId).requireSuccess("unlikePlaylist")
    }

    suspend fun likeVideoOrSong(
        videoId: String,
    ) = shared.likeVideo(YouTubeClient.WEB_REMIX, videoId).requireSuccess("likeVideo")

    suspend fun removelikeVideoOrSong(
        videoId: String,
    ) = shared.unlikeVideo(YouTubeClient.WEB_REMIX, videoId).requireSuccess("unlikeVideo")

    suspend fun moveSongPlaylist(
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String,
    ) = shared.movePlaylistSong(
        client = YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
        setVideoId = setVideoId,
        successorSetVideoId = successorSetVideoId,
    )

    suspend fun setPlaylistThumbnail(
        playlistId: String,
        image: ByteArray,
    ) = shared.setPlaylistThumbnail(
        client = YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
        image = image,
    )

    suspend fun removePlaylistThumbnail(
        playlistId: String,
    ) = shared.removePlaylistThumbnail(
        client = YouTubeClient.WEB_REMIX,
        playlistId = playlistId,
    )
}

internal suspend fun HttpResponse.requireSuccess(operation: String): HttpResponse {
    if (!status.isSuccess()) {
        // Drain the failed response before releasing its connection.
        runCatching { body<String>() }
        throw InnertubeHttpException(operation, status)
    }
    return this
}

internal suspend fun Innertube.createPlaylistForPublication(source: InnerTube, title: String) =
    mutations.createPlaylistForPublication(source, title)

internal suspend fun Innertube.appendPlaylistForPublication(source: InnerTube, playlistId: String, videoId: String) =
    mutations.appendPlaylistForPublication(source, playlistId, videoId)

internal suspend fun Innertube.changeFavoriteSong(source: InnerTube, videoId: String, like: Boolean) =
    mutations.changeFavoriteSong(source, videoId, like)

internal suspend fun Innertube.changeFavoritePlaylist(source: InnerTube, playlistId: String, like: Boolean) =
    mutations.changeFavoritePlaylist(source, playlistId, like)
