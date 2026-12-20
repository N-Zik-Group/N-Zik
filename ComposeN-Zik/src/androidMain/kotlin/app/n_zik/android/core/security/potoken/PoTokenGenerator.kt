package app.n_zik.android.core.security.potoken

import kotlin.io.encoding.Base64

import android.webkit.CookieManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber

import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.utils.coroutines.NzikDispatchers

class PoTokenGenerator {
    private val TAG = "PoTokenGenerator"

    private val webViewSupported by lazy { runCatching { CookieManager.getInstance() }.isSuccess }
    private var webViewBadImpl = false // whether the system has a bad WebView implementation

    private val webPoTokenGenLock = Mutex()
    private var webPoTokenSessionId: String? = null
    private var webPoTokenStreamingPot: String? = null
    private var webPoTokenGenerator: PoTokenWebView? = null
    private val attestation = PoTokenAttestation()

    suspend fun getWebClientPoToken(videoId: String, sessionId: String): PoTokenResult? =
        getWebClientPoToken(videoId, sessionId, owner = null)

    internal suspend fun getWebClientPoToken(
        videoId: String,
        sessionId: String,
        owner: Any?,
        validateOwner: () -> Unit = {},
    ): PoTokenResult? {
        Timber.tag(TAG).d("getWebClientPoToken called: videoId=$videoId")
        Timber.tag(TAG).d("WebView state: supported=$webViewSupported, badImpl=$webViewBadImpl")
        if (!webViewSupported || webViewBadImpl) {
            Timber.tag(TAG).d("WebView not available: supported=$webViewSupported, badImpl=$webViewBadImpl")
            return null
        }

        var generatorUsed: PoTokenWebView? = null
        return try {
            Timber.tag(TAG).d("Generating poToken (timeout=${POTOKEN_TIMEOUT_MS}ms)...")
            withTimeout(POTOKEN_TIMEOUT_MS) {
                getWebClientPoToken(videoId, sessionId, owner, validateOwner) { generatorUsed = it }
            }
        } catch (e: TimeoutCancellationException) {
            // The WebView's sandboxed process can be culled by the OS (storage pressure, low
            // memory, etc.) which leaves the PoToken WebView call hung indefinitely. Cap it so
            // playerResponseForPlayback can fall through to non-PoToken fallback clients (e.g.
            // ANDROID_VR) instead of blocking the entire playback path.
            Timber.tag(TAG).w("poToken generation timed out after ${POTOKEN_TIMEOUT_MS}ms; proceeding without PoToken")
            webPoTokenGenLock.withLock {
                if (generatorUsed != null && webPoTokenGenerator === generatorUsed) clearGenerator()
            }
            null
        } catch (e: Exception) {
            Timber.tag(TAG).w("poToken generation failed (%s)", e.javaClass.simpleName)
            when (e) {
                is BadWebViewException -> {
                    Timber.tag(TAG).w("Could not obtain poToken because WebView is broken")
                    webViewBadImpl = true
                    null
                }
                else -> throw e // includes PoTokenException
            }
        }
    }

    suspend fun close() {
        webPoTokenGenLock.withLock { clearGenerator() }
    }

    /** Retires the rejected app-owned attestation only while its account and token still match. */
    internal suspend fun invalidateAttestation(
        owner: Any,
        videoId: String,
        visitorData: String,
        rejectedToken: ByteArray,
        validateOwner: () -> Unit,
    ) = webPoTokenGenLock.withLock {
        validateOwner()
        if (visitorData == webPoTokenSessionId && attestation.matches(owner, videoId, rejectedToken)) {
            clearGenerator()
        }
    }

    private suspend fun clearGenerator() {
        val generator = webPoTokenGenerator
        webPoTokenGenerator = null
        webPoTokenStreamingPot = null
        webPoTokenSessionId = null
        attestation.reset()
        try {
            if (generator != null) withContext(NonCancellable + NzikDispatchers.UI) { generator.close() }
        } catch (e: Exception) {
            Timber.tag(TAG).w("Exception closing PoTokenWebView (%s)", e.javaClass.simpleName)
        }
    }

