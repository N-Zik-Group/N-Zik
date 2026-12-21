package app.n_zik.android.feature.settings.components.data.cleanup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.feature.backup.dialog.BackupContentOption
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

@Composable
internal fun StorageCleanupPicker(
    selection: MutableState<Set<CleanupAction>>,
    eligibleActions: List<CleanupAction>,
    cacheActions: Set<CleanupAction>,
    onDismiss: () -> Unit,
    onReview: () -> Unit,
) {
    var choices by selection

    DialogFrame(
        title = stringResource(R.string.storage_cleanup_picker_title),
        onDismiss = onDismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), onDismiss, danger = true),
                DialogButton(
                    text = stringResource(R.string.storage_cleanup_review_selection),
                    onClick = onReview,
                    enabled = choices.isNotEmpty(), primary = true,
                ),
            ))
        },
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            BackupContentOption(
                R.string.storage_cleanup_select_caches, R.string.storage_cleanup_select_caches_description,
                selected = choices.containsAll(cacheActions),
            ) {
                choices = if (choices.containsAll(cacheActions)) choices - cacheActions else choices + cacheActions
            }
            BackupContentOption(
                R.string.storage_cleanup_select_everything, R.string.storage_cleanup_select_everything_description,
                selected = choices.containsAll(eligibleActions),
                modifier = Modifier.settingsSearchTarget(CleanupAction.ALL.searchTargetId),
            ) {
                choices = if (choices.containsAll(eligibleActions)) emptySet() else eligibleActions.toSet()
            }
            CardCategoryLabel(stringResource(R.string.storage_cleanup_cache_group))
            for (action in eligibleActions.filter { it in cacheActions }) {
                BackupContentOption(action.selectionLabel(), action.description, action in choices,
                    modifier = Modifier.settingsSearchTarget(action.searchTargetId)) {
                    choices = if (action in choices) choices - action else choices + action
                }
            }
            CardCategoryLabel(stringResource(R.string.storage_cleanup_delete_group))
            for (action in eligibleActions.filterNot { it in cacheActions }) {
                BackupContentOption(action.selectionLabel(), action.description, action in choices,
                    modifier = Modifier.settingsSearchTarget(action.searchTargetId)) {
                    choices = if (action in choices) choices - action else choices + action
                }
            }
        }
    }
}
