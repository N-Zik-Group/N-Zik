package app.n_zik.android.feature.settings.components.appearance.preview.rendering

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** A new capture session gets its own draw signal, even for the same artist. */
internal class PreviewArtistArtwork(private val expectedId: String) {
    private val drawn = MutableStateFlow(false)
    private var loaded = false

    fun loading() {
        loaded = false
        drawn.value = false
    }

    fun success() {
        loaded = true
    }

    fun presented() {
        drawn.value = loaded
    }

    fun matches(id: String) = id == expectedId

    suspend fun awaitDraw() {
        check(withTimeoutOrNull(10_000) { drawn.first { it } } == true) {
            "Preview artist artwork did not render"
        }
    }
}
