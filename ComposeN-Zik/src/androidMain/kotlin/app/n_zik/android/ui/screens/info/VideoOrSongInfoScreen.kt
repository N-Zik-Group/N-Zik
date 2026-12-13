package app.n_zik.android.ui.screens.info

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.components.OfflineContent
import app.n_zik.android.components.menu.MenuHeaderTitle
import app.n_zik.android.components.menu.MenuSheetDragHandle
import app.n_zik.android.components.menu.info.InformationMenuBand
import app.n_zik.android.components.menu.info.InformationMenuSurface
import app.n_zik.android.components.menu.info.InformationStatsCard
import app.n_zik.android.components.menu.info.informationMenuBodyColor
import app.n_zik.android.components.menu.info.informationMenuHeaderColor
import app.n_zik.android.components.menu.menuHeaderBackLeading
import app.n_zik.android.components.menu.navigateToMenuEntity
import app.n_zik.android.components.song.TrackMetadataSearch
import app.n_zik.android.components.song.isArtistIdForSong
import app.n_zik.android.components.song.openTrackMetadataSearch
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.trackBrowseIdOrigin
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.models.Info
import app.n_zik.android.topUiRoundnessShape
import app.n_zik.android.typography
import app.n_zik.android.ui.components.ArtworkShimmerPlaceholder
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.screens.player.components.ClipCommentsPanel
import app.n_zik.android.thumbnailShape
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.playback.services.isCanonicalRemotePlaybackKey
import app.n_zik.android.utils.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.utils.artistLinksWithStoredFallback
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.localTrackTag
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.splitArtistNames
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.VideoOrSongInfo
import app.n_zik.innertube.requests.songInfo

internal data class VideoOrSongInfoResult(
    val info: VideoOrSongInfo?,
    val finalArtists: List<Pair<String, String>>,
)

internal suspend fun loadVideoOrSongInfo(
    videoId: String,
    songArtist: String,
    source: MediaItem? = null,
): VideoOrSongInfoResult {
    val local = LOCAL_KEY_PREFIX in videoId
    val info = if (local) null else runCatching {
        Innertube.songInfo(videoId)?.getOrThrow()
    }.onFailure { error ->
        if (error is CancellationException) throw error
        Timber.tag("VideoOrSongInfoScreen").w(error, "Could not load information for %s", videoId)
    }.getOrNull()
    val stored = runCatching {
        Database.artistTable.findBySongIdDirect(videoId).map { Info(it.id, it.name) }
    }.onFailure { error ->
        if (error is CancellationException) throw error
        Timber.tag("VideoOrSongInfoScreen").w(error, "Could not load artist credits for %s", videoId)
    }.getOrDefault(emptyList())

    val editedArtist = songArtist.startsWith(MODIFIED_PREFIX, ignoreCase = true)
    val credits = if (editedArtist || source == null) stored else {
        val preferences = appContext().preferences
        source.artistLinksWithStoredFallback(stored) { preferences.trackBrowseIdOrigin(videoId, it) }
    }
    val linked = credits.mapNotNull { credit ->
        val name = (if (local) localTrackTag(credit.name)?.let(::cleanPrefix) else credit.name?.takeIf(String::isNotBlank))
            ?: return@mapNotNull null
        if (!isArtistIdForSong(credit.id, local)) return@mapNotNull null
        credit.id to name
    }.distinctBy { it.first }
    val embeddedNames = source?.mediaMetadata?.extras?.getStringArrayList("artistNames").orEmpty()
    val sourceNames = if (local) embeddedNames.mapNotNull(::localTrackTag) else embeddedNames
    val sourceLinkedNames = source?.mediaMetadata?.extras?.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA).orEmpty()
    val names = when {
        !editedArtist && sourceNames.isNotEmpty() -> sourceNames
        songArtist.isNotBlank() -> cleanPrefix(songArtist).splitArtistNames()
        linked.isEmpty() -> listOfNotNull(info?.author?.takeIf(String::isNotBlank))
        else -> emptyList()
    }
    val unlinked = (if (local) names.mapNotNull(::localTrackTag) else names)
        .distinctBy { it.lowercase() }
        .filterNot { name ->
            (!editedArtist && linked.isNotEmpty() && sourceLinkedNames.any { it.equals(name, ignoreCase = true) }) ||
                linked.any { (_, linkedName) -> cleanPrefix(linkedName).equals(name, ignoreCase = true) }
        }
        .map { "" to it }
    return VideoOrSongInfoResult(info, linked + unlinked)
}

