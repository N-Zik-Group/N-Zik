package app.n_zik.android.design.dialog.common.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.LocalDialogInput
import app.n_zik.android.design.dialog.common.presence.LocalDialogPresentation
import app.n_zik.android.design.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.design.glass.dialog.GlassDialogButtonFeedback
import app.n_zik.android.design.glass.dialog.dialogButtonForegroundSurface
import app.n_zik.android.design.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.paletteDarkness

enum class DialogButtonPlacement { Auto, Start, Center, End }

private val pillHorizontalPadding = 16.dp
private val pillIconSize = 16.dp
private val pillIconGap = 6.dp

@Composable
internal fun Modifier.dialogResetAction(@StringRes setting: Int): Modifier {
    val settingName = stringResource(setting)
    val reset = stringResource(R.string.accessibility_reset)
    return semantics {
        role = Role.Button
        contentDescription = settingName
        onClick(label = reset, action = null)
    }
}

/** Pill appearance and callback, with placement independent of its colors and localized label. */
data class DialogButton(
    val text: String,
    val onClick: () -> Unit,
    val primary: Boolean = false,
    val danger: Boolean = false,
    val enabled: Boolean = true,
    val icon: Int? = null,
    val textColor: Color? = null,
    val placement: DialogButtonPlacement = DialogButtonPlacement.Auto,
    val wrapLabel: Boolean = false,
    val modifier: Modifier = Modifier,
    val iconColor: Color? = null,
)

/** Shows full-width dialog actions with the same appearance as the fixed cancel button. */
@Composable
internal fun DialogActionList(title: String, onDismiss: () -> Unit, actions: List<DialogButton>) {
    DefaultDialog(
        onDismiss = onDismiss,
        title = title,
        footer = { ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_cancel), onDismiss, danger = true))) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { action -> ButtonRow(listOf(action)) }
        }
    }
}

/** Each row shares its width equally; the final row preserves semantic action order. */
@Composable
fun ButtonRow(
    buttons: List<DialogButton>,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
) {
    val placements = buttonPlacements(buttons)
    val anchored = buttons.size > 1 && placements.any {
        it == DialogButtonPlacement.Center || it == DialogButtonPlacement.End
    }
    val finalIndices = if (anchored) listOf(
        placements.indexOfLast { it == DialogButtonPlacement.Start },
        placements.indexOfLast { it == DialogButtonPlacement.Center },
        placements.indexOfLast { it == DialogButtonPlacement.End },
    ) else emptyList()
    val upperButtons = if (anchored) buttons.filterIndexed { index, _ -> index !in finalIndices } else buttons
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
    ) {
        val availableWidth = maxWidth
        val gap = ((availableWidth - 144.dp) / 2).coerceIn(0.dp, 8.dp)
        val labelAllowance = 36.dp * LocalDensity.current.fontScale
        val iconPillChrome = pillHorizontalPadding * 2 + pillIconSize + pillIconGap
        val comfortableIconPill = iconPillChrome + labelAllowance
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val bands = upperButtons.chunked(3) +
                if (anchored) listOf(finalIndices.mapNotNull { buttons.getOrNull(it) }) else emptyList()
            for (band in bands) {
                ResponsiveDialogButtonBand(band, availableWidth, gap, comfortableIconPill)
            }
        }
    }
}

private fun buttonPlacements(buttons: List<DialogButton>): List<DialogButtonPlacement> {
    val lastPrimary = buttons.indexOfLast { it.primary }
    return buttons.mapIndexed { index, button ->
        when {
            buttons.size == 1 -> DialogButtonPlacement.Center
            button.placement != DialogButtonPlacement.Auto -> button.placement
            button.primary && index == lastPrimary -> DialogButtonPlacement.End
            button.danger -> DialogButtonPlacement.Center
            else -> DialogButtonPlacement.Start
        }
    }
}

