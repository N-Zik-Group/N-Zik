package app.n_zik.android.components.tab.toolbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.entries.menuToggleSemantics
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.toolbar.toolbarInformation
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape

interface MenuIcon: Icon {

    @get:Composable
    val menuIconTitle: String
    val menuLongClick: (() -> Unit)? get() = null
    @get:Composable
    val menuLongClickLabel: String? get() = null
    val menuToggleState: Boolean? get() = null
    @get:Composable
    val menuStateDescription: String? get() = null

    @Composable
    private fun SettingIcon() {
        val useOriginalColors = color == Color.Unspecified
        
        val iconColor = when {
            !isEnabled && !useOriginalColors -> colorPalette().textDisabled
            this is DynamicColor -> if (isFirstColor) colorPalette().accent else colorPalette().textDisabled
            useOriginalColors -> Color.Unspecified
            else -> colorPalette().accent
        }
        
        Box(
            modifier = Modifier
                .size(32.dp)
                .then(
                    if (!useOriginalColors) {
                        Modifier.iconBadgeBackground(
                            color = iconColor.copy(alpha = 0.1f),
                            shape = uiRoundnessShape()
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = icon,
                tint = iconColor,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }

    @Composable
    fun GridMenuItem() {
        val title = menuIconTitle
        GridMenu.Entry(
            text = title,
            icon = { SettingIcon() },
            modifier = modifier.then(controlStateSemantics()),
            iconHasOwnBackground = color != Color.Unspecified,
            enabled = isEnabled,
            onClick = ::onShortClick,
            onLongClick = menuLongClick ?: toolbarInformation(title),
            onLongClickLabel = menuLongClickLabel ?: title,
        )
    }

    @Composable
    fun ListMenuItem() {
        val title = menuIconTitle
        ListMenu.Entry(
            text = title,
            icon = { SettingIcon() },
            modifier = modifier.then(controlStateSemantics()),
            enabled = isEnabled,
            onClick = ::onShortClick,
            onLongClick = menuLongClick ?: toolbarInformation(title),
            onLongClickLabel = menuLongClickLabel ?: title,
        )
    }
}





@Composable
internal fun MenuIcon.controlStateSemantics(): Modifier {
    val toggle = Modifier.menuToggleSemantics(menuToggleState)
    val description = menuStateDescription ?: return toggle
    return toggle.semantics { stateDescription = description }
}
