package app.n_zik.android.feature.rewind.screen.slides

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Choose the design dimensions before applying the user's text scaling. */
internal enum class RewindSlideSize {
    Compact, Regular;

    fun value(compact: Int, regular: Int): Int = if (this == Compact) compact else regular
    fun dp(compact: Int, regular: Int): Dp = value(compact, regular).dp
    fun sp(compact: Int, regular: Int): TextUnit = value(compact, regular).sp

    companion object {
        fun forHeight(height: Dp): RewindSlideSize = if (height < 700.dp) Compact else Regular
    }
}
