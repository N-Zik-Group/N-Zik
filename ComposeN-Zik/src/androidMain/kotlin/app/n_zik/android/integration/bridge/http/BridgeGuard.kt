package app.n_zik.android.integration.bridge.http

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.CallFailed
import io.ktor.server.request.path
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.integration.bridge.server.BRIDGE_SERVER_TAG
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.integration.bridge.server.respondError

internal fun createBridgeGuard(isStopping: () -> Boolean) =
    createApplicationPlugin("BridgeGuard") {
        // Contract §11.3 step 1: once stopping, every new request gets 503
        onCall { call ->
            if (isStopping()) {
                call.respondError(HttpStatusCode.ServiceUnavailable, BridgeErrorCode.SERVER_STOPPING, "Server is stopping")
            }
        }
        on(CallFailed) { call, cause ->
            if (cause is CancellationException) throw cause
            // The path only: an audio query string carries a signed token, never logged
            Timber.tag(BRIDGE_SERVER_TAG).e(cause, "Unhandled error on ${call.request.path()}")
            // A body already under way (audio stream) cannot turn into an error any more
            if (!call.response.isCommitted) {
                call.respondError(HttpStatusCode.InternalServerError, BridgeErrorCode.INTERNAL_ERROR, "Unexpected server error")
            }
        }
    }
