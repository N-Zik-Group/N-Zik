package app.n_zik.android.bridge.pairing

import kotlinx.serialization.Serializable

import app.n_zik.android.integration.bridge.pairing.PairingQrPayload

/** Body of `POST /nzik-pair/v1/offer` (contract §4.4). */
@Serializable
data class PairingOffer(
    val v: Int = PairingQrPayload.VERSION,
    val requestId: String,
    val code: String,
    val serverIps: List<String>,
    val serverPort: Int,
    val serverName: String,
)

/** Outcome of sending a pairing offer. */
sealed interface OfferResult {
    /** The PC answered `200`: it now calls `pairing/validate`. */
    data class Accepted(val ip: String) : OfferResult
    /** The PC answered `410`: its QR expired or was already used, a new scan is needed. */
    data object Expired : OfferResult
    /** Some candidate answered with another status, none accepted the offer. */
    data class Refused(val status: Int) : OfferResult
    /** No candidate could be reached. */
    data object Unreachable : OfferResult
}
