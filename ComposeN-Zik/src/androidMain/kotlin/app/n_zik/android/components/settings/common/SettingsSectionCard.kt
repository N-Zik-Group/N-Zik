package app.n_zik.android.components.settings.common

import app.n_zik.android.components.ui.horizontalLayoutOutset
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.n_zik.android.utils.color
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold
import app.n_zik.android.components.ui.iconBadgeBackground
import app.n_zik.android.components.glass.GlassControlOverflowColumn
import app.n_zik.android.components.glass.glassOverflowFade
import app.n_zik.android.components.glass.isGlassMotionAllowed
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.menu.menuPageInteraction
import app.n_zik.android.colorPalette
import app.n_zik.android.surfaceColor
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val LocalSettingsCardGroupTitle = staticCompositionLocalOf<Int?> { null }

/**
 * Animated settings card with an icon header and a content block.
 * Hidden cards collapse to zero height so sibling cards slide instead of jumping.
 */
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
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    bottomSpacing: androidx.compose.ui.unit.Dp = 16.dp,
    shimmerHeader: Boolean = false,
    @StringRes groupTitleRes: Int? = null,
    showDescription: Boolean = expanded != null,
) {
    val context = LocalContext.current
    val groupTitle = groupTitleRes ?: LocalSettingsCardGroupTitle.current
    val groupedContent: @Composable () -> Unit = {
        groupTitle?.let { CardCategoryLabel(stringResource(it)) }
        CompositionLocalProvider(LocalSettingsCardGroupTitle provides null, content = content)
    }
    val highlighted = LocalSettingsTargets.current?.highlighted
    val highlightedCard = highlighted?.takeIf { it.startsWith("card.") }?.let { id ->
        SettingsCards.firstOrNull { settingsCardTargetId(context, it.tab, it.titleRes) == id }
    }
    val isHighlighted = highlightedCard != null && title == stringResource(highlightedCard.titleRes)
    val cardColor = surfaceColor(colorPalette().background1)
    val highlightStrength = if (LocalSettingsTargets.current != null) settingsTargetHighlightStrength(isHighlighted) else 0f
    val containerColor = lerp(cardColor, colorPalette().accent, highlightStrength)
    val resetScope = LocalSettingsResetScope.current
    val displayTitle = if (resetScope != null && title == stringResource(R.string.settings_reset))
        stringResource(R.string.settings_reset_scope, stringResource(resetScope)) else title
    if (resetScope != null && title == stringResource(R.string.settings_reset)) {
        if (visible) Column(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    val overflow = rememberGlassSettings().settingsControlsMayOverflow()
    val motionAllowed = isGlassMotionAllowed()
    val enter = when {
        !motionAllowed -> EnterTransition.None
        overflow -> settingsCardOverflowEnter
        else -> settingsCardEnter
    }
    val exit = when {
        !motionAllowed -> ExitTransition.None
        overflow -> settingsCardOverflowExit
        else -> settingsCardExit
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded == true) 90f else 0f,
        animationSpec = tween(when {
            !motionAllowed -> 0
            expanded == true -> SETTINGS_CARD_ENTER_MILLIS
            else -> SETTINGS_CARD_EXIT_MILLIS
        }),
        label = "settingsSectionExpansion",
    )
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
                            if (headerAction != null) {
                                Spacer(Modifier.width(8.dp))
                                headerAction()
                            }
                            if (expanded != null) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    painter = painterResource(R.drawable.chevron_forward),
                                    tint = colorPalette().textSecondary, contentDescription = null,
                                    modifier = Modifier.size(16.dp).graphicsLayer(rotationZ = chevronRotation),
                                )
                            }
                            }
                        }

                        // Reuse the same native/Glass expansion policy as the settings cards.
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

/**
 * Groups settings entries under an optional title and description, with a trailing spacer.
 */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    description: String? = null,
    important: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) = Column(modifier = modifier) {
    if (title != null) {
        SettingsEntryGroupText(title = title)
    }

    description?.let { description ->
        SettingsDescription(
            text = description,
            important = important
        )
    }

    content()

    SettingsGroupSpacer()
}

/** Group separator. */
@Composable
fun SettingsGroupSpacer(
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
    )
}

/** Section label used above a group of entries, preserving its localized casing. */
@Composable
fun SettingsEntryGroupText(
    title: String,
    modifier: Modifier = Modifier,
) {
    val outset = LocalSettingsCardRowOutset.current
    BasicText(
        text = title,
        style = typography().xs.semiBold.copy(colorPalette().accent),
        modifier = modifier
            .padding(start = settingsCardRowHorizontalPadding(outset) - outset)
    )
}

/** Top-level description text for a settings screen. */
@Composable
fun SettingsTopDescription(
    text: String,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        style = typography().xs.secondary,
        modifier = modifier
            .padding(start = 12.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/**
 * Description line under an entry; red semi-bold when [important].
 */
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
