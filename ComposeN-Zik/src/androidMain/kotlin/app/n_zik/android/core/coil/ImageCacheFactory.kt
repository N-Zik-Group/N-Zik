package app.n_zik.android.core.coil

import java.io.File
import java.util.concurrent.TimeUnit

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.collection.LruCache
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePainter.State
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.appTextResources
import app.n_zik.android.cleanPrefix
import app.n_zik.android.components.image.keepsOriginalArtwork
import app.n_zik.android.components.player.ArtworkSource
import app.n_zik.android.components.player.SharedArtworkColors
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.coilImageCacheDir
import app.n_zik.android.playback.services.automotive.models.ArtworkRevisions
import app.n_zik.android.thumbnailShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile

@OptIn(ExperimentalCoilApi::class)
object ImageCacheFactory {

    @Composable
    internal fun rememberArtworkResourcePainter(@DrawableRes id: Int = R.drawable.ic_launcher_box): Painter =
        ArtworkPresentation.rememberArtworkResourcePainter(id)

    /** Builds the Coil loader used before application dependencies are initialized. */
    internal fun bootstrapLoader(context: Context): ImageLoader = ImageLoader.Builder(context).build()

    /**
     * The Coil disk-cache dir of the ACTIVE profile (spec-profile-data-separation):
     * `coil` (base) or `coil_<id>` (separate), under that profile's location setting
     * (a shared item follows the BASE profile's setting — see [coilImageCacheDir]).
     * Extracted from the [DISK_CACHE] lazy so the selection is unit-testable.
     */
    internal fun coilDiskCacheDir(context: Context): File =
        coilImageCacheDir(context, getActiveProfile(context))

    val DISK_CACHE: DiskCache get() = ProfileArtworkCache.DISK_CACHE

    internal fun <T> captureCleanupState(capture: (Long) -> T): T =
        ProfileArtworkCache.captureCleanupState(capture)

    internal fun profileMetadataFiles(identity: ProfileStorageIdentity): Set<String> =
        ProfileArtworkCache.profileMetadataFiles(identity)

    internal fun profileMetadataStoreName(context: Context, base: String): String =
        ProfileArtworkCache.profileMetadataStoreName(context, base)

    enum class NetworkQuality(val size: Int, val ttl: Long) {
        LOW(300, TimeUnit.HOURS.toMillis(1)),
        MEDIUM(700, TimeUnit.HOURS.toMillis(24)),
        HIGH(1000, TimeUnit.DAYS.toMillis(14))
    }

    data class DownloadDecision(
        val useNetwork: Boolean,
        val quality: NetworkQuality,
        val original: Boolean = false,
    ) {
        val sourceSize: Int get() = if (original) ORIGINAL_SOURCE_SIZE else quality.size
    }

    private const val COOLDOWN_MS = 10 * 1000L
    private val cooldownMap = ArtworkQualityCooldown(COOLDOWN_MS)
    private val artworkCacheKeys = ArtworkCacheKeys()
    private val playerArtworkCacheEpoch = MutableStateFlow(0)
    internal val artworkCacheEpoch: StateFlow<Int> get() = playerArtworkCacheEpoch
    private val storeVersion get() = ProfileArtworkCache.storeVersion
    internal val artworkStoreVersion: StateFlow<Int> get() = storeVersion
    private val diskRevisions get() = ProfileArtworkCache.diskRevisions
    internal val PlaylistThumbnailStore get() = ProfileArtworkCache.PlaylistThumbnailStore
    private val cacheMetadataStore get() = ProfileArtworkCache.CacheMetadataStore

    val LOADER: ImageLoader by lazy {
        ImageLoader.Builder(appContext())
            .crossfade(true)
            // Rewind screenshots draw through a software canvas. Bitmap callers can opt in to hardware.
            .allowHardware(false)
            .memoryCache { MemoryCache.Builder().maxSizePercent(appContext(), 0.15).strongReferencesEnabled(true).build() }
            .diskCache(DISK_CACHE)
            .components {
                add(PlayerArtworkDecodeInterceptor())
                add(OkHttpNetworkFetcherFactory(
                    callFactory = { request: Request ->
                        NetworkClientFactory.getClient().newCall(request)
                    }
                ))
            }
            .build()
    }

    fun generateCacheKeySync(url: String?, quality: NetworkQuality): String =
        artworkCacheKeys.generateArtworkCacheKey(url, quality, null)

