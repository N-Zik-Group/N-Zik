package app.n_zik.android.core.coil.painter

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory.DownloadDecision
import app.n_zik.android.core.coil.cache.ArtworkSource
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
import app.n_zik.android.data.settings.MediaVisibilitySnapshot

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
        return rememberHiddenArtwork(onArtworkDrawn)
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

    val currentUrl by urlState
    val loadingPainter = rememberThemedImageLoadingPainter(
        thumbnailUrl,
        placeholder,
    )

    // A null model never resolves in Coil (the placeholder would show forever). Load the
    // fallback box as a resource so the painter settles on a drawable instead of hanging.
    if (currentUrl == null) {
        return rememberFallbackArtwork(contentScale, loadingPainter, error, fallback)
    }

    val attemptedUrl = currentUrl
    val attempt = rememberArtworkAttempt(
        attemptedUrl, validUrl, requestProfile, sourceRevision, visibility, colorSource, decision, urlState,
    )
    val requestedData = attempt.requestedData
    val cacheKey = attempt.cacheKey
    val usesPlayerArtwork = sharePlayerArtwork || playerArtworkMediaId != null
    val cacheEpoch = if (usesPlayerArtwork) artworkCacheEpoch.collectAsStateWithLifecycle().value else 0
    val retainedArtwork = if (playerArtworkMediaId != null) {
        remember(requestProfile, playerArtworkMediaId, cacheEpoch, visibility) { PlayerArtworkContinuity() }
    } else null

    // A color animation should not rebuild a request or its fallback listener.
    val displayEdge = playerDisplayEdge(attemptedUrl, decision)
    val videoCrop = isVideoArtwork(sourceUrl) && contentScale == ContentScale.Crop
    val painterRequest = remember(
        urlState, attemptedUrl, requestedData, cacheKey, decision, validUrl, requestProfile, visibility,
        colorSource, cacheEpoch, usesPlayerArtwork, playerArtworkMediaId, displayEdge, videoCrop,
    ) {
        val request = painterArtworkRequest(
            requestedData, cacheKey, decision, validUrl, attemptedUrl,
            if (usesPlayerArtwork) PlayerArtworkDecodeScope(requestProfile, cacheEpoch) else null,
            attempt::isCurrentRequest,
            onFallback = { urlState.value = it },
        )
        request.adjustPlayerDecode(displayEdge, playerArtworkMediaId, videoCrop)
    }
    val errorPainter = rememberArtworkResourcePainter(error)
    val reportScope = if (onArtworkDrawn != null) rememberCoroutineScope() else null
    val frames = PlayerArtworkFrames(
        attempt, retainedArtwork, playerArtworkMediaId, transformArtwork, loadingPainter, errorPainter,
        reportScope, onArtworkDrawn,
    )

    val painter = rememberAsyncImagePainter(
        model = painterRequest,
        imageLoader = LOADER,
        contentScale = contentScale,
        transform = frames::transform,
        onState = { state -> frames.notify(state, onLoading, onSuccess, onError) },
    )
    if (publishArtworkColors) PublishArtworkColors(attempt, painter)
    return painter
}

@Composable
private fun PublishArtworkColors(attempt: PlayerArtworkAttempt, painter: AsyncImagePainter) {
    val colorSource = attempt.colorSource
    val requestedData = attempt.requestedData
    val cacheKey = attempt.cacheKey
    if (colorSource != null && requestedData != null) {
        DisposableEffect(colorSource, painter, requestedData, cacheKey) {
            val remove = ArtworkColorCache.displayed.register(colorSource, painter.state.mapNotNull(attempt::displayed))
            onDispose(remove)
        }
    }
}

@Composable
private fun playerDisplayEdge(attemptedUrl: String?, decision: DownloadDecision): Int? {
    val window = LocalWindowInfo.current.containerSize
    return if (isFileArtwork(attemptedUrl) || decision.original) {
        maxOf(window.width, window.height).takeIf { it > 0 } ?: 1000
    } else null
}

