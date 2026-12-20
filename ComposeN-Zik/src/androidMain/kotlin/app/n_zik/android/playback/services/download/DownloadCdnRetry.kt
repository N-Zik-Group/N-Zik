package app.n_zik.android.playback.services.download

import java.io.IOException

import app.n_zik.android.playback.services.engine.expiredUrlResponseCode
import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.engine.isRangeNotSatisfiableError
import app.n_zik.android.playback.services.sabr.MAX_PROACTIVE_SABR_ATTEMPTS
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.streaming.CachedStreamUrl
import app.n_zik.android.playback.services.streaming.PlaybackTransportSession
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException
import app.n_zik.android.playback.services.streaming.StreamNetworkScope
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession

/** Carries the local CDN response without the signed request or provider exception. */
internal class DownloadCdnRejection(val status: Int, val client: String) : IOException("Download CDN returned HTTP $status")

internal class DownloadSabrRefresh(
    failure: SabrBootstrapExpiredException,
    val refreshAttestation: (suspend () -> Unit)?,
) : IOException("SABR download requires a new bootstrap", failure)

private class DownloadRejectedRepresentationChanged : IOException("The renewed download format does not match the saved audio")

internal class DownloadCdnRetry(
    private val captureSession: () -> PlaybackTransportSession = ::capturePlaybackTransportSession,
) {
    private val session by lazy(captureSession)
    private val rejectedUrls = mutableSetOf<String>()
    private val rejectedClients = mutableSetOf<String>()
    private var resolutions = 0
    private var rejection: IOException? = null
    private var terminal: IOException? = null
    private var rangeRefreshed = false
    private var proactiveSabrAttempts = 0
    private var pendingSabrRefresh: DownloadSabrRefresh? = null

    fun validateSession() {
        if (session != captureSession()) throw PlaybackTransportSessionChangedException()
    }

    @Synchronized
    fun acceptsCached(stream: CachedStreamUrl): Boolean = stream.url !in rejectedUrls

    fun canReuse(stream: CachedStreamUrl, current: StreamNetworkScope): Boolean =
        current.network != null && stream.downloadScope == current && acceptsCached(stream)

    @Synchronized
    fun preferSabr(): Boolean = pendingSabrRefresh != null

    @Synchronized
    fun hasRemainingResolutions(): Boolean = resolutions < MAX_REJECTION_RESOLUTIONS

    @Synchronized
    fun onRestoredRangeDiscarded() {
        if (terminal is DownloadRepresentationMismatch) terminal = null
    }

    suspend fun beforeExtraction(checkOwner: () -> Unit): Set<String> {
        val refresh = synchronized(this) {
            rejection?.takeIf { resolutions >= MAX_REJECTION_RESOLUTIONS }?.let { throw it }
            pendingSabrRefresh.also { pendingSabrRefresh = null }
        }
        refresh?.refreshAttestation?.invoke()
        checkOwner()
        return synchronized(this) {
            rejection?.takeIf { resolutions >= MAX_REJECTION_RESOLUTIONS }?.let { throw it }
            resolutions++
            rejectedClients.toSet()
        }
    }

    /** Keeps proactive attempts separate from rejection recovery. */
    @Synchronized
    fun beforeSabrRenewal(checkOwner: () -> Unit): Set<String>? {
        checkOwner()
        if (proactiveSabrAttempts >= MAX_PROACTIVE_SABR_ATTEMPTS) return null
        proactiveSabrAttempts++
        return rejectedClients.toSet()
    }

    fun <T> open(
        checkOwner: () -> Unit,
        open: () -> T,
        currentStream: () -> CachedStreamUrl?,
        beforeRefresh: (CachedStreamUrl?, DownloadCdnRejection?) -> Unit,
    ): T {
        while (true) {
            checkOwner()
            synchronized(this) { terminal }?.let { throw it }
            try {
                return open()
            } catch (error: IOException) {
                if (error.isPlaybackCancellation() || error.isFatalCustomException()) throw error
                checkOwner()
                val stream = currentStream()
                val cdnError = stream?.takeUnless { error is DownloadRepresentationMismatch }?.let { cached ->
                    error.expiredUrlResponseCode()?.let { DownloadCdnRejection(it, cached.clientName) }
                }
                val failure = cdnError ?: error
                val retry = recordFailure(error, cdnError, stream)
                if (retry || cdnError != null) {
                    try {
                        beforeRefresh(stream, cdnError)
                    } catch (closeError: IOException) {
                        if (closeError.isPlaybackCancellation()) throw closeError
                        throw cdnError ?: closeError
                    }
                }
                if (!retry) throw synchronized(this) { terminal } ?: failure
            }
        }
    }

    @Synchronized
    private fun recordFailure(error: IOException, cdnError: DownloadCdnRejection?, stream: CachedStreamUrl?): Boolean {
        if (error is DownloadRepresentationMismatch) {
            terminal = if (rejection != null && !isRangeNotSatisfiableError(error)) DownloadRejectedRepresentationChanged() else error
            return false
        }
        when {
            error is DownloadSabrRefresh -> pendingSabrRefresh = error
            cdnError != null && stream != null -> {
                rejectedUrls.add(stream.url)
                if ((cdnError.status == 401 || cdnError.status == 403) && cdnError.client.isNotBlank()) {
                    rejectedClients.add(cdnError.client)
                }
            }
            stream != null && isRangeNotSatisfiableError(error) -> {
                if (rangeRefreshed) {
                    terminal = error
                    return false
                }
                rangeRefreshed = true
                rejectedUrls.add(stream.url)
            }
            else -> return false
        }
        rejection = cdnError ?: error
        if (resolutions < MAX_REJECTION_RESOLUTIONS) return true
        terminal = rejection
        return false
    }

    private companion object {
        const val MAX_REJECTION_RESOLUTIONS = 3
    }
}