@Composable
internal fun informationPlaybackAction(mediaItem: () -> MediaItem): (() -> Unit)? {
    val player by rememberUpdatedState(LocalPlayerServiceBinder.current?.player)
    val scope = rememberCoroutineScope()
    if (player == null) return null
    return {
        scope.launch {
            val item = withContext(NzikDispatchers.DATA) { mediaItem() }
            player?.forcePlay(item)
        }
    }
}

internal fun commentRowValue(videoId: String, offline: Boolean, count: String?): String? =
    if (!offline && videoId.isCanonicalRemotePlaybackKey()) count.orEmpty() else null

/** Shows track or video metadata in the shared information sheet. */
@Composable
fun VideoOrSongInfoScreen(
    videoId: String,
    songTitle: String = "",
    songArtist: String = "",
    songThumbnailUrl: String = "",
    albumId: String = "",
    albumTitle: String = "",
    navController: NavController? = null,
    source: MediaItem? = null,
    onNavigateUp: () -> Unit,
    onClose: () -> Unit,
    onEntityNavigation: () -> Unit = {},
    onPlay: (() -> Unit)? = null
) {
    if (videoId.isBlank()) return

    val offline by OfflineMode.rememberEnabled()
    val menuState = LocalMenuState.current
    val guestLocked = rememberListenTogetherGuestLock()
    var info by remember(videoId, songArtist, source) { mutableStateOf<VideoOrSongInfo?>(null) }
    var isLoading by remember(videoId, songArtist, source) { mutableStateOf(true) }
    var finalArtists by remember(videoId, songArtist, source) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(videoId, songArtist, source) {
        isLoading = true
        val result = withContext(NzikDispatchers.DATA) {
            loadVideoOrSongInfo(videoId, songArtist, source)
        }
        info = result.info
        finalArtists = result.finalArtists
        isLoading = false
    }

    val shimmer = isLoading || forceLoadingShimmerPreview()
    val local = LOCAL_KEY_PREFIX in videoId
    val artistTag = if (local) localTrackTag(songArtist).orEmpty() else songArtist
    val artists = if (isLoading) {
        cleanPrefix(artistTag).splitArtistNames().distinctBy { it.lowercase() }.map { "" to it }
    } else finalArtists
    val displayTitle = when {
        local -> (localTrackTag(songTitle) ?: localTrackTag(source?.mediaMetadata?.title?.toString()))
            ?.let(::cleanPrefix) ?: stringResource(R.string.metadata_unknown_title)
        songTitle.startsWith(MODIFIED_PREFIX, ignoreCase = true) -> cleanPrefix(songTitle)
        else -> info?.title?.takeIf(String::isNotBlank) ?: songTitle
    }
    val localAlbum = if (local) localTrackTag(albumTitle)?.let(::cleanPrefix) else null
    val albumAction = navController != null && albumId.isNotBlank() && (!local || localAlbum != null)
    val displayThumbnail = songThumbnailUrl.takeIf { it.isNotBlank() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val metadataHeightLimit = maxHeight / 2
        InformationMenuSurface(
            modifier = Modifier
                .fillMaxSize()
                .clip(topUiRoundnessShape())
        ) {
            InformationMenuBand(
                film = informationMenuHeaderColor(),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MenuSheetDragHandle(color = colorPalette().text)
                MenuHeaderTitle(
                    title = null,
                    leading = menuHeaderBackLeading(onNavigateUp),
                    trailing = null,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = metadataHeightLimit)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (displayThumbnail != null) {
                        val artworkShape = thumbnailShape()
                        val artwork = Modifier.size(100.dp).clip(artworkShape)
                        if (shimmer) ArtworkShimmerPlaceholder(artwork)
                        else ImageCacheFactory.AsyncImage(
                            shape = artworkShape,
                            thumbnailUrl = displayThumbnail,
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Crop,
                            modifier = artwork,
                        )
                        Spacer(Modifier.width(16.dp))
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        InfoRow(
                            shimmer = shimmer,
                            label = stringResource(R.string.metadata_info_title_label),
                            value = displayTitle,
                            showArrow = onPlay != null && !guestLocked,
                            enabled = !guestLocked,
                            onClick = onPlay,
                        )

                        artists.forEach { (artistId, artistName) ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(
                                shimmer = shimmer,
                                label = stringResource(R.string.library_artists_title),
                                value = artistName,
                                showArrow = navController != null && !isLoading,
                                onClick = {
                                    if (navController != null) {
                                        if (artistId.isNotBlank()) {
                                            if (navigateToMenuEntity(navController, menuState, NavRoutes.artist, artistId)) {
                                                onEntityNavigation()
                                            }
                                        } else if (openTrackMetadataSearch(navController, artistName, TrackMetadataSearch.Artist, menuState)) {
                                            onClose()
                                            onEntityNavigation()
                                        }
                                    }
                                },
                            )
                        }

                        if (artists.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            InfoRow(
                                shimmer = shimmer,
                                label = stringResource(R.string.library_artists_title),
                                value = stringResource(R.string.metadata_unknown_artist),
                                showArrow = false,
                            )
                        }

                        if (local || albumId.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            InfoRow(
                                shimmer = shimmer,
                                label = stringResource(R.string.library_sort_album),
                                value = when {
                                    local -> localAlbum ?: stringResource(R.string.metadata_unknown_album)
                                    !isLoading && cleanPrefix(albumTitle).isBlank() -> stringResource(R.string.metadata_unknown_album)
                                    else -> albumTitle
                                },
                                showArrow = albumAction,
                                onClick = if (albumAction) {
                                    {
                                        if (navigateToMenuEntity(navController, menuState, NavRoutes.album, albumId)) {
                                            onEntityNavigation()
                                        }
                                    }
                                } else null,
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.height(1.dp))
            }

            InformationMenuBand(film = informationMenuBodyColor(), modifier = Modifier.weight(1f)) {
                if (!shimmer && info == null && !local) {
                    OfflineContent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    )
                }

                LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(
                        top = 16.dp,
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 32.dp
                    )
                ) {
                    item(key = "stats", contentType = "stats") {
                        InformationStatsCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StatItem(label = stringResource(R.string.metadata_video_subscribers_label), value = info?.subscribers, shimmer = shimmer)
                                StatItem(label = stringResource(R.string.metadata_video_views_label), value = info?.viewCount, shimmer = shimmer)
                                StatItem(label = stringResource(R.string.metadata_video_likes_label), value = info?.like, shimmer = shimmer)
                                StatItem(label = stringResource(R.string.metadata_video_dislikes_label), value = info?.dislike, shimmer = shimmer)
                            }
                        }
                    }

                    commentRowValue(videoId, offline, info?.commentCount)?.let { count ->
                        item(key = "comments", contentType = "comments") {
                            InfoRow(
                                shimmer = shimmer,
                                label = stringResource(R.string.clip_comments),
                                value = count,
                                showArrow = true,
                                onClick = { menuState.display { ClipCommentsPanel(videoId) } },
                            )
                        }
                    }

                    val desc = info?.description
                    item(key = "description", contentType = "description") {
                        Column(modifier = Modifier.padding(bottom = 8.dp)) {
                            val heading = stringResource(R.string.metadata_description_title)
                            if (shimmer) {
                                MeasuredMetadataPlaceholder(heading, typography().m, Modifier.padding(bottom = 8.dp))
                            } else Text(
                                text = heading,
                                style = typography().m,
                                color = colorPalette().accent,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            val description = desc?.takeIf(String::isNotBlank)
                                ?: stringResource(R.string.common_description_unavailable)
                            if (isLoading) {
                                for (width in listOf(1f, 0.93f, 0.76f)) {
                                    ItemTextPlaceholder(null, typography().xs, Modifier.padding(bottom = 3.dp), width)
                                }
                            } else if (shimmer) {
                                MeasuredMetadataPlaceholder(description, typography().xs)
                            } else Text(
                                text = description,
                                style = typography().xs,
                                color = colorPalette().text,
                                fontStyle = if (desc.isNullOrBlank()) FontStyle.Italic else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    shimmer: Boolean,
    label: String,
    value: String,
    showArrow: Boolean,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val displayValue = cleanPrefix(value).takeIf(String::isNotBlank)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(uiRoundnessShape())
            .then(if (!shimmer && onClick != null && (showArrow || !enabled)) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        if (shimmer) {
            MeasuredMetadataPlaceholder(label, typography().xs)
            ItemTextPlaceholder(
                text = displayValue,
                style = typography().xs,
                modifier = Modifier.padding(end = if (showArrow) 16.dp else 0.dp),
                maxLines = 2,
            )
            return@Column
        }
        if (displayValue != null) {
            Text(
                text = label,
                style = typography().xs,
                color = colorPalette().accent
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = displayValue ?: label,
                style = typography().xs,
                color = if (displayValue == null) colorPalette().accent else colorPalette().text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (showArrow) {
                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    contentDescription = null,
                    tint = colorPalette().accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String?,
    shimmer: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        if (shimmer && value != null) MeasuredMetadataPlaceholder(value, typography().xxs, maxLines = 1)
        else if (shimmer) ItemTextPlaceholder(null, typography().xxs, Modifier.width(28.dp), width = 1f)
        else Text(
            text = value ?: "-",
            style = typography().xxs,
            color = colorPalette().text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (shimmer) MeasuredMetadataPlaceholder(label, typography().xxs)
        else Text(
            text = label,
            style = typography().xxs,
            color = colorPalette().text,
        )
    }
}
