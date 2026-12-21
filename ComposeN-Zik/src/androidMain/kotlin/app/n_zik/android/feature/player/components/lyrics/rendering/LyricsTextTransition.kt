package app.n_zik.android.feature.player.components.lyrics.rendering

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.n_zik.android.design.theme.LaunchedAppearanceAnimationEffect

internal data class LyricsTextVariants<T>(
    val singleLine: T,
    val secondLine: T = singleLine,
) {
    fun select(showSecondLine: Boolean): T = if (showSecondLine) secondLine else singleLine
}

internal data class LyricsTextTransition<T>(
    val text: T,
    val opacity: State<Float>,
)

@Composable
internal fun <T : Any> rememberLyricsTextTransition(
    source: Any,
    original: T,
    prepared: T?,
): LyricsTextTransition<T> {
    val displayed = remember(source) { mutableStateOf(original) }
    val opacity = remember(source) { Animatable(1f) }

    LaunchedAppearanceAnimationEffect(displayed, prepared) {
        if (prepared != null && prepared != displayed.value) {
            opacity.animateTo(0.65f, tween(90))
            displayed.value = prepared
        }
        if (opacity.value != 1f) opacity.animateTo(1f, tween(160))
    }
    return LyricsTextTransition(displayed.value, opacity.asState())
}
