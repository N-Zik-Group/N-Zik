package app.n_zik.android.design.loading

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.material.indicators.GlassIndicatorSilhouette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette

/** App loader for cards and dialogs without the full-page navigation spacer. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InlineLoader(modifier: Modifier = Modifier, size: Dp = 100.dp) {
    val accent = colorPalette().accent
    GlassIndicatorSilhouette(
        rememberGlassSettings(), GlassArea.LoadingIndicators, accent, modifier,
    ) { glyph ->
        LargeLoaderGlyph(color = accent, modifier = glyph, size = size)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LargeLoaderGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 100.dp) {
    LoadingIndicator(color = color, modifier = modifier.size(size))
}

/** Uses the expressive glyph within the existing compact loading bounds. */
@Composable
internal fun InlineCircularLoader(
    modifier: Modifier = Modifier,
    color: Color = ProgressIndicatorDefaults.circularColor,
) {
    GlassIndicatorSilhouette(
        rememberGlassSettings(), GlassArea.LoadingIndicators, color, modifier,
    ) { glyph ->
        LargeLoaderGlyph(color = color, modifier = glyph, size = 40.dp)
    }
}

/** Centers the shared loading indicator and accounts for floating bottom navigation. */
@Composable
internal fun FullPageLoader(size: Dp = 100.dp, modifier: Modifier = Modifier.fillMaxWidth()) {
    val bottomPadding = if (NavigationBarPosition.BottomFloating.isCurrent()) Dimensions.bottomSpacer else 0.dp
    Box(modifier.padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
        InlineLoader(size = size)
    }
}
