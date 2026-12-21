package app.n_zik.android.integration.bridge.pairing

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.integration.bridge.server.BRIDGE_SERVER_TAG
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.bridge.BridgeJson
import app.n_zik.android.bridge.RateLimitedResponse
import app.n_zik.android.bridge.ValidateRequest
import app.n_zik.android.bridge.ValidateResponse
import app.n_zik.android.integration.bridge.server.respondError
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.bridge.pairing.PairedDeviceStore

private const val MAX_VALIDATE_BODY_BYTES = 4_096L

/** Contract §4.5, rules applied in order: rate-limit, body, code and requestId, issue. */
internal suspend fun ApplicationCall.handlePairingValidation(
    rateLimiter: PairingRateLimiter,
    pairingCodes: PairingCodeManager,
    deviceStore: PairedDeviceStore,
    serverName: String,
    onDevicePaired: (String) -> Unit,
) {
    val limit = rateLimiter.tryAcquire(request.origin.remoteAddress)
    if (limit is RateLimitResult.Limited) {
        respond(
            HttpStatusCode.TooManyRequests,
            RateLimitedResponse(BridgeErrorCode.RATE_LIMITED, "Too many pairing attempts", limit.retryAfterMs),
        )
        return
    }
    // Public route: never buffer an unbounded body
    val length = request.contentLength()
    if (length == null || length > MAX_VALIDATE_BODY_BYTES) {
        respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pairing request")
        return
    }
    val body = runCatching { BridgeJson.decodeFromString(ValidateRequest.serializer(), receiveText()) }.getOrNull()
    val deviceName = body?.deviceName?.trim()
    if (body == null || deviceName.isNullOrEmpty() || deviceName.length > BridgeContract.DEVICE_NAME_MAX_LENGTH) {
        respondError(HttpStatusCode.BadRequest, BridgeErrorCode.BAD_REQUEST, "Invalid pairing request")
        return
    }
    if (pairingCodes.validate(body.code, body.requestId) != CodeValidation.Accepted) {
        respondError(HttpStatusCode.Forbidden, BridgeErrorCode.PAIRING_REJECTED, "Invalid or expired pairing code")
        return
    }
    val issued = withContext(NzikDispatchers.DATA) { deviceStore.issue(deviceName) }
    val path = if (body.requestId == null) "manual" else "QR"
    Timber.tag(BRIDGE_SERVER_TAG).i("Device ${issued.deviceId} paired ($path)")
    onDevicePaired(deviceName)
    respond(
        ValidateResponse(
            deviceToken = issued.deviceToken,
            deviceId = issued.deviceId,
            serverName = serverName,
            // The port the request reached is the real bridge port (contract §4.5)
            serverPort = request.local.localPort,
        )
    )
}
