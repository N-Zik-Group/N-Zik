package app.n_zik.android.feature.player.components.lyrics.rendering

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.n_zik.android.feature.lyrics.options.LyricsBackground

@Composable
internal fun rememberLyricsScroll(text: String, onAutoScrollEnabledChange: (Boolean) -> Unit): LazyListState {
    val lazyListState = rememberLazyListState()

    // Reset scroll position to top when lyrics content changes (mode switch / new song)
    LaunchedEffect(text) {
        lazyListState.scrollToItem(0)
    }

    val isDragged by lazyListState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isDragged) {
        if (isDragged) {
            onAutoScrollEnabledChange(false)
        }
    }
    return lazyListState
}

@Composable
internal fun LyricsColumn(
    lazyListState: LazyListState,
    modifierBG: Modifier,
    isDisplayed: Boolean,
    showlyricsthumbnail: Boolean,
    lyricsBackground: LyricsBackground,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        state = lazyListState,
        userScrollEnabled = true,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifierBG
            .fillMaxSize()
            .background(
                if (isDisplayed && !showlyricsthumbnail)
                    when (lyricsBackground) {
                        LyricsBackground.Black -> Color.Black.copy(0.6f)
                        LyricsBackground.White -> Color.White.copy(0.4f)
                        else -> Color.Transparent
                    }
                else Color.Transparent
            )
    ) {
        content()
    }
}
