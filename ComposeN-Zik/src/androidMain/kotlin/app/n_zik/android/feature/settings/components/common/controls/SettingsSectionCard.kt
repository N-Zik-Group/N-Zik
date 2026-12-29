package app.n_zik.android.feature.settings.components.common.controls

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.feedback.horizontalLayoutOutset
import app.n_zik.android.design.glass.controls.GlassControlOverflowColumn
import app.n_zik.android.design.glass.material.indicators.glassOverflowFade
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.menu.entries.menuPageInteraction
import app.n_zik.android.design.styling.color
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsResetScope
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.settingsTargetHighlightStrength

internal val LocalSettingsCardGroupTitle = staticCompositionLocalOf<Int?> { null }

/** Hidden cards collapse so their siblings slide without jumping. */
// Descriptions remain opt-in for collapsible headers; normal section cards retain their layout.
@Composable
fun SettingsSectionCard(
    title: String,
    icon: Int,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    visible: Boolean = true,
    expanded: Boolean? = null,
    onHeaderClick: (() -> Unit)? = null,
    headerModifier: Modifier = Modifier,
    headerAction: (@Composable () -> Unit)? = null,
    horizontalPadding: Dp = 16.dp,
    bottomSpacing: Dp = 16.dp,
    shimmerHeader: Boolean = false,
    @StringRes groupTitleRes: Int? = null,
    showDescription: Boolean = expanded != null,
) {

    val groupTitle = groupTitleRes ?: LocalSettingsCardGroupTitle.current
    val groupedContent: @Composable () -> Unit = {
        groupTitle?.let { CardCategoryLabel(stringResource(it)) }
        CompositionLocalProvider(LocalSettingsCardGroupTitle provides null, content = content)
    }
    val containerColor = settingsSectionColor(title)
    val resetScope = LocalSettingsResetScope.current
    val displayTitle = if (resetScope != null && title == stringResource(R.string.settings_reset))
        stringResource(R.string.settings_reset_scope, stringResource(resetScope)) else title
    if (resetScope != null && title == stringResource(R.string.settings_reset)) {
        if (visible) Column(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    val overflow = rememberGlassSettings().settingsControlsMayOverflow()
    val motionAllowed = isGlassMotionAllowed()
    val enter = sectionEnter(motionAllowed, overflow)
    val exit = sectionExit(motionAllowed, overflow)
    val chevronRotation = sectionChevronRotation(expanded, motionAllowed)
    GlassControlOverflowColumn {
        AnimatedVisibility(
            visible = visible,
            enter = enter,
            exit = exit,
        ) {
            Column(modifier = modifier.fillMaxWidth().menuPageInteraction(visible).then(
                if (overflow && motionAllowed) glassOverflowFade(SETTINGS_CARD_ENTER_MILLIS, SETTINGS_CARD_EXIT_MILLIS) else Modifier,
            )) {
                SettingsCardSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding),
                    shape = uiRoundnessShape(),
                    containerColor = containerColor,
                    backgroundColor = colorPalette().background0,
                    shadowColor = colorPalette().accent.copy(alpha = 0.2f),
                    shadowElevation = 4.dp
                ) {
                    SettingsCardContent {
                        SectionHeader(
                            icon = icon,
                            headerModifier = headerModifier,
                            onHeaderClick = onHeaderClick,
                            headerAction = headerAction,
                            chevronRotation = chevronRotation,
                            displayTitle = displayTitle,
                            description = description,
                            shimmerHeader = shimmerHeader,
                            showDescription = showDescription,
                            expanded = expanded,
                        )

                        if (expanded == null) groupedContent() else AnimatedVisibility(
                            visible = expanded,
                            enter = enter,
                            exit = exit,
                        ) {
                            Column(Modifier.menuPageInteraction(expanded).then(
                                if (overflow && motionAllowed) glassOverflowFade(SETTINGS_CARD_ENTER_MILLIS, SETTINGS_CARD_EXIT_MILLIS) else Modifier,
                            )) {
                                groupedContent()
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(bottomSpacing))
            }
        }
    }
}

@Composable
internal fun SettingsSectionHeaderIcon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val accent = colorPalette().accent
    val shape = uiRoundnessShape()
    val interaction = if (onClick == null) Modifier else Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick)
    Box(
        modifier = modifier.size(32.dp).iconBadgeBackground(accent.copy(alpha = 0.1f), shape).then(interaction),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription, Modifier.size(18.dp), tint = accent)
    }
}

/** Emphasizes [important] descriptions in red. */
@Composable
fun SettingsDescription(
    text: String,
    modifier: Modifier = Modifier,
    important: Boolean = false,
    textAlign: TextAlign? = null,
) {
    if (textAlign != null) {
        Text(
            text = text,
            style = if (important) typography().xxs.semiBold.color(colorPalette().red)
            else typography().xxs.secondary,
            textAlign = textAlign,
            modifier = modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
        )
    } else {
        BasicText(
            text = text,
            style = if (important) typography().xxs.semiBold.color(colorPalette().red)
            else typography().xxs.secondary,
            modifier = modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
        )
    }
}

/** Red semi-bold warning line. */
@Composable
fun ImportantSettingsDescription(
    text: String,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        style = typography().xxs.semiBold.color(colorPalette().red),
        modifier = modifier
            .padding(horizontal = 16.dp)
            .padding(vertical = 8.dp)
    )
}