    internal fun requestCacheKey(
        url: String?,
        quality: NetworkQuality,
        profile: String,
        scopedUrl: String? = null,
    ): String = if (isContentArtwork(url)) {
        artworkCacheKeys.generateArtworkCacheKey(url, quality, profile, scopedUrl)
    } else generateCacheKeySync(url, quality)

    internal fun isLocalArtworkSource(source: String?): Boolean {
        if (source.isNullOrBlank()) return false
        val clean = cleanPrefix(source)
        return clean.startsWith("file:", ignoreCase = true) ||
            clean.startsWith("content:", ignoreCase = true) || File(clean).isAbsolute
    }

    @Composable
    internal fun rememberLocalArtworkRevision(source: String?, profile: String? = null): Long =
        ArtworkPresentation.rememberLocalArtworkRevision(source, profile)

    @Composable
    internal fun rememberArtworkRevision(source: String?, profile: String? = null): Long =
        ArtworkPresentation.rememberArtworkRevision(source, profile)

    internal fun artworkSourceRevision(source: String?, profile: String): Long {
        val uri = source?.let(::cleanPrefix) ?: return 0L
        val sourceRevision = currentArtworkSource(uri, profile)
        return sourceRevision.localRevision + sourceRevision.remoteRevision
    }

    internal fun artworkColorSource(url: String?, profile: String): ArtworkSource? =
        displayArtworkSource(url, profile)?.let(::cleanPrefix)?.takeUnless { it.isBlank() || it == "null" }
            ?.let { currentArtworkSource(it, profile) }

    /** Aliases share invalidation, while extraction still distinguishes crops and exact source URIs. */
    internal fun artworkColorIdentity(url: String?, profile: String): String? {
        val cleaned = url?.let(::cleanPrefix)?.takeUnless { it.isBlank() || it == "null" } ?: return null
        val source = signedRemoteArtworkSource(cleaned, profile) ?: cleaned
        if (source.startsWith("file:", ignoreCase = true)) return Uri.parse(source).path ?: source
        val remote = source.toHttpUrlOrNull() ?: return source
        val path = remote.pathSegments
        if (remote.host == "i.ytimg.com" && path.size >= 3 &&
            path.first() in setOf("vi", "pl_c", "podcasts_artwork")
        ) return "https://i.ytimg.com/${path[0]}/${path[1]}"
        if (remote.host == "yt3.ggpht.com" || remote.host == "googleusercontent.com" ||
            remote.host.endsWith(".googleusercontent.com")
        ) return source.thumbnail(ORIGINAL_SOURCE_SIZE)
        return source
    }

    internal fun currentArtworkSource(uri: String, profile: String): ArtworkSource {
        val signedRemote = signedRemoteArtworkSource(uri, profile)
        val source = signedRemote ?: uri
        return ArtworkSource(
            profile = profile,
            uri = uri,
            localRevision = if (isLocalArtworkSource(source)) ArtworkRevisions.current(source, profile) else 0L,
            remoteRevision = if (isRemoteArtworkSource(source)) ArtworkRevisions.global() + remoteArtworkRevision(source) else 0L,
            signedRemote = signedRemote != null,
        )
    }

    private fun remoteArtworkRevision(url: String): Long =
        if (isRemoteArtworkSource(url)) {
            diskRevisions.current(artworkCacheKeys.artworkBaseKey(url, NetworkQuality.HIGH))
        } else 0L

    internal fun isCurrentArtworkSource(source: ArtworkSource): Boolean =
        source == currentArtworkSource(source.uri, source.profile)

    internal fun artworkFileRevision(uri: String): String {
        val file = when {
            uri.startsWith("file:", ignoreCase = true) -> Uri.parse(uri).path?.let(::File)
            File(uri).isAbsolute -> File(uri)
            else -> null
        }
        return file?.let { "${it.lastModified()}:${it.length()}" }.orEmpty()
    }

    @Composable
    internal fun rememberArtworkProfile(): String = ArtworkPresentation.rememberArtworkProfile()

    @Composable
    internal fun ObserveDisplayedArtwork() = ArtworkPresentation.ObserveDisplayedArtwork()

    fun clearCacheForKey(url: String?, quality: NetworkQuality, invalidateColors: Boolean = true) {
        if (url == null) return
        val profile = getActiveProfile(appContext())
        val key = requestCacheKey(url, quality, profile)
        try {
            evictCacheKey(key)
        } catch (error: Exception) {
            Timber.tag("ImageCacheFactory").w("Unable to evict image cache key (%s)", error.javaClass.simpleName)
        }
        // Publish only after pixel eviction so palette readers cannot reuse the evicted pixels.
        if (invalidateColors) SharedArtworkColors.invalidateSources(setOf(url), profile)
    }

