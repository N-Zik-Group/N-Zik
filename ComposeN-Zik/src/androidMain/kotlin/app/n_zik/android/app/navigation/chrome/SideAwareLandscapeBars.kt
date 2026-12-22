package app.n_zik.android.app.navigation.chrome

import androidx.compose.runtime.Composable
import app.n_zik.android.app.navigation.rail.sideNavigationOwnsHeader
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.layout.LandscapeBarsToggleButton
import app.n_zik.android.design.layout.landscapeBarsToggleButton

/** A side rail remains visible in landscape, so it never needs a reveal control. */
@Composable
internal fun sideAwareLandscapeBarsToggleButton(): LandscapeBarsToggleButton? =
    if (sideNavigationOwnsHeader(NavigationBarPosition.current())) null else landscapeBarsToggleButton()
