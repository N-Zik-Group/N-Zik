package app.n_zik.android.components.navigation.header

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.glass.toolbar.GlassToolbarIcon
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.tab.toolbar.EllipsisMenuComponent
import app.n_zik.android.components.tab.toolbar.RenderToolbarButtons
import app.n_zik.android.components.ui.icons.nativeControlIndication
import app.n_zik.android.components.ui.icons.reservedIconActionCanvas
import app.n_zik.android.components.ui.toolbar.ToolbarGlyph
import app.n_zik.android.components.ui.toolbar.toolbarInformation
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape

object TabToolBar {

    val TOOLBAR_ICON_SIZE = 32.dp
    val HORIZONTAL_PADDING = 12.dp
    val VERTICAL_PADDING = 4.dp

    internal fun inlineCapacity(contentWidth: Dp): Int =
        (contentWidth / (TOOLBAR_ICON_SIZE + 15.dp)).toInt().coerceAtLeast(1)

    @Composable
    fun Buttons(
        buttons: List<Button>,
        horizontalArrangement: Arrangement.Horizontal = Arrangement.SpaceEvenly,
        verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
        modifier: Modifier = Modifier,
    ) {
        BoxWithConstraints(modifier.fillMaxWidth().padding(HORIZONTAL_PADDING, VERTICAL_PADDING)) {
            val canDisplay = inlineCapacity(maxWidth)
            if (buttons.isEmpty()) {
                Spacer(Modifier.fillMaxWidth())
            } else {
                val clustered = buttons.size > canDisplay
                val visible = buttons.take(if (clustered) canDisplay - 1 else buttons.size)
                val ellipsis = EllipsisMenuComponent.init { buttons.drop(visible.size) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = horizontalArrangement,
                    verticalAlignment = verticalAlignment,
                ) {
                    visible.RenderToolbarButtons()
                    if (clustered) ellipsis.ToolBarButton()
                }
            }
        }
    }

    @Composable
    fun Buttons(
        vararg buttons: Button,
        horizontalArrangement: Arrangement.Horizontal = Arrangement.SpaceEvenly,
        verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
        modifier: Modifier = Modifier,
    ) = Buttons( listOf( *buttons ), horizontalArrangement, verticalAlignment, modifier )

