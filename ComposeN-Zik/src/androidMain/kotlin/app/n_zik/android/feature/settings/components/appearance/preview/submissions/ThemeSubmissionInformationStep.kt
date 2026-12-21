package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeSettingsCategoryRow
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeTagLabel
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.home.screen.header.GlassHomeChips

@Composable
internal fun ThemeSubmissionInformationStep(
    title: String,
    description: String,
    tags: String,
    hasDuplicateTags: Boolean,
    hasReservedTags: Boolean,
    suggestedTags: List<String>,
    enteredTags: List<String>,
    localOnly: Boolean,
    login: String,
    minimumVersionInput: String,
    invalidMinimumVersion: Boolean,
    schemaMinimum: Int,
    currentVersionCode: Int,
    onTitleChanged: (String) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onTagsChanged: (String) -> Unit,
    onMinimumVersionChanged: (String) -> Unit,
) {
    SubmissionInformationCard(
        title = title,
        onTitleChanged = onTitleChanged,
        description = description,
        onDescriptionChanged = onDescriptionChanged,
        tags = tags,
        onTagsChanged = onTagsChanged,
    ) {
        if (hasDuplicateTags || hasReservedTags) {
            SettingsDescription(stringResource(
                if (hasReservedTags) R.string.theme_store_tags_reserved
                else R.string.theme_store_tags_duplicate,
            ))
        }
        if (suggestedTags.isNotEmpty() && enteredTags.size < 8) {
            GlassHomeChips<String?>(
                chips = suggestedTags.map { it to storeTagLabel(it) },
                currentValue = null,
                onValueUpdate = { tag ->
                    if (tag != null) onTagsChanged((enteredTags + tag).joinToString(", ", postfix = ", "))
                },
            )
        }
    }
    if (!localOnly) SettingsSectionCard(stringResource(R.string.theme_submission_author), R.drawable.github_icon, bottomSpacing = 0.dp, content = {
        SubmissionAuthor(login)
    })
    SubmissionMinimumVersionCard(
        value = minimumVersionInput,
        onValueChanged = onMinimumVersionChanged,
        invalid = invalidMinimumVersion,
    ) {
        if (schemaMinimum > currentVersionCode) {
            SettingsDescription(stringResource(
                if (localOnly) R.string.theme_store_local_feature_requires_update
                else R.string.theme_store_submission_feature_requires_update,
                schemaMinimum,
            ))
        } else if (invalidMinimumVersion) {
            SettingsDescription(stringResource(
                if (schemaMinimum >= currentVersionCode) R.string.theme_store_submission_version_required
                else R.string.theme_store_submission_version_range,
                schemaMinimum, maxOf(schemaMinimum, currentVersionCode),
            ))
        }
    }
}

@Composable
internal fun ThemeSubmissionAppearanceStep(
    availableSettings: Map<ThemeCategory, ThemeSettings>,
    included: List<ThemeCategory>,
    expandedCategory: ThemeCategory?,
    unsupportedAppearance: Boolean,
    usingCurrentAppearance: Boolean,
    onUseCurrent: (() -> Unit)?,
    onExpand: (ThemeCategory) -> Unit,
    onToggle: (ThemeCategory) -> Unit,
) {
    val availableCategories = availableSettings.keys
    SettingsSectionCard(stringResource(R.string.theme_store_submission_included), R.drawable.ui,
        bottomSpacing = 0.dp, content = {
            if (unsupportedAppearance) {
                SettingsDescription(stringResource(R.string.theme_store_submission_appearance_unsupported))
            }
            if (onUseCurrent != null) {
                OtherSettingsEntry(
                    title = stringResource(R.string.theme_store_local_use_current),
                    text = stringResource(R.string.theme_store_local_use_current_description),
                    icon = R.drawable.ui,
                    onClick = onUseCurrent,
                )
            }
            if (usingCurrentAppearance && availableCategories.size < ThemeCategory.entries.size) {
                val omitted = ThemeCategory.entries.filterNot { it in availableCategories }
                    .map { stringResource(it.submissionLabel()) }
                SettingsDescription(stringResource(
                    R.string.theme_store_submission_unsupported_categories,
                    omitted.joinToString(", "),
                ))
            }
            availableCategories.forEach { category ->
                val checked = category in included
                ThemeSettingsCategoryRow(
                    category.submissionLabel(), category.submissionIcon(), availableSettings.getValue(category),
                    checked, expandedCategory == category,
                    onExpand = { onExpand(category) },
                    onCheckedChange = { onToggle(category) },
                )
            }
        })
}
