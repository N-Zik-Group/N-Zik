package app.n_zik.android.core.coil.painter

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.BitmapImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePainter.State
import coil3.compose.asPainter
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.core.coil.cache.DisplayedArtwork
import app.n_zik.android.core.coil.cache.DisplayedArtworkResult
import app.n_zik.android.core.coil.cache.ArtworkColorCache
import app.n_zik.android.core.coil.artwork.ArtworkPresentation.rememberArtworkProfile
import app.n_zik.android.core.coil.artwork.ArtworkPresentation.rememberArtworkResourcePainter
import app.n_zik.android.core.coil.artwork.ArtworkPresentation.rememberArtworkRevision
import app.n_zik.android.core.coil.ImageCacheFactory.LOADER
import app.n_zik.android.core.coil.ImageCacheFactory.artworkCacheEpoch
import app.n_zik.android.core.coil.ImageCacheFactory.artworkFileRevision
import app.n_zik.android.core.coil.ImageCacheFactory.artworkStoreVersion
import app.n_zik.android.core.coil.ImageCacheFactory.currentArtworkSource
import app.n_zik.android.core.coil.ImageCacheFactory.getDownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.isCurrentArtworkSource
import app.n_zik.android.core.coil.ImageCacheFactory.painterArtworkRequest
import app.n_zik.android.core.coil.ImageCacheFactory.requestCacheKey
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.isFileArtwork
import app.n_zik.android.core.coil.nextPainterArtwork
import app.n_zik.android.core.coil.artwork.rememberDisplayArtworkSource
import app.n_zik.android.core.coil.artwork.size
import app.n_zik.android.core.coil.artwork.thumbnail
import app.n_zik.android.core.coil.withFileRevision
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.MediaVisibility

private class PlayerArtworkContinuity(var painter: Painter? = null)

