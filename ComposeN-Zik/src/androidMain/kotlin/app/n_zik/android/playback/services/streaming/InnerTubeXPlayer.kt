package app.n_zik.android.playback.services.streaming

import java.io.IOException
import kotlin.time.Clock

import android.content.Context
import android.net.ConnectivityManager
import com.metrolist.innertubex.InnerTubeLogEvent
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParser
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.extraction.strategy.PlaybackClientCatalog
import com.metrolist.innertubex.extraction.strategy.PlaybackTransport as ClientTransport
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import com.metrolist.innertubex.models.PoTokenBinding
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrVideoStream
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString.Companion.decodeBase64
import timber.log.Timber

import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSource
import app.n_zik.android.playback.services.sabr.SabrStreamAttempt
import app.n_zik.android.playback.services.sabr.retrySabrStartup
import app.n_zik.android.playback.services.video.videoHeightLimit
import app.n_zik.android.playback.services.video.withVideoAttestation
import app.n_zik.android.core.security.potoken.PoTokenGenerator
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.responses.PlayerResponse
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.models.renderers.Thumbnails

/** The sole stream extraction entry point for N-Zik. */
object InnerTubeXPlayer {
    private const val TAG = "InnerTubeXPlayer"
    private const val DEFAULT_STREAM_TTL_SECONDS = 5 * 60

    @Volatile
    private var applicationContext: Context? = null

    @Volatile
    private var currentBundle: ExtractionBundle? = null

    private val bundleMutex = Mutex()

    @Synchronized
    fun initialize(context: Context) {
        if (applicationContext == null) applicationContext = context.applicationContext
    }

    suspend fun prewarm() = bundle().extractor.prewarm()

    /** Resolves video independently of the current audio source. */
    internal suspend fun extractPlayerVideo(videoId: String, isExplicit: Boolean, maxHeight: Int): ExtractedStream? {
        val transport = Innertube.extractionTransport()
        val shared = bundle()
        if (transport.generation != shared.transportGeneration) throw PlaybackTransportSessionChangedException()
        val guest = transport.innerTube.createIsolatedSession(includeAccount = false)
        return try {
            val store = RemotePlayerConfigStore(transport.httpClient, configRepository, logger)
            InnerTubeExtractor(
                configParser = YtConfigParserImpl(transport.httpClient, guest, store, logger).withEmbeddedConfigFallback(),
                cipherService = shared.cipherService,
                innerTube = guest,
                tokenProvider = tokenProvider,
                logger = logger,
            ).extract(
                videoId = videoId,
                hints = ContentHints(
                    isExplicit = isExplicit,
                    wantVideo = true,
                    maxVideoHeight = videoHeightLimit(maxHeight),
                ).withStreamCapabilities(allowHls = false, allowSabr = true, allowBoundedRange = false),
            )
        } finally {
            guest.close()
        }
    }

