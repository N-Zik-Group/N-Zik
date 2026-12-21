package app.n_zik.android.feature.home.screen.grid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.menu.FilterMenu
import app.n_zik.android.design.menu.originLabelRes
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.home.screen.header.GlassHomeFilterChip
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun HomeCollectionOriginFilter(
    visible: Boolean,
    selected: () -> FilterBy,
    onSelected: (FilterBy) -> Unit,
    menuState: MenuState,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(200)) + expandVertically(animationSpec = tween(200)),
        exit = fadeOut(animationSpec = tween(200)) + shrinkVertically(animationSpec = tween(200))
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
                .fillMaxWidth()
        ) {
            GlassHomeFilterChip(
                label = {
                    Text(
                        text = stringResource(selected().originLabelRes)
                    )
                },
                selected = true,
                shape = uiRoundnessShape(),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colorPalette().background1,
                    labelColor = colorPalette().text,
                    selectedContainerColor = colorPalette().accent,
                    selectedLabelColor = colorPalette().onAccent,
                ),
                onClick = {
                    menuState.display {
                        FilterMenu(selected = selected()) { selected ->
                            onSelected(selected)
                            menuState.hide()
                        }
                    }
                }
            )
        }
    }
}
