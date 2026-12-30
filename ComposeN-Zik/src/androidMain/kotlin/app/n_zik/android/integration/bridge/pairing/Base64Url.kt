package app.n_zik.android.integration.bridge.pairing

import java.util.Base64

/** Bridge identifiers use URL-safe Base64 without padding (RFC 4648, section 5). */
internal object Base64Url {
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun encode(bytes: ByteArray): String = encoder.encodeToString(bytes)
}