    /** Explicit update actions must report failed eviction instead of claiming a complete cover reset. */
    internal fun refreshArtworkSourcesOrThrow(urls: Set<String>, profile: String) = synchronized(ProfileArtworkCache.diskMutationLock) {
        val sources = urls.flatMapTo(mutableSetOf()) { url ->
            val cleaned = cleanPrefix(url)
            val effective = signedRemoteArtworkSource(cleaned, profile) ?: cleaned
            buildSet {
                add(url)
                add(cleaned)
                add(effective)
                if (effective.toHttpUrlOrNull() != null) addAll(coverSourceCandidates(effective))
                effective.thumbnail(ORIGINAL_SOURCE_SIZE)?.let(::add)
                effective.thumbnail(1200)?.let(::add)
            }
        }
        val keys = sources.flatMapTo(mutableSetOf()) { url ->
            NetworkQuality.entries.map { requestCacheKey(url, it, profile) }
        }
        keys.forEach(::evictCacheKey)
        diskRevisions.refresh(sources.filter(::isRemoteArtworkSource).flatMapTo(mutableSetOf()) { url ->
            NetworkQuality.entries.map { artworkCacheKeys.artworkBaseKey(url, it) }
        })
        SharedArtworkColors.invalidateSources(sources, profile)
        val localSources = sources.filter(::isLocalArtworkSource)
        if (localSources.isNotEmpty()) ArtworkRevisions.invalidateSources(localSources, profile)
        else if (sources.any(::isRemoteArtworkSource)) ArtworkRevisions.notifyRemoteRefresh()
        storeVersion.update { it + 1 }
    }

    private fun evictCacheKey(key: String) {
        LOADER.memoryCache?.remove(MemoryCache.Key(key))
        DISK_CACHE.remove(key)
    }

    fun getNetworkQuality(): NetworkQuality = ArtworkNetworkQuality.getNetworkQuality()

    fun getActualNetworkQuality(): NetworkQuality =
        ArtworkNetworkQuality.getActualNetworkQuality(appContext())

    fun getCurrentNetworkQuality(): NetworkQuality = getActualNetworkQuality()

    internal fun refreshArtworkQuality() {
        cooldownMap.clear()
        storeVersion.update { it + 1 }
    }

    fun getDownloadDecision(thumbnailUrl: String?): DownloadDecision {
        if (thumbnailUrl.isNullOrBlank() || thumbnailUrl == "null") {
            return DownloadDecision(false, NetworkQuality.LOW)
        }

        if (keepsOriginalArtwork(appContext())) return DownloadDecision(true, NetworkQuality.HIGH, original = true)

        return cooldownMap.decide(thumbnailUrl, SystemClock.elapsedRealtime(), cacheMetadataStore.get(thumbnailUrl),
            ::getNetworkQuality)
    }

    /** The displayed cover and prefetch share the pending request size until it resolves. */
    internal class ArtworkQualityCooldown(private val durationMillis: Long) {
        private data class Attempt(val startedAt: Long, val quality: NetworkQuality)
        private val attempts = LruCache<String, Attempt>(512)
        private var generation = 0L

        fun decide(source: String, now: Long, cached: NetworkQuality?, available: () -> NetworkQuality): DownloadDecision {
            if (cached == NetworkQuality.HIGH) return DownloadDecision(false, cached)
            fun recentAttempt() = attempts.get(source)?.takeIf { now - it.startedAt < durationMillis }
            val probeGeneration = synchronized(attempts) { generation }
            val desired = recentAttempt()?.quality ?: available()
            // The network detector can make Binder calls. Only serialize the cache lookup and write.
            val quality = synchronized(attempts) {
                val recent = recentAttempt()
                val chosen = recent?.quality ?: desired
                if (probeGeneration == generation && recent == null && (cached == null || chosen > cached)) {
                    attempts.put(source, Attempt(now, chosen))
                }
                maxOf(cached ?: NetworkQuality.LOW, chosen)
            }
            return DownloadDecision(cached == null || quality > cached, quality)
        }

        fun clear() = synchronized(attempts) {
            generation++
            attempts.evictAll()
        }
    }

