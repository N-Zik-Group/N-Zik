package app.n_zik.android.feature.settings.components.appearance.preview.creators

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccountCard
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardGroupTitle
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

@Composable
internal fun ThemeStoreCreator(
    onEditCreator: () -> Unit,
    refreshVersion: Int,
    themes: List<StoreTheme>?,
    themesPending: Boolean,
    creators: List<CreatorProfile>,
    creatorsPending: Boolean,
    creatorsFailed: Boolean,
    localThemes: List<SavedTheme>,
    onOpenCreator: (Long) -> Unit,
    onSubmitTheme: (String) -> Unit,
    target: ThemeStoreCreatorTarget?,
) {
    val ownId = signedInCreatorId()
    val visibleTarget = target.visibleTarget(hasCreatorAccount = ownId != null)
    val canPublish = creators.any { it.githubId == ownId }
    val offline by OfflineMode.rememberEnabled()
    val owned = themes.orEmpty().filter { it.author.githubId == ownId }
        .sortedByDescending { it.revision }.distinctBy { it.themeId }
    var editPicker by rememberSaveable { mutableStateOf(false) }
    var editLocalPicker by rememberSaveable { mutableStateOf(false) }
    Column {
        CompositionLocalProvider(LocalSettingsCardGroupTitle provides R.string.theme_store_group_publishing_access) {
            Column(creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.PublishingAccess)) {
                if (target != visibleTarget) {
                    SettingsDescription(stringResource(R.string.theme_store_creator_action_sign_in_required))
                }
                GitHubAccountCard(
                    horizontalPadding = 0.dp,
                    showAppInstallation = true,
                    installationModifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.GitHubInstallation),
                )
            }
        }
        CreatorProfileSettingsEntry(onEditCreator, modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.Profile)) {
            if (ownId != null) {
                OtherSettingsEntry(
                    modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.MyThemes),
                    title = stringResource(R.string.theme_store_creator_my_themes),
                    text = themes?.count { it.author.githubId == ownId }?.let {
                        stringResource(R.string.theme_store_author_theme_count, it)
                    }.orEmpty(),
                    icon = R.drawable.ui,
                    isEnabled = !offline,
                    descriptionLoading = !offline && themesPending,
                    onClick = { onOpenCreator(ownId) },
                )
                OtherSettingsEntry(
                    modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.Publish),
                    title = stringResource(R.string.theme_store_creator_publish_theme),
                    text = when {
                        canPublish -> stringResource(R.string.theme_store_publish_description)
                        creatorsFailed && !offline -> stringResource(R.string.theme_store_catalog_unavailable)
                        else -> stringResource(R.string.theme_store_published_creator_required)
                    },
                    icon = R.drawable.ui,
                    isEnabled = !offline && canPublish,
                    descriptionLoading = !offline && creatorsPending,
                    onClick = { if (canPublish) onSubmitTheme("new") },
                )
                OtherSettingsEntry(
                    modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.EditPublished),
                    title = stringResource(R.string.theme_store_creator_edit_theme),
                    text = stringResource(R.string.theme_store_edit_description),
                    icon = R.drawable.ui,
                    isEnabled = !offline && owned.isNotEmpty(),
                    onClick = { editPicker = true },
                )
            }
        }
        Box(creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.Submissions)) {
            CreatorSubmissionsCard(refreshVersion)
        }
        SettingsSectionCard(
            title = stringResource(R.string.theme_store_local_themes),
            icon = R.drawable.folder,
            horizontalPadding = 0.dp,
            groupTitleRes = R.string.theme_store_group_local_editing,
            content = {
                OtherSettingsEntry(
                    modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.CreateLocal),
                    title = stringResource(R.string.theme_store_create_local),
                    text = stringResource(R.string.theme_store_create_local_description),
                    icon = R.drawable.ui,
                    onClick = { onSubmitTheme("local-new") },
                )
                OtherSettingsEntry(
                    modifier = creatorTargetModifier(visibleTarget, ThemeStoreCreatorTarget.EditLocal),
                    title = stringResource(R.string.theme_store_edit_local),
                    text = stringResource(R.string.theme_store_edit_local_description),
                    icon = R.drawable.ui,
                    isEnabled = localThemes.isNotEmpty(),
                    onClick = { editLocalPicker = true },
                )
            },
        )
    }
    DialogPresence(visible = editLocalPicker) {
        DefaultDialog(
            title = stringResource(R.string.theme_store_edit_local),
            onDismiss = { editLocalPicker = false },
            footer = {
                ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), { editLocalPicker = false }, danger = true)))
            },
        ) {
            localThemes.forEach { local ->
                val theme = checkNotNull(local.theme)
                OtherSettingsEntry(local.name, theme.description, R.drawable.ui, onClick = {
                    editLocalPicker = false
                    onSubmitTheme("local:${local.id}")
                })
            }
        }
    }
    DialogPresence(visible = editPicker) {
        DefaultDialog(
            title = stringResource(R.string.theme_store_creator_edit_theme),
            onDismiss = { editPicker = false },
            footer = {
                ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), { editPicker = false }, danger = true)))
            },
        ) {
            owned.forEach { theme ->
                val revision = stringResource(R.string.theme_store_revision, theme.revision)
                OtherSettingsEntry(theme.title, revision, R.drawable.ui, onClick = {
                    editPicker = false
                    onSubmitTheme(theme.themeId)
                })
            }
        }
    }
}
