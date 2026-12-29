package app.n_zik.android.feature.settings.components.appearance.preview.store

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogButtonPlacement
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeWithdrawalDialog
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

internal enum class DetailDialog { Customize, Reviews, Revisions, Remove, UpdateSettings, Withdraw }

@Composable
internal fun ThemeDetailDialogs(
    dialog: DetailDialog?,
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    library: ThemeStoreLibrary,
    profileId: String,
    id: String,
    localPackage: Boolean,
    canWithdraw: Boolean,
    revisions: List<StoreTheme>,
    appearance: ThemeDetailAppearance,
    offline: Boolean,
    shimmer: Boolean,
    reviewRead: StoreReviewRead,
    reviewScroll: ScrollState,
    onRetryReview: () -> Unit,
    apply: (Set<StoreGroup>) -> Unit,
    onRemoved: () -> Unit,
    onRevision: (Int) -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    var updateMode by remember(library, theme.themeId) { mutableStateOf(library.updateMode(theme.themeId)) }
    DialogPresence(target = dialog.takeUnless { it == DetailDialog.Withdraw && !canWithdraw }) { visibleDialog ->
        when (visibleDialog) {
            DetailDialog.Customize -> CustomizeTheme(appearance, apply, dismiss)
            DetailDialog.Reviews -> ThemeReviewsDialog(
                theme, reviewRead, catalog, offline, reviewScroll, onRetryReview, dismiss,
            )
            DetailDialog.UpdateSettings -> ThemeUpdateModeDialog(updateMode, dismiss) { mode ->
                if (getActiveProfile(context) == profileId) {
                    library.setUpdateMode(theme.themeId, mode)
                    updateMode = mode
                }
            }
            DetailDialog.Revisions -> ThemeRevisionsDialog(theme, revisions, shimmer, dismiss, onRevision)
            DetailDialog.Withdraw -> {
                ThemeWithdrawalDialog(theme, profileId, dismiss)
            }
            DetailDialog.Remove -> RemoveThemeDialog(dismiss) {
                if (getActiveProfile(context) == profileId) {
                    library.removeDownload(id)
                    Toaster.s(R.string.theme_store_remove_done)
                    if (localPackage) onRemoved()
                }
            }
        }
    }
}

@Composable
private fun CustomizeTheme(
    appearance: ThemeDetailAppearance,
    apply: (Set<StoreGroup>) -> Unit,
    dismiss: () -> Unit,
) {
    if (!appearance.supported) return
    val parsed = appearance.parsed ?: return
    ThemeCustomizeDialog(
        groups = parsed.groups,
        compatibilityNotice = null,
        dismiss = dismiss,
    ) { selection ->
        apply(selection)
        dismiss()
    }
}

@Composable
private fun ThemeUpdateModeDialog(
    updateMode: ThemeUpdateMode,
    dismiss: () -> Unit,
    onChange: (ThemeUpdateMode) -> Unit,
) {
    ValueSelectorDialog(
        title = stringResource(R.string.theme_store_update_settings),
        titleSecondary = stringResource(R.string.theme_store_update_apply_manually),
        selectedValue = updateMode,
        values = ThemeUpdateMode.entries,
        onDismiss = dismiss,
        onValueSelected = onChange,
        valueText = { mode ->
            stringResource(when (mode) {
                ThemeUpdateMode.AutoDownload -> R.string.theme_store_update_auto_download
                ThemeUpdateMode.Notify -> R.string.theme_store_update_notify_only
                ThemeUpdateMode.Off -> R.string.theme_store_update_off
            })
        },
    )
}

@Composable
private fun ThemeRevisionsDialog(
    theme: StoreTheme,
    revisions: List<StoreTheme>,
    shimmer: Boolean,
    dismiss: () -> Unit,
    onRevision: (Int) -> Unit,
) {
    DefaultDialog(
        title = stringResource(R.string.theme_store_choose_revision),
        onDismiss = dismiss,
        footer = { DetailCloseButton(dismiss) },
    ) {
        revisions.forEach { revision ->
            DetailRow(revisionLabel(revision), R.drawable.alternative_version, shimmer) {
                dismiss()
                if (revision.revision != theme.revision) onRevision(revision.revision)
            }
        }
    }
}

@Composable
private fun RemoveThemeDialog(dismiss: () -> Unit, onRemove: () -> Unit) {
    DefaultDialog(
        title = stringResource(R.string.theme_store_remove_title),
        onDismiss = dismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), dismiss,
                    placement = DialogButtonPlacement.Start),
                DialogButton(stringResource(R.string.common_action_delete), {
                    onRemove()
                    dismiss()
                }, danger = true, placement = DialogButtonPlacement.End),
            ))
        },
    ) {
        SettingsDescription(stringResource(R.string.theme_store_remove_confirm))
    }
}

@Composable
internal fun DetailCloseButton(dismiss: () -> Unit) {
    ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), dismiss, danger = true)))
}