    internal fun thumbnailRequest(
        originalUrl: String?,
        decision: DownloadDecision,
        currentUrl: () -> String?,
        onUrlChanged: (String?) -> Unit,
        retryMissingVideo: Boolean,
        profile: String?,
    ): ImageRequest {
        val owner = profile ?: getActiveProfile(appContext())
        val requestedUrl = currentUrl()
        val data = artworkRequestData(requestedUrl, owner)
        val cacheKey = requestCacheKey(requestedUrl, decision.quality, owner, data)
        return ImageRequest.Builder(appContext())
            .data(data)
            .diskCacheKey(cacheKey)
            .memoryCacheKey(cacheKey)
            .listener(
                onSuccess = { _, result ->
                    if (getActiveProfile(appContext()) != owner) return@listener
                    if (result.dataSource != DataSource.MEMORY_CACHE) {
                        requestedUrl?.let(PlaylistThumbnailStore::save)
                    }
                    if (originalUrl != null && decision.useNetwork) {
                        cacheMetadataStore.save(originalUrl, decision.quality)
                    }
                },
                onError = { _, result ->
                    if (getActiveProfile(appContext()) != owner) return@listener
                    val url = currentUrl()
                    val id = url?.learnablePlaylistArtworkId()
                    if (url != null && url != originalUrl && id != null) {
                        clearCacheForKey(url, decision.quality, invalidateColors = false)
                        PlaylistThumbnailStore.clear(id)
                        onUrlChanged(originalUrl)
                        return@listener
                    }
                    if (retryMissingVideo && result.throwable.message?.contains("404") == true &&
                        url?.contains("i.ytimg.com/vi/") == true) {
                        url.getNextYouTubeFallback()?.let(onUrlChanged)
                    }
                },
            )
            .build()
    }

    internal fun painterArtworkRequest(
        requestedData: String?,
        cacheKey: String,
        decision: DownloadDecision,
        validUrl: String?,
        attemptedUrl: String?,
        decodeScope: PlayerArtworkDecodeScope?,
        isCurrentRequest: () -> Boolean,
        onFallback: (String) -> Unit,
    ): ImageRequest = ImageRequest.Builder(appContext())
            .data(requestedData)
            .diskCacheKey(cacheKey)
            .memoryCacheKey(cacheKey)
            .apply {
                if (decodeScope != null) {
                    extras[PlayerArtworkDecodeScope.extra] = decodeScope
                }
            }
            .listener(
                onSuccess = { _, result ->
                    if (!isCurrentRequest()) return@listener
                    if (result.dataSource != DataSource.MEMORY_CACHE) {
                        attemptedUrl?.let(PlaylistThumbnailStore::save)
                    }
                    if (validUrl != null && decision.useNetwork) {
                        cacheMetadataStore.save(validUrl, decision.quality)
                    }
                },
                onError = { _, result ->
                    if (!isCurrentRequest()) return@listener
                    val next = nextPainterArtwork(attemptedUrl, validUrl, result)
                    if (next != null) {
                        if (next == validUrl) {
                            clearCacheForKey(attemptedUrl, decision.quality, invalidateColors = false)
                            attemptedUrl?.learnablePlaylistArtworkId()?.let(PlaylistThumbnailStore::clear)
                        }
                        onFallback(next)
                    }
                }
            )
            .build()

    @Composable
    fun Thumbnail(
        thumbnailUrl: String?,
        contentDescription: String? = null,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier.clip(thumbnailShape()).fillMaxSize(),
        shape: Shape? = thumbnailShape(),
        onArtworkDrawn: (() -> Unit)? = null,
    ) = ArtworkPresentation.Thumbnail(
        thumbnailUrl,
        contentDescription,
        contentScale,
        modifier,
        shape,
        onArtworkDrawn,
    )

    @Composable
    fun Painter(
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
    ): AsyncImagePainter = rememberPlayerArtworkPainter(
        thumbnailUrl,
        contentScale,
        placeholder,
        error,
        fallback,
        onLoading,
        onSuccess,
        onError,
        publishArtworkColors,
        onArtworkDrawn,
        playerArtworkMediaId,
        sharePlayerArtwork,
    )

