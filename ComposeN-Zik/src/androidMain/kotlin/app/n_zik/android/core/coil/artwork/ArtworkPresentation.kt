package app.n_zik.android.core.coil.artwork

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.MutableState
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter.State
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

import app.n_zik.android.core.coil.ImageCacheFactory.DownloadDecision
import app.n_zik.android.core.coil.cache.artworkRequestData
import app.n_zik.android.core.coil.cache.isContentArtwork
import app.n_zik.android.core.coil.painter.ArtworkPresentedPainter
import app.n_zik.android.core.coil.painter.rememberVideoArtworkContentScale
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coil.request.MediaArtworkInterceptor
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.core.coil.cache.ArtworkColorCache
import app.n_zik.android.core.coil.ImageCacheFactory.LOADER
import app.n_zik.android.core.coil.ImageCacheFactory.NetworkQuality
import app.n_zik.android.core.coil.ImageCacheFactory.artworkSourceRevision
import app.n_zik.android.core.coil.ImageCacheFactory.getDownloadDecision
import app.n_zik.android.core.coil.ImageCacheFactory.isLocalArtworkSource
import app.n_zik.android.core.coil.ImageCacheFactory.requestCacheKey
import app.n_zik.android.core.coil.ImageCacheFactory.thumbnailRequest
import app.n_zik.android.playback.services.automotive.artwork.ArtworkRevisions
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.core.coil.ImageCacheFactory.artworkStoreVersion
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.core.coil.painter.MissingArtworkThumbnail
import app.n_zik.android.core.coil.painter.imageLoadingBackground
import app.n_zik.android.core.coil.painter.rememberFramedImageLoadingPainter
import app.n_zik.android.core.coil.request.LocalArtworkLoadingGroup

/** Renders cached artwork and owns its Compose state. */
@OptIn(ExperimentalCoilApi::class)
internal object ArtworkPresentation {
    private val launcherArtwork = lazy {
        val options = BitmapFactory.Options().apply { inScaled = false }
        BitmapFactory.decodeResource(appContext().resources, R.drawable.ic_launcher_box, options).asImageBitmap()
    }

    /** The bundled artwork is profile-independent. Each caller owns its painter and shares pixels. */
    @Composable
    internal fun rememberArtworkResourcePainter(@DrawableRes id: Int = R.drawable.ic_launcher_box): Painter =
        if (id == R.drawable.ic_launcher_box) remember { BitmapPainter(launcherArtwork.value) }
        else painterResource(id)

    @Composable
    internal fun rememberLocalArtworkRevision(source: String?, profile: String? = null): Long {
        if (source == null || !isLocalArtworkSource(source)) return 0L
        return rememberArtworkRevision(source, profile)
    }

    @Composable
    internal fun rememberArtworkRevision(source: String?, profile: String? = null): Long {
        if (source.isNullOrBlank() || source == "null") return 0L
        val observedProfile = profile ?: rememberArtworkProfile()
        val changes = remember(source, observedProfile) {
            ArtworkRevisions.changes.map { artworkSourceRevision(source, observedProfile) }.distinctUntilChanged()
        }
        return key(source, observedProfile) {
            changes.collectAsStateWithLifecycle(
                initialValue = artworkSourceRevision(source, observedProfile),
                context = NzikDispatchers.DATA,
            ).value
        }
    }

