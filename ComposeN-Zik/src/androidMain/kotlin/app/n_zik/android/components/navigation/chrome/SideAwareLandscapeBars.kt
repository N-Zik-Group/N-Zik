package app.n_zik.android.components.navigation.chrome

import androidx.compose.runtime.Composable
import app.n_zik.android.components.navigation.rail.sideNavigationOwnsHeader
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.utils.ui.LandscapeBarsToggleButton
import app.n_zik.android.utils.ui.landscapeBarsToggleButton

/** A side rail remains visible in landscape, so it never needs a reveal control. */
@Composable
internal fun sideAwareLandscapeBarsToggleButton(): LandscapeBarsToggleButton? =
    if (sideNavigationOwnsHeader(NavigationBarPosition.current())) null else landscapeBarsToggleButton()