/** Accent category label inside the card (the sheet's MenuSectionTitle pattern, compact 8dp vertical padding for the card layout). */
@Composable
internal fun CardCategoryLabel(label: String, modifier: Modifier = Modifier) {
    val outset = LocalSettingsCardRowOutset.current
    BasicText(
        text = label,
        style = typography().xxs.semiBold.copy(
            color = colorPalette().accent,
            textAlign = TextAlign.Start,
        ),
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(vertical = 8.dp, horizontal = settingsCardRowHorizontalPadding(outset) - outset),
    )
}

@Composable
internal fun SettingsCardSectionHeading(@StringRes title: Int) {
    SettingsCardSectionDivider()
    CardCategoryLabel(stringResource(title))
}

@Composable
internal fun SettingsCardSectionDivider() {
    HorizontalDivider(
        modifier = Modifier
            .settingsCardAlignedInset()
            .padding(top = 16.dp, bottom = 4.dp),
        color = colorPalette().textSecondary.copy(alpha = 0.2f),
    )
}

@Composable
private fun settingsSectionColor(title: String): Color {
    val context = LocalContext.current
    val highlighted = LocalSettingsTargets.current?.highlighted
    val highlightedCard = highlighted?.takeIf { it.startsWith("card.") }?.let { id ->
        SettingsCards.firstOrNull { settingsCardTargetId(context, it.tab, it.titleRes) == id }
    }
    val isHighlighted = highlightedCard != null && title == stringResource(highlightedCard.titleRes)
    val cardColor = surfaceColor(colorPalette().background1)
    val highlightStrength = if (LocalSettingsTargets.current != null) settingsTargetHighlightStrength(isHighlighted) else 0f
    return lerp(cardColor, colorPalette().accent, highlightStrength)
}

private fun sectionEnter(motionAllowed: Boolean, overflow: Boolean): EnterTransition = when {
    !motionAllowed -> EnterTransition.None
    overflow -> settingsCardOverflowEnter
    else -> settingsCardEnter
}

private fun sectionExit(motionAllowed: Boolean, overflow: Boolean): ExitTransition = when {
    !motionAllowed -> ExitTransition.None
    overflow -> settingsCardOverflowExit
    else -> settingsCardExit
}

@Composable
private fun sectionChevronRotation(expanded: Boolean?, motionAllowed: Boolean): State<Float> =
    animateFloatAsState(
        targetValue = if (expanded == true) 90f else 0f,
        animationSpec = tween(when {
            !motionAllowed -> 0
            expanded == true -> SETTINGS_CARD_ENTER_MILLIS
            else -> SETTINGS_CARD_EXIT_MILLIS
        }),
        label = "settingsSectionExpansion",
    )

@Composable
private fun SectionHeaderText(
    displayTitle: String,
    description: String?,
    shimmerHeader: Boolean,
    showDescription: Boolean,
    expanded: Boolean?,
) {
    if (shimmerHeader) {
        MeasuredMetadataPlaceholder(displayTitle, typography().xs.semiBold, maxLines = 2)
    } else BasicText(
        text = displayTitle,
        style = typography().xs.semiBold.copy(color = colorPalette().text),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (showDescription && !description.isNullOrEmpty()) {
        Spacer(Modifier.height(2.dp))
        if (shimmerHeader) {
            MeasuredMetadataPlaceholder(description, typography().xxs.secondary, maxLines = 2)
        } else BasicText(
            text = description,
            style = typography().xxs.secondary.copy(color = colorPalette().textSecondary),
            maxLines = if (expanded == null) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionHeader(
    icon: Int,
    headerModifier: Modifier,
    onHeaderClick: (() -> Unit)?,
    headerAction: (@Composable () -> Unit)?,
    chevronRotation: State<Float>,
    displayTitle: String,
    description: String?,
    shimmerHeader: Boolean,
    showDescription: Boolean,
    expanded: Boolean?,
) {
    // Clip the feedback separately so the card's rounded header
    // never cuts through the icon badge or the heading text.
    Box(Modifier.fillMaxWidth().then(headerModifier).semantics(mergeDescendants = true) {
        heading()
        if (onHeaderClick != null) semanticsOnClick { onHeaderClick(); true }
    }) {
        if (onHeaderClick != null) Box(Modifier.matchParentSize()
            .horizontalLayoutOutset(LocalSettingsCardRowOutset.current)
            .clearAndSetSemantics { }.clip(uiRoundnessShape())
            .clickable(onClick = onHeaderClick))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .padding(
                    start = 4.dp,
                    top = if (expanded == false) 4.dp else 8.dp,
                    end = 4.dp,
                    bottom = if (expanded == false) 4.dp else 12.dp,
                ),
        ) {
            SettingsSectionHeaderIcon(icon, Modifier.testTag("settings.section.header.icon"))

            Spacer(modifier = Modifier.width(12.dp))

            Column(Modifier.weight(1f)) {
                SectionHeaderText(
                    displayTitle = displayTitle,
                    description = description,
                    shimmerHeader = shimmerHeader,
                    showDescription = showDescription,
                    expanded = expanded,
                )
            }
            if (headerAction != null) {
                Spacer(Modifier.width(8.dp))
                headerAction()
            }
            if (expanded != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary, contentDescription = null,
                    modifier = Modifier.size(16.dp).graphicsLayer(rotationZ = chevronRotation.value),
                )
            }
        }
    }
}