    /** Resolves audio for the transport capabilities of the caller. */
    internal suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: InnerTubeXAudioQuality = InnerTubeXAudioQuality.AUTO,
        connectivityManager: ConnectivityManager,
        contentHints: ContentHints = ContentHints(),
        allowBoundedRange: Boolean = true,
        allowHls: Boolean = false,
        allowSabr: Boolean = false,
        forStoredMetadata: Boolean = false,
        excludedDownloadClients: Set<String> = emptySet(),
    ): Result<PlaybackData> =
        try {
            Timber.tag(TAG).d("playerResponseForPlayback: starting for videoId=$videoId, audioQuality=$audioQuality")
            val hints =
                contentHints.copy(
                    isUploaded =
                        contentHints.isUploaded == true ||
                            playlistId == "MLPT" ||
                            playlistId?.contains("MLPT") == true,
                ).withStreamCapabilities(
                    allowHls = allowHls,
                    allowSabr = allowSabr,
                    allowBoundedRange = allowBoundedRange,
                )
            val excludedClients = (if (forStoredMetadata) emptySet() else getFailedClientNames(videoId)) + excludedDownloadClients
            excludedClients.also {
                if (it.isNotEmpty()) {
                    Timber.tag(TAG).d("playerResponseForPlayback: excluding failed clients for $videoId: $it")
                }
            }
            Timber.tag(TAG).d("playerResponseForPlayback: calling InnerTubeX extractor for $videoId")
            val stream =
                requireNotNull(
                    bundle().extractorFor(forStoredMetadata).extract(
                        videoId = videoId,
                        hints = hints,
                        excludedClients = excludedClients,
                        audioQuality = audioQuality,
                        clientPlaybackNonce = generateClientPlaybackNonce(),
                    ),
                ) { "InnerTubeX returned no playable stream" }
            val transport = classifyPlaybackTransport(stream)
            if (transport == PlaybackTransport.Hls && !allowHls ||
                transport is PlaybackTransport.Sabr && !allowSabr
            ) throw IOException("The caller cannot read this audio transport")
            Timber.tag(TAG).d("playerResponseForPlayback: success for $videoId (client=${stream.clientName})")
            Result.success(stream.toPlaybackData(transport))
        } catch (error: CancellationException) {
            Timber.tag(TAG).d("playerResponseForPlayback: cancelled for $videoId")
            throw error
        } catch (error: StreamResolveException) {
            Timber.tag(TAG).w("Player resolution failed for %s (reason=%s)", videoId, error.reason)
            val cause = error.cause
            Result.failure(
                if (error.reason == StreamResolveException.Reason.NETWORK && cause != null) {
                    cause
                } else {
                    error
                },
            )
        } catch (error: Exception) {
            Timber.tag(TAG).w("Player resolution failed for %s (%s)", videoId, error.javaClass.simpleName)
            Result.failure(error)
        }

    suspend fun refreshAfterStreamRejection(): Boolean {
        val changed = bundle().cipherService.refreshAfterStreamRejection()
        if (changed) clearAllFailures()
        return changed
    }

    /** Uses on-demand attestation only for the bootstrap's supported client and visitor context. */
    @OptIn(ExperimentalSabrApi::class)
    internal fun sabrAttempt(
        httpClient: HttpClient,
        bootstrap: SabrBootstrap,
        validateSession: () -> Unit,
        video: Boolean = false,
    ): SabrStreamAttempt {
        val owner = capturePlaybackTransportSession()
        fun checkOwner() {
            validateSession()
            if (owner != capturePlaybackTransportSession()) throw PlaybackTransportSessionChangedException()
        }
        val visitor = bootstrap.tokenVisitorData?.takeIf(String::isNotBlank)
        var issuedToken = bootstrap.poToken
        val binding = sabrAttestationBinding(bootstrap)
        val supplier: (suspend () -> ByteArray?)? = if (visitor != null && binding != null) {
            {
                checkOwner()
                val token = tokenProvider.getPoToken(bootstrap.videoId, visitor, owner.account.cookie.takeUnless { video })
                checkOwner()
                val matching = token?.takeIf { it.visitorData == visitor }
                val encoded = when (binding) {
                    PoTokenBinding.VIDEO_ID -> matching?.streamingDataToken
                    PoTokenBinding.VISITOR_DATA -> matching?.playerRequestToken
                }
                encoded?.decodeBase64()?.toByteArray()?.also { issuedToken = it.copyOf() }
            }
        } else null
        return SabrStreamAttempt(
            bootstrap,
            chunksAt = { startMs ->
                flow {
                    checkOwner()
                    val chunks = if (video) {
                        val prepared = bootstrap.withVideoAttestation(supplier)
                        checkOwner()
                        SabrVideoStream(httpClient, prepared, initialPlayerTimeMs = startMs)
                            .chunks().onEach { checkOwner() }
                    } else {
                        SabrAudioStream(
                            httpClient, bootstrap, initialPlayerTimeMs = startMs, tokenSupplier = supplier,
                        ).chunks()
                    }
                    emitAll(chunks.retrySabrStartup(::checkOwner))
                }.catch { failure ->
                    if (failure !is Exception || SabrPlaybackDataSource.producerFailure(failure) !is SabrAttestationRejectedException) {
                        throw failure
                    }
                    val rejectedToken = issuedToken?.copyOf()
                    val refresh: (suspend () -> Unit)? = if (visitor != null && rejectedToken != null) {
                        { poTokenGenerator.invalidateAttestation(owner, bootstrap.videoId, visitor, rejectedToken, ::checkOwner) }
                    } else null
                    throw SabrAttestationRejectedException(refresh)
                }
            },
            isTokenless = { issuedToken?.isNotEmpty() != true },
        )
    }

    @OptIn(ExperimentalSabrApi::class)
    private fun sabrAttestationBinding(bootstrap: SabrBootstrap): PoTokenBinding? =
        PlaybackClientCatalog.manifests.firstNotNullOfOrNull { manifest ->
            val gvs = manifest.poTokens.gvs
            gvs.binding?.takeIf {
                ClientTransport.SABR in manifest.transports &&
                    manifest.client.clientId.toIntOrNull() == bootstrap.clientName &&
                    manifest.client.clientVersion == bootstrap.clientVersion &&
                    gvs.providers.any { it in tokenProvider.capabilities.providers }
            }
        }

    private suspend fun bundle(): ExtractionBundle {
        val transport = Innertube.extractionTransport()
        currentBundle?.takeIf { it.transportGeneration == transport.generation }?.let { return it }
        return bundleMutex.withLock {
            val latestTransport = Innertube.extractionTransport()
            currentBundle?.takeIf { it.transportGeneration == latestTransport.generation }?.let { return@withLock it }
            try {
                currentBundle?.cipherService?.dispose()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.log(
                    InnerTubeLogEvent(
                        level = InnerTubeLogLevel.WARN,
                        tag = TAG,
                        message = "old cipher disposal failed",
                        details = mapOf("exceptionType" to (error::class.simpleName ?: "unknown")),
                    ),
                )
            }

            val remoteStore = RemotePlayerConfigStore(latestTransport.httpClient, configRepository, logger)
            val cipherService = YouTubeCipherService(latestTransport.httpClient, remoteStore, logger)
            ExtractionBundle(latestTransport.generation, cipherService) {
                InnerTubeExtractor(
                    configParser =
                        YtConfigParserImpl(
                            latestTransport.httpClient,
                            latestTransport.innerTube,
                            remoteStore,
                            logger,
                        ).withEmbeddedConfigFallback(),
                    cipherService = cipherService,
                    innerTube = latestTransport.innerTube,
                    tokenProvider = tokenProvider,
                    logger = logger,
                )
            }.also { currentBundle = it }
        }
    }

    private val configRepository: PlayerConfigRepository by lazy {
        AndroidPlayerConfigRepository(requireNotNull(applicationContext) { "InnerTubeXPlayer is not initialized" })
    }

    private val poTokenGenerator: PoTokenGenerator by lazy {
        PoTokenGenerator()
    }

    private val tokenProvider =
        object : TokenProvider {
            override val capabilities =
                TokenProviderCapabilities(
                    providers = setOf(PoTokenProviderKind.WEB_BOTGUARD),
                    usesWebView = true,
                )

            override suspend fun getPoToken(
                videoId: String,
                visitorData: String,
                cookie: String?,
            ): PoTokenResult? {
                val owner = capturePlaybackTransportSession()
                if (cookie != null && owner.account.cookie != cookie) return null
                val token = poTokenGenerator.getWebClientPoToken(videoId, visitorData, owner, validateOwner = {
                    if (owner != capturePlaybackTransportSession()) throw PlaybackTransportSessionChangedException()
                })
                return token?.let {
                    PoTokenResult(
                        playerRequestToken = it.playerRequestPoToken,
                        streamingDataToken = it.streamingDataPoToken,
                        visitorData = visitorData,
                    )
                }
            }

            override suspend fun close() {
                poTokenGenerator.close()
            }
        }

    private val logger =
        InnerTubeLogger { event ->
            val details = event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
            val message = event.message + details.takeUnless { event.details.isEmpty() }.orEmpty()
            when (event.level) {
                InnerTubeLogLevel.DEBUG -> Timber.tag(event.tag).d(message)
                InnerTubeLogLevel.INFO -> Timber.tag(event.tag).i(message)
                InnerTubeLogLevel.WARN -> Timber.tag(event.tag).w(message)
                InnerTubeLogLevel.ERROR -> Timber.tag(event.tag).e(message)
            }
        }

    internal class PlaybackData(
        val audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        val videoDetails: PlayerResponse.VideoDetails?,
        val playbackTracking: PlayerResponse.PlaybackTracking?,
        val format: PlayerResponse.StreamingData.Format,
        val streamUrl: String,
        val streamExpiresInSeconds: Int,
        val streamClient: String,
        val streamHeaders: Map<String, String>,
        val requireBoundedRange: Boolean,
        val rangeChunkSizeBytes: Long,
        val useRangeChunks: Boolean,
        val clientPlaybackNonce: String = "",
        val transport: PlaybackTransport = PlaybackTransport.Progressive,
    )

    internal class ExtractionBundle(
        val transportGeneration: Long,
        val cipherService: YouTubeCipherService,
        createExtractor: () -> InnerTubeExtractor,
    ) {
        val extractor = createExtractor()
        private val metadataExtractor by lazy(createExtractor)

        /** Uses a separate client director so background probes cannot train playback's client health. */
        fun extractorFor(forStoredMetadata: Boolean): InnerTubeExtractor =
            if (forStoredMetadata) metadataExtractor else extractor
    }

    private class AndroidPlayerConfigRepository(context: Context) : PlayerConfigRepository {
        private val preferences = context.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)

        override val enabled: Boolean = true
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = preferences.getString("json", "").orEmpty()
            set(value) = preferences.edit().putString("json", value).apply()
        override var cachedAtMs: Long
            get() = preferences.getLong("cached_at_ms", 0L)
            set(value) = preferences.edit().putLong("cached_at_ms", value).apply()
        override var cachedSourceUrl: String
            get() = preferences.getString("source_url", "").orEmpty()
            set(value) = preferences.edit().putString("source_url", value).apply()
        override var cachedEtag: String
            get() = preferences.getString("etag", "").orEmpty()
            set(value) = preferences.edit().putString("etag", value).apply()

        private companion object {
            const val PLAYER_CONFIG_URL =
                "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
        }
    }

    private fun ExtractedStream.toPlaybackData(transport: PlaybackTransport): PlaybackData {
        val metadata = mediaMetadata
        val tracking = playbackTracking
        val fullMimeType =
            if (codecs.isNullOrBlank()) {
                mimeType.orEmpty()
            } else {
                "${mimeType.orEmpty()}; codecs=\"$codecs\""
            }
        return PlaybackData(
            audioConfig =
                if (loudnessDb != null || perceptualLoudnessDb != null) {
                    PlayerResponse.PlayerConfig.AudioConfig(loudnessDb?.toFloat(), perceptualLoudnessDb?.toFloat())
                } else {
                    null
                },
            videoDetails =
                metadata?.let {
                    PlayerResponse.VideoDetails(
                        videoId = videoId,
                        title = it.title,
                        author = it.author,
                        channelId = it.channelId.orEmpty(),
                        authorAvatar = null,
                        authorSubCount = null,
                        lengthSeconds = it.durationSeconds?.toString().orEmpty(),
                        musicVideoType = it.musicVideoType,
                        viewCount = it.viewCount,
                        thumbnail =
                            Thumbnails(
                                it.thumbnails.map { thumbnail ->
                                    Thumbnail(thumbnail.url, thumbnail.width, thumbnail.height)
                                },
                            ),
                        description = null,
                    )
                },
            playbackTracking =
                tracking?.let {
                    PlayerResponse.PlaybackTracking(
                        videostatsPlaybackUrl =
                            it.playbackUrl?.let(PlayerResponse.PlaybackTracking::VideostatsPlaybackUrl),
                        videostatsWatchtimeUrl =
                            it.watchtimeUrl?.let(PlayerResponse.PlaybackTracking::VideostatsWatchtimeUrl),
                        atrUrl = null,
                    )
                },
            format =
                PlayerResponse.StreamingData.Format(
                    itag = itag,
                    url = audioUrl,
                    mimeType = fullMimeType,
                    bitrate = bitrate ?: 0,
                    width = null,
                    height = null,
                    contentLength = contentLengthBytes,
                    quality = "",
                    fps = null,
                    qualityLabel = null,
                    averageBitrate = bitrate,
                    audioQuality = null,
                    approxDurationMs = metadata?.durationSeconds?.times(1000)?.toString(),
                    audioSampleRate = sampleRate,
                    audioChannels = null,
                    loudnessDb = loudnessDb,
                    lastModified = null,
                    signatureCipher = null,
                    cipher = null,
                ),
            streamUrl = audioUrl,
            streamExpiresInSeconds =
                expiresAt
                    ?.let { ((it.toEpochMilliseconds() - Clock.System.now().toEpochMilliseconds()) / 1000L).toInt() }
                    ?.coerceAtLeast(1)
                    ?: DEFAULT_STREAM_TTL_SECONDS,
            streamClient = clientName,
            streamHeaders = headers,
            requireBoundedRange = this.requireBoundedRange,
            rangeChunkSizeBytes = this.rangeChunkSizeBytes,
            useRangeChunks = this.useRangeChunks,
            clientPlaybackNonce = tracking?.clientPlaybackNonce ?: "",
            transport = transport,
        )
    }
}

/** Retries failed watch-page configuration via the anonymous embedded endpoint. */
internal fun YtConfigParser.withEmbeddedConfigFallback(): YtConfigParser =
    object : YtConfigParser by this {
        override suspend fun fetchConfig(
            videoId: String,
            useLoginCookies: Boolean,
        ) =
            try {
                this@withEmbeddedConfigFallback.fetchConfig(videoId, useLoginCookies)
            } catch (_: IllegalStateException) {
                this@withEmbeddedConfigFallback.fetchEmbeddedConfig(videoId, useLoginCookies = false)
            }
    }
