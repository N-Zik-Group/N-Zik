package app.n_zik.android.core.rescue.snapshot

import java.util.Base64

internal object ProfileStateArchiveTestFixtures {
    fun faceLine(id: String, bytes: ByteArray): String =
        "__face__$id\t${Base64.getEncoder().encodeToString(bytes)}"

    fun nameLine(id: String, name: String): String =
        "__name__$id\t$name"
}