@Composable
private fun rememberHiddenArtwork(onArtworkDrawn: (() -> Unit)?): AsyncImagePainter {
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

@Composable
private fun rememberFallbackArtwork(
    contentScale: ContentScale,
    loadingPainter: Painter,
    @DrawableRes error: Int,
    @DrawableRes fallback: Int,
): AsyncImagePainter {
    return rememberAsyncImagePainter(
        model = remember { ImageRequest.Builder(appContext()).data(R.drawable.ic_launcher_box).build() },
        imageLoader = LOADER,
        contentScale = contentScale,
        placeholder = loadingPainter,
        error = rememberArtworkResourcePainter(error),
        fallback = rememberArtworkResourcePainter(fallback)
    )
}

@Composable
private fun rememberArtworkAttempt(
    attemptedUrl: String?,
    validUrl: String?,
    requestProfile: String,
    sourceRevision: Long,
    visibility: MediaVisibilitySnapshot,
    colorSource: ArtworkSource?,
    decision: DownloadDecision,
    urlState: MutableState<String?>,
): PlayerArtworkAttempt {
    val fileUrl = validUrl?.takeIf(::isFileArtwork)
    var fileRevision by remember(fileUrl, sourceRevision) { mutableStateOf<String?>(null) }
    if (fileUrl != null) LaunchedEffect(fileUrl, sourceRevision) {
        fileRevision = withContext(NzikDispatchers.DATA) { artworkFileRevision(fileUrl) }
    }
    val stamp = fileRevision.orEmpty()
    val requestedData = artworkRequestData(
        attemptedUrl.takeIf { fileUrl == null || fileRevision != null },
        requestProfile,
    )
    val cacheKey = requestCacheKey(attemptedUrl, decision.quality, requestProfile, requestedData).withFileRevision(stamp)
    return PlayerArtworkAttempt(
        attemptedUrl, validUrl, requestProfile, visibility, colorSource, decision, urlState,
        requestedData, cacheKey, stamp,
    )
}

@OptIn(ExperimentalCoilApi::class)
private class PlayerArtworkAttempt(
    val attemptedUrl: String?,
    val validUrl: String?,
    private val requestProfile: String,
    private val visibility: MediaVisibilitySnapshot,
    val colorSource: ArtworkSource?,
    private val decision: DownloadDecision,
    private val urlState: MutableState<String?>,
    val requestedData: String?,
    val cacheKey: String,
    private val stamp: String,
) {
    fun isCurrentRequest(): Boolean = visibility.permitsMedia() && requestedData != null && attemptedUrl == urlState.value &&
        getActiveProfile(appContext()) == requestProfile &&
        (colorSource == null || isCurrentArtworkSource(colorSource)) &&
        requestCacheKey(attemptedUrl, decision.quality, requestProfile).withFileRevision(stamp) == cacheKey

    fun matches(result: ImageRequest): Boolean =
        result.data == requestedData && result.memoryCacheKey == cacheKey && isCurrentRequest()

    fun displayed(frame: State): DisplayedArtworkResult? =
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
}

private fun ImageRequest.adjustPlayerDecode(displayEdge: Int?, playerArtworkMediaId: String?, videoCrop: Boolean): ImageRequest {
    return if (displayEdge == null && playerArtworkMediaId == null && !videoCrop) this
    else newBuilder().apply {
        if (displayEdge != null) size(displayEdge, displayEdge)
        if (playerArtworkMediaId != null) precision(Precision.INEXACT)
        // A Coil crossfade would freeze the original crop after switching to Fit.
        if (playerArtworkMediaId != null || videoCrop) crossfade(false)
    }.build()
}

@OptIn(ExperimentalCoilApi::class)
private class PlayerArtworkFrames(
    private val attempt: PlayerArtworkAttempt,
    private val retainedArtwork: PlayerArtworkContinuity?,
    private val playerArtworkMediaId: String?,
    private val transformArtwork: (Painter) -> Painter,
    private val loadingPainter: Painter,
    private val errorPainter: Painter,
    private val reportScope: CoroutineScope?,
    private val onArtworkDrawn: (() -> Unit)?,
) {
    private fun drawnPainter(source: Painter, request: ImageRequest) =
        if (reportScope != null && onArtworkDrawn != null && attempt.matches(request)) {
            ArtworkPresentedPainter(source) {
                reportScope.launch { if (attempt.matches(request)) onArtworkDrawn() }
            }
        } else source

    private fun readyArtwork(): Painter? = retainedArtwork?.painter ?: if (playerArtworkMediaId != null && attempt.requestedData != null) {
        LOADER.memoryCache?.get(MemoryCache.Key(attempt.cacheKey))?.image?.let {
            transformArtwork(it.asPainter(appContext()))
        }
    } else null

    fun transform(state: State): State =
        when (state) {
            is State.Loading -> state.copy(painter = readyArtwork() ?: loadingPainter)
            is State.Success -> {
                val artwork = transformArtwork(state.painter)
                if (attempt.matches(state.result.request)) retainedArtwork?.painter = artwork
                state.copy(painter = drawnPainter(artwork, state.result.request))
            }
            is State.Error -> {
                val terminal = nextPainterArtwork(attempt.attemptedUrl, attempt.validUrl, state.result) == null
                state.copy(painter = if (terminal && onArtworkDrawn != null && attempt.matches(state.result.request)) {
                    // Settle on the fallback frame without acknowledging the retained pixels.
                    drawnPainter(errorPainter, state.result.request)
                } else readyArtwork() ?: errorPainter)
            }
            State.Empty -> readyArtwork()?.let { State.Loading(it) } ?: state
        }

    fun notify(
        state: State,
        onLoading: ((State.Loading) -> Unit)?,
        onSuccess: ((State.Success) -> Unit)?,
        onError: ((State.Error) -> Unit)?,
    ) {
        when (state) {
            is State.Loading -> if (state.painter === loadingPainter) onLoading?.invoke(state)
            is State.Success -> if (attempt.matches(state.result.request)) onSuccess?.invoke(state)
            is State.Error -> if (attempt.matches(state.result.request) &&
                nextPainterArtwork(attempt.attemptedUrl, attempt.validUrl, state.result) == null
            ) onError?.invoke(state)
            State.Empty -> Unit
        }
    }
}
