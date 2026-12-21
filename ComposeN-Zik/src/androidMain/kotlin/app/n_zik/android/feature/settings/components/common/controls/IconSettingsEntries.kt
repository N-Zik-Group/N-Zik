package app.n_zik.android.feature.settings.components.common.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.feedback.horizontalLayoutOutset
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect

/** Icon entry row with a chevron arrow, for navigation-style settings. */
@Composable
fun OtherSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    selectedValueText: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    shimmer: Boolean = false,
    titlePrefix: (@Composable () -> Unit)? = null,
    shimmerText: Boolean = false,
    selectedValueLoading: Boolean = false,
    descriptionLoading: Boolean = false,
) {
    val clickable = isEnabled && !shimmer && !selectedValueLoading
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .alpha(if (isEnabled || shimmer) 1f else 0.5f)
            .semantics { if (!clickable) this[SemanticsProperties.Disabled] = Unit }
            .clickable(enabled = clickable, onClick = onClick),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (shimmer) {
                    Spacer(Modifier.size(32.dp).clip(uiRoundnessShape()).shimmerEffect())
                } else Box(
                    modifier = Modifier
                        .size(32.dp)
                        .iconBadgeBackground(
                            color = colorPalette().accent.copy(alpha = 0.1f),
                            shape = uiRoundnessShape()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(icon),
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if (shimmer || shimmerText) {
                        MeasuredMetadataPlaceholder(title, typography().s.semiBold)
                    } else if (titlePrefix == null) {
                        BasicText(text = title, style = typography().s.semiBold.copy(color = colorPalette().text))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            titlePrefix()
                            BasicText(text = title, style = typography().s.semiBold.copy(color = colorPalette().text))
                        }
                    }
                    ShimmerSlot(descriptionLoading, placeholder = {
                        Column {
                            Spacer(Modifier.height(2.dp))
                            ItemTextPlaceholder(null, typography().xs, width = 0.48f)
                        }
                    }) {
                        if (text.isNotEmpty()) Column {
                            Spacer(modifier = Modifier.height(2.dp))
                            if (shimmer || shimmerText) MeasuredMetadataPlaceholder(text, typography().xs)
                            else BasicText(
                                text = text,
                                style = typography().xs.copy(
                                    color = colorPalette().textSecondary
                                )
                            )
                        }
                    }
                    ShimmerSlot(selectedValueLoading, placeholder = {
                        Column {
                            Spacer(modifier = Modifier.height(8.dp))
                            ItemTextPlaceholder(null, typography().xs.copy(fontWeight = FontWeight.Bold), width = 0.48f)
                        }
                    }) {
                        if (!shimmer) SelectedSettingValue(selectedValueText)
                    }
                }

                if (trailingContent != null) {
                    trailingContent()
                }

                if (shimmer) {
                    Spacer(Modifier.size(16.dp).clip(uiRoundnessShape()).shimmerEffect())
                } else Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** Icon entry row that opens an enum value selector dialog. */
@Composable
inline fun <reified T : Enum<T>> OtherEnumValueSelectorSettingsEntry(
    title: String,
    icon: Int,
    text: String? = null,
    selectedValue: T,
    noinline onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    noinline trailingContent: (@Composable () -> Unit)? = null,
    values: List<T> = enumValues<T>().toList(),
    noinline valueText: @Composable (T) -> String  = { it.name }
) = OtherValueSelectorSettingsEntry(title, icon, text, selectedValue, onValueSelected, modifier, trailingContent, values, valueText = valueText)

/** Icon entry row that opens a selector over the supplied values. */
@Composable
fun <T> OtherValueSelectorSettingsEntry(
    title: String,
    icon: Int,
    text: String? = null,
    selectedValue: T,
    onValueSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
    values: List<T>,
    selectedValueText: String? = null,
    valueText: @Composable (T) -> String,
) {
    var isShowingDialog by remember {
        mutableStateOf(false)
    }

    DialogPresence(visible = isShowingDialog) {
        ValueSelectorDialog(
            onDismiss = { isShowingDialog = false },
            title = title,
            selectedValue = selectedValue,
            values = values,
            onValueSelected = {
                onValueSelected(it)
                isShowingDialog = false
            },
            valueText = valueText
        )
    }

    val selectedValueLabel = selectedValueText ?: valueText(selectedValue)
    OtherSettingsEntry(
        title = title,
        text = selectorDescription(text, selectedValueLabel),
        selectedValueText = selectedValueLabel,
        icon = icon,
        modifier = modifier,
        trailingContent = trailingContent,
        onClick = { isShowingDialog = true }
    )
}

/** Icon entry row for display-only (non-clickable) information. */
@Composable
fun OtherInfoSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    modifier: Modifier = Modifier,
    selectedValueText: String? = null,
    shimmerText: Boolean = false,
) {
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape()),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset) - outset, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .iconBadgeBackground(
                            color = colorPalette().accent.copy(alpha = 0.1f),
                            shape = uiRoundnessShape()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(icon),
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    if (shimmerText) MeasuredMetadataPlaceholder(title, typography().s.semiBold)
                    else BasicText(
                        text = title,
                        style = typography().s.semiBold.copy(
                            color = colorPalette().text
                        )
                    )
                    if (text.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        if (shimmerText) MeasuredMetadataPlaceholder(text, typography().xs)
                        else BasicText(
                            text = text,
                            style = typography().xs.copy(
                                color = colorPalette().textSecondary
                            )
                        )
                    }
                    SelectedSettingValue(selectedValueText)
                }
            }
        }
    }
}

/** Icon entry row with a trash action and a chevron arrow. */
@Composable
fun CacheSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    onTrashClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedValueText: String? = null
) {
    val outset = LocalSettingsCardRowOutset.current
    Surface(
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .clickable(onClick = onClick),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .iconBadgeBackground(
                            color = colorPalette().accent.copy(alpha = 0.1f),
                            shape = uiRoundnessShape()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(icon),
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = title,
                        style = typography().s.semiBold.copy(
                            color = colorPalette().text
                        )
                    )
                    if (text.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        BasicText(
                            text = text,
                            style = typography().xs.copy(
                                color = colorPalette().textSecondary
                            )
                        )
                    }
                    SelectedSettingValue(selectedValueText)
                }

                HeaderIconButton(
                    icon = R.drawable.trash,
                    enabled = true,
                    color = colorPalette().text,
                    onClick = onTrashClick
                )

                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** Compact icon entry row with title, text and a chevron arrow. */
@Composable
fun ModernSettingsEntry(
    title: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
) {

    val chevronRotation = if (expanded == null) {
        0f
    } else {
        animateFloatAsState(
            targetValue = if (expanded) 90f else 0f,
            animationSpec = tween(300),
            label = "settingsChevronRotation"
        ).value
    }

    val outset = LocalSettingsCardRowOutset.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalLayoutOutset(outset).then(modifier)
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape())
            .clickable(onClick = onClick)
            .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .iconBadgeBackground(
                            color = colorPalette().accent.copy(alpha = 0.1f),
                            shape = uiRoundnessShape()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(icon),
                        tint = colorPalette().accent,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = title,
                        style = typography().xs.semiBold.copy(color = colorPalette().text),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    if (text.isNotEmpty()) {
                        BasicText(
                            text = text,
                            style = typography().xxs.secondary.copy(color = colorPalette().textSecondary),
                        )
                    }
                }

                Icon(
                    painter = painterResource(R.drawable.chevron_forward),
                    tint = colorPalette().textSecondary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp).rotate(chevronRotation)
                )
    }
}
