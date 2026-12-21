package app.n_zik.android.core.coil.request

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf

/** Only requests in this card participate, including the four tiles of a local cover. */
internal class ArtworkLoadingGroup {
    private val requests = mutableStateListOf<State<Boolean>>()
    val pending: Boolean get() = requests.any { it.value }

    @Composable
    fun Track(loading: State<Boolean>) {
        DisposableEffect(this, loading) {
            requests.add(loading)
            onDispose { requests.remove(loading) }
        }
    }
}

internal val LocalArtworkLoadingGroup = compositionLocalOf<ArtworkLoadingGroup?> { null }
