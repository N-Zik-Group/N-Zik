package app.n_zik.android.components.glass.actions

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.surfaceColor

/** Retains the native elevated theme film, as navigation and header glass do. */
@Composable
internal fun glassActionFilmColor(): Color = surfaceColor(colorPalette().background1)
