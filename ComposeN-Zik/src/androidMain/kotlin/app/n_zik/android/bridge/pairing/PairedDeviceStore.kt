package app.n_zik.android.bridge.pairing

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** A PC paired with this phone. Only the SHA-256 of its token is ever kept. */
@Serializable
data class PairedDevice(
    val deviceId: String,
    val deviceName: String,
    val tokenSha256: String,
    val pairedAtMs: Long,
)

/** Credential returned once, at pairing time (contract §4.5); the token is never stored. */
class IssuedDevice(val deviceId: String, val deviceToken: String) {
    override fun toString(): String = "IssuedDevice(deviceId=$deviceId)"
}

/** Paired devices of contract §2 / §4.7. */
interface PairedDeviceStore {
    val devices: StateFlow<List<PairedDevice>>

    /** Registers a new device and returns its credential (new `deviceId` and `deviceToken`). */
    fun issue(deviceName: String): IssuedDevice

    /** `deviceId` of the device owning [deviceToken], `null` when unknown or revoked. */
    fun authenticate(deviceToken: String): String?

    /** Forgets the device; `true` when it existed. Other devices are untouched. */
    fun revoke(deviceId: String): Boolean

    /** `true` while [deviceId] is still paired (its audio URLs stay valid, contract §4.7). */
    fun isPaired(deviceId: String): Boolean = devices.value.any { it.deviceId == deviceId }
}

/** Storage for the paired devices JSON document. */
interface PairedDeviceStorage {
    fun read(): String?
    fun write(json: String)
}
