package app.n_zik.android.components.glass.material

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.glassTint
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour

/** Adds a Glass contour without changing the card fill, content or shape. */
@Composable
fun Modifier.glassSettingsCardRim(shape: Shape): Modifier {
    val settings = rememberGlassSettings()
    if (!settings.usesGlassContour(GlassArea.SettingsCards)) return this
    return glassSettingsCardRim(settings, shape, glassTint(settings))
}

internal fun Modifier.glassSettingsCardRim(settings: GlassSettings, shape: Shape, tint: Color): Modifier {
    if (!settings.usesGlassContour(GlassArea.SettingsCards)) return this
    return glassEdgeRim(settings, shape, tint)
}