    @Composable
    internal fun rememberArtworkProfile(): String {
        val context = LocalContext.current.applicationContext
        val preferences = context.profilePreferences
        var profile by remember(preferences) { mutableStateOf(getActiveProfile(context)) }
        DisposableEffect(preferences) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == activeProfileKey) profile = getActiveProfile(context)
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            profile = getActiveProfile(context)
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return profile
    }

    @Composable
    internal fun ObserveDisplayedArtwork() {
        val profile = rememberArtworkProfile()
        DisposableEffect(profile) {
            val remove = ArtworkColorCache.displayed.showPlayer(profile)
            onDispose(remove)
        }
    }

    @Composable
    private fun HiddenMediaSymbol(modifier: Modifier, shape: Shape?, contentDescription: String?) {
        val frame = if (shape == null) modifier else modifier.clip(shape)
        Box(frame.background(Color(0xFF41444C)), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.musical_notes),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(0.55f),
                contentScale = ContentScale.Fit,
            )
        }
    }

    private data class ArtworkRequest(
        val requestProfile: String?,
        val validUrl: String?,
        val decision: DownloadDecision,
        val resolvedScale: ContentScale,
        val imageModifier: Modifier,
        val urlState: MutableState<String?>,
    )

    @Composable
    private fun rememberArtworkRequest(
        thumbnailUrl: String?,
        contentScale: ContentScale,
        modifier: Modifier,
        shape: Shape?,
    ): ArtworkRequest {
        val requestProfile = if (isContentArtwork(thumbnailUrl)) rememberArtworkProfile() else null
        val sourceUrl = rememberDisplayArtworkSource(thumbnailUrl, requestProfile)
        val resolvedScale = rememberVideoArtworkContentScale(sourceUrl, contentScale)
        val imageModifier = if (shape == null) modifier else modifier.glassImageRim(shape)
        val cleanedUrl = sourceUrl?.let { cleanPrefix(it) }
        val validUrl = if (cleanedUrl.isNullOrBlank() || cleanedUrl == "null") null else cleanedUrl
        val decision = getDownloadDecision(validUrl)
        val version by artworkStoreVersion.collectAsStateWithLifecycle()
        val localRevision = rememberLocalArtworkRevision(validUrl, requestProfile)
        val currentUrl = remember(validUrl, requestProfile, version, localRevision, decision.sourceSize) {
            mutableStateOf(validUrl?.thumbnail(decision.sourceSize))
        }
        return ArtworkRequest(requestProfile, validUrl, decision, resolvedScale, imageModifier, currentUrl)
    }

    /** Keep the Coil listener tied to the exact URL state it can update on fallback. */
    @Composable
    internal fun rememberThumbnailRequest(
        validUrl: String?,
        decision: DownloadDecision,
        urlState: MutableState<String?>,
        retryMissingVideo: Boolean,
        requestProfile: String?,
    ): ImageRequest {
        val owner = requestProfile ?: getActiveProfile(appContext())
        val url = urlState.value
        val cacheKey = requestCacheKey(url, decision.quality, owner)
        return remember(owner, validUrl, decision, urlState, url, cacheKey, retryMissingVideo) {
            thumbnailRequest(
                validUrl, decision, currentUrl = { urlState.value },
                onUrlChanged = { urlState.value = it }, retryMissingVideo = retryMissingVideo, profile = owner,
            )
        }
    }

    @Composable
    fun Thumbnail(
        thumbnailUrl: String?,
        contentDescription: String? = null,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier.clip(thumbnailShape()).fillMaxSize(),
        shape: Shape? = thumbnailShape(),
        fallbackIfAbsent: Boolean = false,
        onArtworkDrawn: (() -> Unit)? = null,
    ) {
        if (MediaVisibility.hidden) {
            HiddenMediaSymbol(modifier, shape, contentDescription)
            if (onArtworkDrawn != null) SideEffect(onArtworkDrawn)
            return
        }
        val (requestProfile, validUrl, decision, resolvedScale, imageModifier, urlState) =
            rememberArtworkRequest(thumbnailUrl, contentScale, modifier, shape)
        val currentUrl by urlState

        val loadingPainter = rememberFramedImageLoadingPainter(
            thumbnailUrl,
        )

        if (currentUrl == null) {
            MissingArtworkThumbnail(imageModifier, resolvedScale, loadingPainter,
                immediate = fallbackIfAbsent && (thumbnailUrl.isNullOrBlank() || thumbnailUrl == "null"))
            if (onArtworkDrawn != null) SideEffect(onArtworkDrawn)
            return
        }

        val loading = remember(currentUrl) { mutableStateOf(true) }
        LocalArtworkLoadingGroup.current?.Track(loading)

        val request = rememberThumbnailRequest(validUrl, decision, urlState, true, requestProfile)

        val fallbackPainter = rememberArtworkResourcePainter()
        val reportScope = if (onArtworkDrawn != null) rememberCoroutineScope() else null
        val requestedUrl = currentUrl
        fun presented(painter: Painter): Painter =
            if (reportScope == null || onArtworkDrawn == null) painter else ArtworkPresentedPainter(painter) {
                reportScope.launch { if (requestedUrl == currentUrl) onArtworkDrawn() }
            }
        AsyncImage(
            model = request,
            imageLoader = LOADER,
            contentDescription = contentDescription,
            contentScale = resolvedScale,
            modifier = imageModifier.imageLoadingBackground(loadingPainter) { loading.value },
            transform = { state ->
                thumbnailFrame(state, loadingPainter, fallbackPainter, onArtworkDrawn != null, ::presented)
            },
            onState = { state -> loading.value = state is State.Loading || state == State.Empty },
        )
    }

    private fun thumbnailFrame(
        state: State,
        loadingPainter: Painter,
        fallbackPainter: Painter,
        reportDraw: Boolean,
        presented: (Painter) -> Painter,
    ): State =
        when (state) {
            is State.Loading -> state.copy(painter = loadingPainter)
            is State.Success -> if (!reportDraw) state else state.copy(painter = presented(state.painter))
            is State.Error -> state.copy(painter = presented(fallbackPainter))
            State.Empty -> state
        }

    @Composable
    fun SubcomposeImage(
        thumbnailUrl: String?,
        contentDescription: String? = null,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier,
        @DrawableRes error: Int = R.drawable.ic_launcher_box,
        shape: Shape = RectangleShape,
    ) {
        if (MediaVisibility.hidden) {
            HiddenMediaSymbol(modifier, shape, contentDescription)
            return
        }
        val (requestProfile, validUrl, decision, resolvedScale, imageModifier, urlState) =
            rememberArtworkRequest(thumbnailUrl, contentScale, modifier, shape)
        val currentUrl by urlState

        val loadingPainter = rememberFramedImageLoadingPainter(
            thumbnailUrl,
        )

        if (currentUrl == null) {
            MissingArtworkThumbnail(imageModifier, resolvedScale, loadingPainter)
            return
        }

        val request = rememberThumbnailRequest(validUrl, decision, urlState, false, requestProfile)

        SubcomposeAsyncImage(
            model = request,
            imageLoader = LOADER,
            contentDescription = contentDescription,
            contentScale = resolvedScale,
            modifier = imageModifier,
            loading = {
                Image(
                    painter = loadingPainter,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().imageLoadingBackground(loadingPainter),
                    contentScale = resolvedScale
                )
            },
            error = {
                Image(
                    painter = rememberArtworkResourcePainter(error),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = resolvedScale
                )
            }
        )
    }

    @Composable
    fun AsyncImage(
        thumbnailUrl: String?,
        contentDescription: String? = null,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier,
        onLoading: ((State.Loading) -> Unit)? = null,
        onSuccess: ((State.Success) -> Unit)? = null,
        onError: ((State.Error) -> Unit)? = null,
        shape: Shape? = RectangleShape,
        mediaArtwork: Boolean = true,
    ) {
        if (mediaArtwork && MediaVisibility.hidden) {
            HiddenMediaSymbol(modifier, shape, contentDescription)
            return
        }
        val (requestProfile, validUrl, decision, resolvedScale, imageModifier, urlState) =
            rememberArtworkRequest(thumbnailUrl, contentScale, modifier, shape)
        val currentUrl by urlState

        val loadingPainter = rememberFramedImageLoadingPainter(
            thumbnailUrl,
        )

        if (currentUrl == null) {
            MissingArtworkThumbnail(imageModifier, resolvedScale, loadingPainter)
            return
        }

        val loading = remember(currentUrl) { mutableStateOf(true) }
        LocalArtworkLoadingGroup.current?.Track(loading)

        val original = rememberThumbnailRequest(validUrl, decision, urlState, true, requestProfile)
        val request = if (mediaArtwork) original else remember(original) {
            original.newBuilder().apply { extras[MediaArtworkInterceptor.nonMediaImage] = true }.build()
        }

        AsyncImage(
            model = request,
            imageLoader = LOADER,
            contentDescription = contentDescription,
            contentScale = resolvedScale,
            modifier = imageModifier.imageLoadingBackground(loadingPainter) { loading.value },
            placeholder = loadingPainter,
            error = rememberArtworkResourcePainter(),
            fallback = rememberArtworkResourcePainter(),
            onLoading = { state -> loading.value = true; onLoading?.invoke(state) },
            onSuccess = { state -> loading.value = false; onSuccess?.invoke(state) },
            onError = { state ->
                loading.value = false
                val errorMsg = state.result.throwable.message ?: ""
                if (errorMsg.contains("404") && currentUrl?.contains("i.ytimg.com/vi/") == true) {
                    val fallback = currentUrl.getNextYouTubeFallback()
                    if (fallback != null) {
                        // Re-trigger via currentUrl in listener above
                        return@AsyncImage
                    }
                }
                onError?.invoke(state)
            }
        )
    }

    /** Keeps the loading frame stable during model resolution and invalidates pixels by cache key. */
    @Composable
    fun LocalAsyncImage(
        model: Any?,
        contentDescription: String?,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier,
        cacheKey: String? = null,
        @DrawableRes placeholder: Int? = null,
        @DrawableRes fallback: Int? = R.drawable.ic_launcher_box,
        fallbackDelayMs: Long = 4_000L,
        shape: Shape? = RectangleShape,
        isResolvingModel: Boolean = false,
        loadIdentity: Any? = model,
        crossfade: Boolean? = null,
        onSuccess: ((State.Success) -> Unit)? = null,
        mediaArtwork: Boolean = true,
    ) {
        if (mediaArtwork && MediaVisibility.hidden) {
            HiddenMediaSymbol(modifier, shape, contentDescription)
            return
        }
        val imageModifier = if (shape == null) modifier else modifier.glassImageRim(shape)
        // Visual identity is independent of request/cache invalidations and model resolution.
        val loadingPainter = rememberFramedImageLoadingPainter(loadIdentity, placeholder)
        if (model == null) {
            ResolvingArtwork(
                loadIdentity, isResolvingModel, fallbackDelayMs, fallback, loadingPainter,
                contentDescription, imageModifier, contentScale,
            )
            return
        }

        val (profile, scopedModel, scopedKey) = rememberLocalArtwork(model, cacheKey)
        val loading = remember(scopedModel, scopedKey) { mutableStateOf(true) }
        LocalArtworkLoadingGroup.current?.Track(loading)

        val request = localArtworkRequest(scopedModel, mediaArtwork, scopedKey, crossfade)

        AsyncImage(
            model = request,
            imageLoader = LOADER,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = imageModifier.imageLoadingBackground(loadingPainter) { loading.value },
            placeholder = loadingPainter,
            error = fallback?.let { rememberArtworkResourcePainter(it) },
            onLoading = { loading.value = true },
            onSuccess = { state ->
                loading.value = false
                if (profile == null || getActiveProfile(appContext()) == profile) onSuccess?.invoke(state)
            },
            onError = { loading.value = false },
        )
    }

    @Composable
    private fun ResolvingArtwork(
        loadIdentity: Any?,
        isResolvingModel: Boolean,
        fallbackDelayMs: Long,
        @DrawableRes fallback: Int?,
        loadingPainter: Painter,
        contentDescription: String?,
        imageModifier: Modifier,
        contentScale: ContentScale,
    ) {
        var showFallback by remember(loadIdentity) { mutableStateOf(false) }
        LaunchedEffect(loadIdentity, isResolvingModel, fallbackDelayMs) {
            showFallback = false
            if (!isResolvingModel) {
                delay(fallbackDelayMs)
                showFallback = true
            }
        }
        val painter = if (showFallback) fallback?.let { rememberArtworkResourcePainter(it) } else loadingPainter
        if (painter != null) Image(
            painter = painter,
            contentDescription = contentDescription,
            modifier = imageModifier.fillMaxSize().imageLoadingBackground(loadingPainter) { !showFallback },
            contentScale = contentScale
        )
    }

    private data class LocalArtwork(val profile: String?, val model: Any?, val key: String?)

    @Composable
    private fun rememberLocalArtwork(model: Any, cacheKey: String?): LocalArtwork {
        val contentUrl = when (model) {
            is Uri, is String -> model.toString().takeIf(::isContentArtwork)
            else -> null
        }
        val profile = if (contentUrl != null) rememberArtworkProfile() else null
        val scopedUrl = profile?.let { artworkRequestData(contentUrl, it) }
        val scopedModel = if (profile == null) model else scopedUrl
        val scopedKey = if (profile == null) cacheKey else {
            val ownerKey = requestCacheKey(contentUrl, NetworkQuality.HIGH, profile, scopedUrl)
            cacheKey?.let { "$ownerKey-$it" } ?: ownerKey
        }
        return LocalArtwork(profile, scopedModel, scopedKey)
    }

    private fun localArtworkRequest(
        scopedModel: Any?,
        mediaArtwork: Boolean,
        scopedKey: String?,
        crossfade: Boolean?,
    ): ImageRequest {
        return ImageRequest.Builder(appContext())
            .data(scopedModel)
            .apply { if (!mediaArtwork) extras[MediaArtworkInterceptor.nonMediaImage] = true }
            .apply {
                if (scopedKey != null) {
                    diskCacheKey(scopedKey)
                    memoryCacheKey(scopedKey)
                }
            }
            .apply { if (crossfade != null) crossfade(crossfade) }
            .build()
    }
}
