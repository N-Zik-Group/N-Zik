package app.n_zik.android.feature.player.screen.queue

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.queue.queueToolbarBottomInset
import app.n_zik.android.app.navigation.tabs.controls.Search
import androidx.compose.foundation.layout.BoxScope

@Composable
internal fun BoxScope.QueueSearchOverlay(search: Search) {
    // Search overlays the queue: opening the keyboard must not resize the list.
    // The toolbar overlaps the panel's bottom only while the keyboard is closed.
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(bottom = if (search.isVisible && !keyboardOpen) 60.dp + queueToolbarBottomInset() else 0.dp)
            .imePadding(),
    ) { search.SearchBar(this) }
}
