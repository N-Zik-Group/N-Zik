package app.n_zik.android.feature.settings.components.appearance.preview.store

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.feature.home.screen.header.GlassHomeChips
import app.n_zik.android.design.toggles.Switch
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun StoreTagFilters(
    tags: List<String>,
    effectiveTag: String?,
    selectedTags: List<String>,
    onTag: (String?) -> Unit,
    onAdvanced: (List<String>) -> Unit,
) {
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val shimmer = forceLoadingShimmerPreview()
    if (tags.isNotEmpty()) {
        val filtersActive = selectedTags.isNotEmpty()
        val filterColor = if (filtersActive) colorPalette().red else colorPalette().accent
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (filtersActive) {
                GlassHomeChips(
                    chips = listOf(true to stringResource(R.string.theme_store_filtered)),
                    currentValue = true,
                    onValueUpdate = { showFilters = true },
                    modifier = Modifier.weight(1f),
                    shimmer = shimmer,
                )
            } else {
                GlassHomeChips(
                    chips = listOf(null to stringResource(R.string.common_option_all)) +
                        tags.map { it to storeTagLabel(it) },
                    currentValue = effectiveTag,
                    onValueUpdate = onTag,
                    modifier = Modifier.weight(1f),
                    shimmer = shimmer,
                )
            }
            StoreIconAction(
                onClick = { showFilters = true },
                modifier = Modifier.padding(start = 6.dp),
                size = 32.dp,
                border = BorderStroke(
                    1.dp,
                    filterColor.copy(alpha = if (filtersActive) 1f else 0.35f),
                ),
            ) {
                Icon(
                    painterResource(R.drawable.settings),
                    contentDescription = stringResource(R.string.theme_store_filters),
                    tint = colorPalette().text,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    if (showFilters) {
        var draft by remember { mutableStateOf((selectedTags + listOfNotNull(effectiveTag)).distinct()) }
        DefaultDialog(
            title = stringResource(R.string.theme_store_filters),
            onDismiss = { showFilters = false },
            footer = {
                ButtonRow(listOf(
                    DialogButton(stringResource(R.string.common_action_cancel), { showFilters = false }, danger = true),
                    DialogButton(stringResource(R.string.common_action_apply), {
                        onAdvanced(draft)
                        showFilters = false
                    }, primary = true),
                ))
            },
        ) {
            tags.forEach { filter ->
                val checked = filter in draft
                val onCheckedChange: (Boolean) -> Unit = { selected ->
                    draft = if (selected) draft + filter else draft - filter
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(
                            value = checked,
                            interactionSource = null,
                            indication = shapedPressIndication(uiRoundnessShape()),
                            role = Role.Switch,
                            onValueChange = onCheckedChange,
                        )
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { StoreText(storeTagLabel(filter), style = typography().xs) }
                    Box(Modifier.clearAndSetSemantics { hideFromAccessibility() }) {
                        Switch(checked = checked, onCheckedChange = onCheckedChange)
                    }
                }
            }
        }
    }
}