    @Composable
    fun Icon(
        icon: Painter,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        enabled: Boolean = true,
        modifier: Modifier = Modifier,
        contentDescription: String? = null,
        stateSemantics: Modifier = Modifier,
        onClick: () -> Unit = {}
    ) {
        if (GlassToolbarIcon(icon, tint, size, enabled, modifier, onClick, contentDescription = contentDescription, stateSemantics = stateSemantics)) return
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = stateSemantics.minimumInteractiveComponentSize().reservedIconActionCanvas(
                shape = uiRoundnessShape(), interactionSource = interactionSource,
                indication = glassGlobalIndication(nativeControlIndication()),
                enabled = enabled, onClick = onClick, role = Role.Button,
                onLongClick = toolbarInformation(contentDescription), onLongClickLabel = contentDescription),
            contentAlignment = Alignment.Center,
        ) {
            ToolbarGlyph(
                painter = icon,
                contentDescription = contentDescription,
                modifier = modifier.size(size).padding(horizontal = 4.dp),
                tint = if (enabled) tint else tint.copy(alpha = 0.5f),
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Icon(
        icon: Painter,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        enabled: Boolean = true,
        modifier: Modifier = Modifier,
        onClick: () -> Unit = {},
        onLongClick: () -> Unit,
        contentDescription: String? = null,
        stateSemantics: Modifier = Modifier,
        onLongClickLabel: String? = null,
    ) {
        if (GlassToolbarIcon(icon, tint, size, enabled, modifier, onClick, onLongClick,
                contentDescription = contentDescription, modifierOnContainer = true, stateSemantics = stateSemantics,
                onLongClickLabel = onLongClickLabel)) return
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = stateSemantics.then(modifier)
                .minimumInteractiveComponentSize()
                .reservedIconActionCanvas(
                    shape = uiRoundnessShape(),
                    interactionSource = interactionSource,
                    indication = glassGlobalIndication(nativeControlIndication()),
                    enabled = enabled,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel ?: contentDescription,
                    role = Role.Button,
                ),
            contentAlignment = Alignment.Center
        ) {
            ToolbarGlyph(
                painter = icon,
                contentDescription = contentDescription,
                modifier = Modifier
                    .then(Modifier.testTag("toolbar.native.glyph"))
                    .size(size)
                    .padding(horizontal = 4.dp),
                tint = if (enabled) tint else tint.copy(alpha = 0.5f)
            )
        }
    }

    @Composable
    fun Icon(
        @DrawableRes iconId: Int,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        enabled: Boolean = true,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        if (GlassToolbarIcon(painterResource(iconId), tint, size, enabled, modifier, onClick, glyphKey = iconId)) return
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier.minimumInteractiveComponentSize().reservedIconActionCanvas(
                shape = uiRoundnessShape(), interactionSource = interactionSource,
                indication = glassGlobalIndication(nativeControlIndication()),
                enabled = enabled, onClick = onClick, role = Role.Button),
            contentAlignment = Alignment.Center,
        ) {
            ToolbarGlyph(
                painter = painterResource( iconId ),
                glyphKey = iconId,
                tint = if (enabled) tint else tint.copy(alpha = 0.5f),
                contentDescription = null,
                modifier = modifier
                    .size(size)
                    .padding(horizontal = 4.dp)
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Icon(
        @DrawableRes iconId: Int,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        onShortClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        if (GlassToolbarIcon(painterResource(iconId), tint, size, enabled, modifier, onShortClick, onLongClick, modifierOnContainer = true, glyphKey = iconId)) return
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .reservedIconActionCanvas(
                    shape = uiRoundnessShape(),
                    interactionSource = interactionSource,
                    indication = glassGlobalIndication(nativeControlIndication()),
                    enabled = enabled,
                    onClick = onShortClick,
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            ToolbarGlyph(
                painter = painterResource(iconId),
                contentDescription = null,
                modifier = Modifier
                    .then(Modifier.testTag("toolbar.native.glyph"))
                    .size(size)
                    .padding(horizontal = 4.dp),
                tint = if (enabled) tint else tint.copy(alpha = 0.5f)
            )
        }
    }

    @Composable
    fun Toggleable(
        @DrawableRes onIconId: Int,
        @DrawableRes offIconId: Int,
        toggleCondition: Boolean,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Icon(
            iconId = if( toggleCondition ) onIconId else offIconId,
            tint = tint,
            size = size,
            modifier = modifier,
            onClick = onClick
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Toggleable(
        @DrawableRes onIconId: Int,
        @DrawableRes offIconId: Int,
        toggleCondition: Boolean,
        tint: Color = colorPalette().text,
        size: Dp = TOOLBAR_ICON_SIZE,
        modifier: Modifier = Modifier,
        onShortClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .reservedIconActionCanvas(
                    shape = uiRoundnessShape(),
                    interactionSource = interactionSource,
                    indication = glassGlobalIndication(nativeControlIndication()),
                    enabled = true,
                    onClick = onShortClick,
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            ToolbarGlyph(
                painter = painterResource(if (toggleCondition) onIconId else offIconId),
                glyphKey = if (toggleCondition) onIconId else offIconId,
                contentDescription = null,
                modifier = Modifier
                    .then(Modifier.testTag("toolbar.native.glyph"))
                    .size(size)
                    .padding(horizontal = 4.dp),
                tint = tint
            )
        }
    }

    @Composable
    fun Toggleable(
        @DrawableRes iconId: Int,
        tintOn: Color = colorPalette().text,
        tintOff: Color = colorPalette().textDisabled,
        toggleCondition: Boolean,
        enabled: Boolean,
        size: Dp = TOOLBAR_ICON_SIZE,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Icon(
            iconId = iconId,
            tint = if( toggleCondition ) tintOn else tintOff,
            size = size,
            enabled = enabled,
            modifier = modifier,
            onClick = onClick
        )
    }

    @ExperimentalFoundationApi
    @Composable
    fun Toggleable(
        @DrawableRes iconId: Int,
        tintOn: Color = colorPalette().text,
        tintOff: Color = colorPalette().textDisabled,
        toggleCondition: Boolean,
        enabled: Boolean,
        size: Dp = TOOLBAR_ICON_SIZE,
        modifier: Modifier = Modifier,
        onShortClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .reservedIconActionCanvas(
                    shape = uiRoundnessShape(),
                    interactionSource = interactionSource,
                    indication = glassGlobalIndication(nativeControlIndication()),
                    enabled = enabled,
                    onClick = onShortClick,
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            ToolbarGlyph(
                painter = painterResource(iconId),
                contentDescription = null,
                modifier = Modifier
                    .then(Modifier.testTag("toolbar.native.glyph"))
                    .size(size)
                    .padding(horizontal = 4.dp),
                tint = if (enabled) (if (toggleCondition) tintOn else tintOff) else colorPalette().textDisabled
            )
        }
    }
}