@Composable
private fun ResponsiveDialogButtonBand(
    band: List<DialogButton>,
    availableWidth: Dp,
    gap: Dp,
    comfortableIconPill: Dp,
) {
    val needsSpace = band.size > 1 && band.any { it.icon != null && it.text.isNotEmpty() } &&
        (availableWidth - gap * (band.size - 1)) / band.size < comfortableIconPill
    if (needsSpace) {
        val minimumTextPill = pillHorizontalPadding * 2 + 24.dp * LocalDensity.current.fontScale
        val columns = if (band.size > 2 && availableWidth >= minimumTextPill * 2 + gap) 2 else 1
        band.chunked(columns).forEach { row ->
            DialogButtonBand(row.map { button ->
                if (row.size > 1 && button.text.isNotEmpty()) button.copy(wrapLabel = true, icon = null)
                else button.copy(wrapLabel = true)
            }, gap)
        }
    } else {
        DialogButtonBand(band, gap)
    }
}

@Composable
private fun DialogButtonBand(buttons: List<DialogButton>, gap: Dp) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        buttons.forEach { button ->
            DialogPill(button, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DialogPill(button: DialogButton, modifier: Modifier) {
    val palette = colorPalette()
    val iconOnly = button.icon != null && button.text.isEmpty()
    val nativeFill = pillColor(button, palette)
    val settings = rememberGlassSettings()
    val glassPlate = dialogButtonForegroundSurface(settings, nativeFill)
    val plate = glassPlate ?: effectiveSurfaceColor(surfaceBackdropColor(), nativeFill)
    val darkness = if (glassPlate == null) paletteDarkness() else glassSurfaceDarkness(settings)
    val originalForeground = resolvedColor(button, palette)
    val label = if (button.enabled) glassPaneForeground(originalForeground, plate, TextContrast, darkness)
        else originalForeground
    val glyph = if (button.enabled) glassPaneForeground(originalForeground, plate, IconContrast, darkness, glyph = true)
        else originalForeground
    val style = (if (button.primary) typography().xs.semiBold else typography().xs.medium)
        .copy(color = label, textAlign = TextAlign.Center)
    GlassDialogButtonFeedback(button.enabled && dialogInputEnabled, uiRoundnessShape()) { feedback, source ->
        Row(
            modifier = pillModifier(button, palette, modifier.then(feedback), source),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DialogPillContent(button, iconOnly, glyph, style)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.DialogPillContent(button: DialogButton, iconOnly: Boolean, glyph: Color, style: TextStyle) {
    button.icon?.let { iconRes ->
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = button.iconColor ?: glyph,
            modifier = Modifier.size(pillIconSize),
        )
        if (!iconOnly) Spacer(Modifier.width(pillIconGap))
    }
    if (!iconOnly) {
        val labelModifier = Modifier.weight(1f)
        BasicText(
            text = button.text,
            maxLines = if (button.wrapLabel) Int.MAX_VALUE else 1,
            style = style,
            modifier = if (button.wrapLabel) labelModifier else labelModifier.basicMarquee(iterations = Int.MAX_VALUE),
        )
    }
}

/** The pill surface of every [DialogButton]: rounded clip, role fill, tap and padding. */
@Composable
private fun pillModifier(button: DialogButton, palette: ColorPalette, modifier: Modifier, source: MutableInteractionSource?): Modifier {
    val presentation = LocalDialogInput.current ?: LocalDialogPresentation.current
    val shape = uiRoundnessShape()
    return modifier
        .fillMaxWidth()
        .clip(shape)
        .glassDialogButtonBackground(
            pillColor(button, palette),
            shape = shape,
        )
        .then(button.modifier)
        .clickable(interactionSource = source, indication = if (source != null) null else LocalIndication.current,
            enabled = button.enabled && dialogInputEnabled, role = Role.Button) {
            if (presentation?.interactive != false) button.onClick()
        }
        .padding(horizontal = pillHorizontalPadding, vertical = 10.dp)
}

private fun pillColor(button: DialogButton, palette: ColorPalette): Color = when {
    !button.enabled -> palette.background2
    button.primary -> palette.accent
    button.danger -> palette.red
    else -> palette.background2
}

private fun resolvedColor(button: DialogButton, palette: ColorPalette): Color =
    button.textColor ?: when {
        !button.enabled -> palette.textDisabled
        button.primary -> palette.onAccent
        button.danger -> Color.White
        else -> palette.text
    }
