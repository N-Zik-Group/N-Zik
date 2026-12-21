package app.n_zik.android.integration.bridge.http

import app.n_zik.android.integration.bridge.pairing.AuthResult
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.integration.bridge.pairing.DeviceAuthenticator
import app.n_zik.android.bridge.ErrorResponse

private const val BEARER_PREFIX = "Bearer "

internal fun DeviceAuthenticator.authenticateBridgeHeader(authorizationHeader: String?): AuthOutcome {
    val token = authorizationHeader
        ?.takeIf { it.startsWith(BEARER_PREFIX) }
        ?.removePrefix(BEARER_PREFIX)
        ?.trim()
    if (token.isNullOrEmpty()) {
        return AuthOutcome.Failure(ErrorResponse(BridgeErrorCode.UNAUTHORIZED, "Missing or malformed Bearer token"))
    }
    return when (val result = authenticate(token)) {
        is AuthResult.Accepted -> AuthOutcome.Success(result.deviceId)
        AuthResult.Revoked -> AuthOutcome.Failure(ErrorResponse(BridgeErrorCode.DEVICE_REVOKED, "Unknown or revoked device"))
    }
}

internal sealed interface AuthOutcome {
    data class Success(val deviceId: String) : AuthOutcome
    data class Failure(val error: ErrorResponse) : AuthOutcome
}