    @Composable
    fun SubcomposeImage(
        thumbnailUrl: String?,
        contentDescription: String? = null,
        contentScale: ContentScale = ContentScale.Crop,
        modifier: Modifier = Modifier,
        @DrawableRes error: Int = R.drawable.ic_launcher_box,
        shape: Shape = RectangleShape,
    ) = ArtworkPresentation.SubcomposeImage(
        thumbnailUrl,
        contentDescription,
        contentScale,
        modifier,
        error,
        shape,
    )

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
    ) = ArtworkPresentation.AsyncImage(
        thumbnailUrl,
        contentDescription,
        contentScale,
        modifier,
        onLoading,
        onSuccess,
        onError,
        shape,
    )

    /** Uses a stable loading frame and a cache key for local image requests. */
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
    ) = ArtworkPresentation.LocalAsyncImage(
        model,
        contentDescription,
        contentScale,
        modifier,
        cacheKey,
        placeholder,
        fallback,
        fallbackDelayMs,
        shape,
        isResolvingModel,
        loadIdentity,
        crossfade,
        onSuccess,
    )

    /** Loads a borrowed Coil bitmap and optionally bounds decoding without replacing the displayed cover. */
    suspend fun loadBitmap(
        url: String?,
        allowHardware: Boolean = false,
        requestSize: Int? = null,
        qualityOverride: NetworkQuality? = null,
        cacheOnly: Boolean = false,
        cropToSquare: Boolean = false,
        cacheDecodedBitmap: Boolean = true,
        profile: String? = null,
    ): Bitmap? {
        require(requestSize == null || requestSize > 0)
        if (url.isNullOrBlank() || url == "null") {
            return null
        }

        val owner = profile ?: getActiveProfile(appContext())
        val defaultDecision = getDownloadDecision(url)
        val decision = qualityOverride?.let { quality ->
            defaultDecision.copy(
                quality = quality,
                original = false,
                useNetwork = defaultDecision.useNetwork || quality.ordinal > defaultDecision.quality.ordinal,
            )
        } ?: defaultDecision
        var currentUrl = url.thumbnail(decision.sourceSize)
        val fileRevision = if (isFileArtwork(url)) withContext(NzikDispatchers.DATA) {
            artworkFileRevision(url)
        } else ""
        var lastError: String? = null

        while (currentUrl != null) {
            if (getActiveProfile(appContext()) != owner) return null
            val data = artworkRequestData(currentUrl, owner) ?: return null
            val isLocalFile = isFileArtwork(currentUrl)

            val cacheKey = requestCacheKey(currentUrl, decision.quality, owner, data).withFileRevision(fileRevision)
            val requestBuilder = ImageRequest.Builder(appContext())
                .data(data)
                .diskCacheKey(cacheKey)
                .memoryCacheKey(cacheKey)
                .allowHardware(allowHardware)
                .networkCachePolicy(if (cacheOnly) CachePolicy.DISABLED else CachePolicy.ENABLED)
                .scale(if (cropToSquare) Scale.FILL else Scale.FIT)

            if (!cacheDecodedBitmap) {
                requestBuilder.memoryCachePolicy(CachePolicy.READ_ONLY).precision(Precision.INEXACT)
            }

            val boundedSize = requestSize ?: 1000.takeIf { isLocalFile || decision.original }
            if (boundedSize != null) {
                requestBuilder.size(boundedSize, boundedSize)
            }

            val request = requestBuilder.build()

            val result = LOADER.execute(request)
            if (getActiveProfile(appContext()) != owner) return null
            if (result.image != null) {
                val dataSource = (result as? SuccessResult)?.dataSource

                if (!cacheOnly && dataSource != null && dataSource != DataSource.MEMORY_CACHE) {
                    PlaylistThumbnailStore.save(currentUrl)
                }
                if (!cacheOnly && decision.useNetwork) {
                    cacheMetadataStore.save(url, decision.quality)
                }
                return result.image?.toBitmap() ?: run {
                    Timber.tag("ImageCacheFactory").w("Null bitmap for image result")
                    return null
                }
            }

            lastError = (result as? ErrorResult)?.throwable?.message ?: appTextResources().getString(R.string.image_error_unknown)

            // Un-swap fallback for loadBitmap
            val id = currentUrl.learnablePlaylistArtworkId()
            if (currentUrl != url && id != null) {

                if (!cacheOnly) {
                    clearCacheForKey(currentUrl, decision.quality, invalidateColors = false)
                    PlaylistThumbnailStore.clear(id)
                }
                currentUrl = url
                continue
            }

            if (lastError.contains("404") && currentUrl.contains("i.ytimg.com/vi/")) {
                val fallback = currentUrl.getNextYouTubeFallback()
                if (fallback != null) {

                    currentUrl = fallback
                    continue
                }
            }
            break
        }

        return null
    }

    suspend fun preloadImage(thumbnailUrl: String?, playerDisplayEdge: Int? = null) {
        val source = artworkColorSource(thumbnailUrl, getActiveProfile(appContext())) ?: return
        val fileRevision = if (isFileArtwork(source.uri)) withContext(NzikDispatchers.DATA) {
            artworkFileRevision(source.uri)
        } else ""
        val decision = getDownloadDecision(source.uri)
        val finalUrl = source.uri.thumbnail(decision.sourceSize)
        val decodeScope = playerDisplayEdge?.let { PlayerArtworkDecodeScope(source.profile, playerArtworkCacheEpoch.value) }

        suspend fun executeWithFallback(url: String) {
            if (getActiveProfile(appContext()) != source.profile || !isCurrentArtworkSource(source)) return
            val data = artworkRequestData(url, source.profile) ?: return
            val cacheKey = requestCacheKey(url, decision.quality, source.profile, data).withFileRevision(fileRevision)
            val request = ImageRequest.Builder(appContext())
                .data(data)
                .apply {
                    if (isFileArtwork(url) || decision.original) {
                        val edge = playerDisplayEdge ?: 1000
                        size(edge, edge)
                    }
                    if (playerDisplayEdge != null) {
                        scale(Scale.FILL)
                        precision(Precision.INEXACT)
                    }
                    if (decodeScope != null) extras[PlayerArtworkDecodeScope.extra] = decodeScope
                }
                .diskCacheKey(cacheKey)
                .memoryCacheKey(cacheKey)
                .build()

            val result = LOADER.execute(request)
            if (!isCurrentArtworkSource(source) || getActiveProfile(appContext()) != source.profile) return
            if (result is SuccessResult) {
                if (decision.useNetwork) {
                    cacheMetadataStore.save(source.uri, decision.quality)
                }
            } else if (result is ErrorResult) {
                val errorMsg = result.throwable.message ?: ""
                if (errorMsg.contains("404") && url.contains("i.ytimg.com/vi/")) {
                    val fallback = url.getNextYouTubeFallback()
                    if (fallback != null) {
                        executeWithFallback(fallback)
                    }
                }
            }
        }

        if (finalUrl != null) executeWithFallback(finalUrl)
    }

    fun getDiskCache(): DiskCache = DISK_CACHE

    fun clearImageCache() {
        try {
            clearImageCacheOrThrow()
        } catch (error: Exception) {
            Timber.tag("ImageCacheFactory").w("Unable to clear image cache (%s)", error.javaClass.simpleName)
        }
    }

    internal fun clearImageCacheOrThrow() = ProfileArtworkCache.clearAll(
        clearMemory = { LOADER.memoryCache?.clear() },
        clearDisk = { DISK_CACHE.clear() },
        resetPresentationCaches = {
            artworkCacheKeys.evictAll()
            cooldownMap.clear()
        },
        notifyArtworkInvalidated = {
            playerArtworkCacheEpoch.update { it + 1 }
            if (it) invalidateClearedArtwork() else SharedArtworkColors.invalidate()
        },
    )

    internal fun clearBoundProfileCache(
        context: Context,
        owner: ProfileStorageIdentity,
        expected: File,
        revision: Long,
        clearDisk: Boolean,
        metadataFiles: Set<String>,
        verify: () -> Boolean,
        removeOrphans: () -> Unit,
    ): Boolean = ProfileArtworkCache.clearBoundProfileCache(
        context, owner, expected, revision, clearDisk, metadataFiles, verify, removeOrphans,
        clearMemory = { LOADER.memoryCache?.clear() },
        resetPresentationCaches = {
            artworkCacheKeys.evictAll()
            cooldownMap.clear()
        },
        notifyArtworkInvalidated = {
            playerArtworkCacheEpoch.update { it + 1 }
            if (it) invalidateClearedArtwork() else SharedArtworkColors.invalidate()
        },
    )

    private fun invalidateClearedArtwork() {
        diskRevisions.clear()
        ArtworkRevisions.invalidate()
        storeVersion.update { it + 1 }
        SharedArtworkColors.invalidate()
    }

    fun getCacheSize(): Long = try { DISK_CACHE.size } catch (e: Exception) { 0L }
}

internal fun isFileArtwork(url: String?): Boolean =
    url != null && (url.startsWith("file:", ignoreCase = true) || File(url).isAbsolute)

internal fun String.withFileRevision(revision: String): String =
    if (revision.isEmpty()) this else "$this-$revision"

internal fun nextPainterArtwork(url: String?, source: String?, result: ErrorResult): String? {
    if (url == null) return null
    if (url != source && url.learnablePlaylistArtworkId() != null) return source
    return if (result.throwable.message.orEmpty().contains("404")) url.getNextYouTubeFallback() else null
}