    private companion object {
        // Healthy cold-start (WebView spin-up + botguard JS + token gen) is ~2-5s in practice;
        // 8s leaves slack for a slow device without making the user wait too long before the
        // fallback chain (ANDROID_VR, etc.) takes over when the WebView hangs.
        const val POTOKEN_TIMEOUT_MS = 8_000L
    }

    /**
     * @param failedGenerator replaces a generator only if the failed instance still owns the cache.
     */
    private suspend fun getWebClientPoToken(
        videoId: String,
        sessionId: String,
        owner: Any?,
        validateOwner: () -> Unit,
        failedGenerator: PoTokenWebView? = null,
        onUse: (PoTokenWebView) -> Unit,
    ): PoTokenResult {
        Timber.tag(TAG).d("Web poToken requested: videoId=$videoId")

        val (poTokenGenerator, streamingPot, hasBeenRecreated) =
            webPoTokenGenLock.withLock {
                validateOwner()
                if (failedGenerator != null && webPoTokenGenerator !== failedGenerator) {
                    throw PoTokenException("PoToken generator ownership changed")
                }
                val shouldRecreate =
                    failedGenerator != null || webPoTokenGenerator == null || webPoTokenGenerator?.isExpired == true ||
                        webPoTokenGenerator?.isDead == true || webPoTokenSessionId != sessionId || attestation.owner != owner

                if (shouldRecreate) {
                    Timber.tag(TAG).d("Creating new PoTokenWebView")

                    clearGenerator()
                    val generator = PoTokenWebView.getNewPoTokenGenerator(appContext())
                    webPoTokenGenerator = generator
                    webPoTokenSessionId = sessionId
                    attestation.owner = owner

                    // The streaming poToken needs to be generated exactly once before generating
                    // any other (player) tokens.
                    try {
                        webPoTokenStreamingPot = generator.generatePoToken(sessionId)
                    } catch (e: Exception) {
                        Timber.tag(TAG).w("Failed to generate streaming poToken (%s)", e.javaClass.simpleName)
                        clearGenerator()
                        throw e
                    }
                }

                val generator = checkNotNull(webPoTokenGenerator).also(onUse)
                Triple(generator, checkNotNull(webPoTokenStreamingPot), shouldRecreate)
            }

        val playerPot = try {
            poTokenGenerator.generatePoToken(videoId)
        } catch (error: CancellationException) {
            throw error
        } catch (throwable: Throwable) {
            if (hasBeenRecreated) {
                // the poTokenGenerator has just been recreated (and possibly this is already the
                // second time we try), so there is likely nothing we can do
                throw throwable
            } else {
                // retry, this time recreating the [webPoTokenGenerator] from scratch;
                // this might happen for example if the app goes in the background and the WebView
                // content is lost
                Timber.tag(TAG).w("Failed to obtain poToken (%s), retrying", throwable.javaClass.simpleName)
                return getWebClientPoToken(videoId, sessionId, owner, validateOwner, poTokenGenerator, onUse)
            }
        }

        if (owner != null) webPoTokenGenLock.withLock {
            validateOwner()
            if (webPoTokenGenerator === poTokenGenerator) attestation.record(videoId, streamingPot, playerPot)
        }

        return PoTokenResult(
            playerRequestPoToken = streamingPot,
            streamingDataPoToken = playerPot,
        )
    }
}

/** Tracks the app-issued tokens still owned by the active generator. Access under its mutex. */
internal class PoTokenAttestation {
    var owner: Any? = null
    private val tokens = LinkedHashMap<String, Pair<String, String>>()

    fun record(videoId: String, sessionToken: String, videoToken: String) {
        tokens.remove(videoId)
        tokens[videoId] = sessionToken to videoToken
        if (tokens.size > 16) tokens.remove(tokens.keys.first())
    }

    fun matches(expectedOwner: Any, videoId: String, rejectedToken: ByteArray): Boolean {
        if (owner != expectedOwner) return false
        val issued = tokens[videoId] ?: return false
        val encoded = Base64.UrlSafe.encode(rejectedToken).trimEnd('=')
        return listOf(issued.first, issued.second).any {
            it.replace('+', '-').replace('/', '_').trimEnd('=') == encoded
        }
    }

    fun reset() {
        owner = null
        tokens.clear()
    }
}
