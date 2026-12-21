package app.n_zik.android.data.recommendations

import java.security.MessageDigest
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.utils.parseCookieString

/** Session identity stays in memory and never appears in diagnostics. */
internal data class HomeAccountIdentity(
    private val session: String?,
    val useLoginForBrowse: Boolean,
    private val channel: String?,
    private val authUser: String?,
) {
    // Only the channel identifier is hashed. Session credentials never enter shortcut storage.
    fun shortcutOwner(): String? {
        if (session.isNullOrBlank()) return if (channel.isNullOrBlank()) "guest" else null
        if (channel.isNullOrBlank()) return null
        return MessageDigest.getInstance("SHA-256").digest(channel.toByteArray()).toHexString()
    }

    override fun toString(): String = "HomeAccountIdentity(redacted)"
}

internal fun quickPicksAccountIdentity(
    cookie: String,
    useLoginForBrowse: Boolean,
    channel: String? = null,
    authUser: String? = null,
): HomeAccountIdentity {
    val cookies = parseCookieString(cookie)
    val session = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"] ?: cookies["__Secure-1PAPISID"]
    return HomeAccountIdentity(session, useLoginForBrowse, channel, authUser)
}

internal fun currentHomeAccountIdentity(): HomeAccountIdentity {
    val session = Innertube.youtubeSessionSnapshot()
    return quickPicksAccountIdentity(
        session.cookie.orEmpty(), Innertube.useLoginForBrowse, session.dataSyncId, session.authUser,
    )
}