@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun rememberPlayerArtworkPainter(
    thumbnailUrl: String?,
    contentScale: ContentScale = ContentScale.Crop,
    @DrawableRes placeholder: Int? = null,
    @DrawableRes error: Int = R.drawable.ic_launcher_box,
    @DrawableRes fallback: Int = R.drawable.ic_launcher_box,
    onLoading: ((State.Loading) -> Unit)? = null,
    onSuccess: ((State.Success) -> Unit)? = null,
    onError: ((State.Error) -> Unit)? = null,
    publishArtworkColors: Boolean = false,
    onArtworkDrawn: (() -> Unit)? = null,
    playerArtworkMediaId: String? = null,
    sharePlayerArtwork: Boolean = false,
): AsyncImagePainter {
    val visibility = MediaVisibility.current
    if (visibility.hidden) {
        val symbol = rememberArtworkResourcePainter(R.drawable.musical_notes)
        if (onArtworkDrawn != null) SideEffect(onArtworkDrawn)
        return rememberAsyncImagePainter(
            model = null,
            imageLoader = LOADER,
            contentScale = ContentScale.Fit,
            placeholder = symbol,
            error = symbol,
            fallback = symbol,
        )
    }
    val requestProfile = rememberArtworkProfile()
    val sourceUrl = rememberDisplayArtworkSource(thumbnailUrl, requestProfile)
    val transformArtwork = rememberVideoArtworkPainterTransform(sourceUrl, contentScale)
    val cleanedUrl = sourceUrl?.let { cleanPrefix(it) }
    val validUrl = if (cleanedUrl.isNullOrBlank() || cleanedUrl == "null") null else cleanedUrl
    val decision = getDownloadDecision(validUrl)
    val version by artworkStoreVersion.collectAsStateWithLifecycle()
    val sourceRevision = rememberArtworkRevision(validUrl, requestProfile)
    val colorSource = validUrl?.let { currentArtworkSource(it, requestProfile) }
    val urlState = remember(validUrl, requestProfile, version, sourceRevision, decision.sourceSize) {
        mutableStateOf(validUrl?.thumbnail(decision.sourceSize))
    }

    var currentUrl by urlState
    val loadingPainter = rememberThemedImageLoadingPainter(
        thumbnailUrl,
        placeholder,
    )

    // A null model never resolves in Coil (the placeholder would show forever). Load the
    // fallback box as a resource so the painter settles on a drawable instead of hanging.
    if (currentUrl == null) {
        return rememberAsyncImagePainter(
            model = remember { ImageRequest.Builder(appContext()).data(R.drawable.ic_launcher_box).build() },
            imageLoader = LOADER,
            contentScale = contentScale,
            placeholder = loadingPainter,
            error = rememberArtworkResourcePainter(error),
            fallback = rememberArtworkResourcePainter(fallback)
        )
    }

    val fileUrl = validUrl?.takeIf(::isFileArtwork)
    var fileRevision by remember(fileUrl, sourceRevision) { mutableStateOf<String?>(null) }
    if (fileUrl != null) LaunchedEffect(fileUrl, sourceRevision) {
        fileRevision = withContext(NzikDispatchers.DATA) { artworkFileRevision(fileUrl) }
    }
    val attemptedUrl = currentUrl
    val stamp = fileRevision.orEmpty()
    val requestedData = artworkRequestData(
        attemptedUrl.takeIf { fileUrl == null || fileRevision != null },
        requestProfile,
    )
    val cacheKey = requestCacheKey(attemptedUrl, decision.quality, requestProfile, requestedData).withFileRevision(stamp)
    val usesPlayerArtwork = sharePlayerArtwork || playerArtworkMediaId != null
    val cacheEpoch = if (usesPlayerArtwork) artworkCacheEpoch.collectAsStateWithLifecycle().value else 0
    val retainedArtwork = if (playerArtworkMediaId != null) {
        remember(requestProfile, playerArtworkMediaId, cacheEpoch, visibility) { PlayerArtworkContinuity() }
    } else null
    fun isCurrentRequest(): Boolean = visibility.permitsMedia() && requestedData != null && attemptedUrl == currentUrl &&
        getActiveProfile(appContext()) == requestProfile &&
        (colorSource == null || isCurrentArtworkSource(colorSource)) &&
        requestCacheKey(attemptedUrl, decision.quality, requestProfile).withFileRevision(stamp) == cacheKey

    // A color animation should not rebuild a request or its fallback listener.
    val window = LocalWindowInfo.current.containerSize
    val displayEdge = if (isFileArtwork(attemptedUrl) || decision.original) {
        maxOf(window.width, window.height).takeIf { it > 0 } ?: 1000
    } else null
    val videoCrop = isVideoArtwork(sourceUrl) && contentScale == ContentScale.Crop
    val painterRequest = remember(
        urlState, attemptedUrl, requestedData, cacheKey, decision, validUrl, requestProfile, visibility,
        colorSource, cacheEpoch, usesPlayerArtwork, playerArtworkMediaId, displayEdge, videoCrop,
    ) {
        val request = painterArtworkRequest(
            requestedData, cacheKey, decision, validUrl, attemptedUrl,
            if (usesPlayerArtwork) PlayerArtworkDecodeScope(requestProfile, cacheEpoch) else null,
            ::isCurrentRequest,
            onFallback = { currentUrl = it },
        )
        if (displayEdge == null && playerArtworkMediaId == null && !videoCrop) request
        else request.newBuilder().apply {
            if (displayEdge != null) size(displayEdge, displayEdge)
            if (playerArtworkMediaId != null) precision(Precision.INEXACT)
            // A Coil crossfade would freeze the original crop after switching to Fit.
            if (playerArtworkMediaId != null || videoCrop) crossfade(false)
        }.build()
    }
    val errorPainter = rememberArtworkResourcePainter(error)
    val reportScope = if (onArtworkDrawn != null) rememberCoroutineScope() else null
    fun matches(result: ImageRequest): Boolean =
        result.data == requestedData && result.memoryCacheKey == cacheKey && isCurrentRequest()

    fun drawnPainter(source: Painter, request: ImageRequest) =
        if (reportScope != null && onArtworkDrawn != null && matches(request)) {
            ArtworkPresentedPainter(source) {
                reportScope.launch { if (matches(request)) onArtworkDrawn() }
            }
        } else source

    fun readyArtwork(): Painter? = retainedArtwork?.painter ?: if (playerArtworkMediaId != null && requestedData != null) {
        LOADER.memoryCache?.get(MemoryCache.Key(cacheKey))?.image?.let {
            transformArtwork(it.asPainter(appContext()))
        }
    } else null

    val painter = rememberAsyncImagePainter(
        model = painterRequest,
        imageLoader = LOADER,
        contentScale = contentScale,
        transform = { state ->
            when (state) {
                is State.Loading -> state.copy(painter = readyArtwork() ?: loadingPainter)
                is State.Success -> {
                    val artwork = transformArtwork(state.painter)
                    if (matches(state.result.request)) retainedArtwork?.painter = artwork
                    state.copy(painter = drawnPainter(artwork, state.result.request))
                }
                is State.Error -> {
                    val terminal = nextPainterArtwork(attemptedUrl, validUrl, state.result) == null
                    state.copy(painter = if (terminal && onArtworkDrawn != null && matches(state.result.request)) {
                        // Settle on the fallback frame without acknowledging the retained pixels.
                        drawnPainter(errorPainter, state.result.request)
                    } else readyArtwork() ?: errorPainter)
                }
                State.Empty -> readyArtwork()?.let { State.Loading(it) } ?: state
            }
        },
        onState = { state ->
            when (state) {
                is State.Loading -> if (state.painter === loadingPainter) onLoading?.invoke(state)
                is State.Success -> if (matches(state.result.request)) onSuccess?.invoke(state)
                is State.Error -> if (matches(state.result.request) &&
                    nextPainterArtwork(attemptedUrl, validUrl, state.result) == null
                ) onError?.invoke(state)
                State.Empty -> Unit
            }
        },
    )
    if (publishArtworkColors && colorSource != null && requestedData != null) {
        DisposableEffect(colorSource, painter, requestedData, cacheKey) {
            val remove = ArtworkColorCache.displayed.register(colorSource, painter.state.mapNotNull { frame ->
                when (frame) {
                    is State.Success -> if (matches(frame.result.request)) {
                        (frame.result.image as? BitmapImage)?.let {
                            DisplayedArtworkResult.Ready(DisplayedArtwork(it.bitmap, stamp))
                        } ?: DisplayedArtworkResult.Unavailable
                    } else null
                    is State.Error -> DisplayedArtworkResult.Unavailable.takeIf {
                        matches(frame.result.request) && nextPainterArtwork(attemptedUrl, validUrl, frame.result) == null
                    }
                    is State.Loading, State.Empty -> null
                }
            })
            onDispose(remove)
        }
    }
    return painter
}
