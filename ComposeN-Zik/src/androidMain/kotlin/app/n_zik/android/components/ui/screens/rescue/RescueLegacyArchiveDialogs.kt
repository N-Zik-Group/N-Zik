package app.n_zik.android.components.ui.screens.rescue

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.presence.DialogPresence
import app.n_zik.android.components.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProtectedProfileHistory

@Composable
internal fun RescueLegacyArchiveDialogs(
    selectionTarget: ProfileStorageIdentity?,
    recovery: Pair<ProtectedProfileHistory.Archive, ProfileStorageIdentity>?,
    archives: List<ProtectedProfileHistory.Archive>,
    targetLabel: (ProfileStorageIdentity) -> String,
    onSelect: (ProtectedProfileHistory.Archive, ProfileStorageIdentity) -> Unit,
    onDismissSelection: () -> Unit,
    onConfirmRecovery: (ProtectedProfileHistory.Archive, ProfileStorageIdentity) -> Unit,
    onDismissRecovery: () -> Unit,
) {
    DialogPresence(target = selectionTarget) { target ->
        val first = archives.firstOrNull() ?: return@DialogPresence
        ValueSelectorDialog(
            title = stringResource(R.string.recovery_legacy_media),
            selectedValue = first,
            values = archives,
            valueText = { archive ->
                stringResource(R.string.recovery_legacy_media_source, archiveLabel(archive), archive.id.take(12))
            },
            onValueSelected = { archive -> onSelect(archive, target) },
            onDismiss = onDismissSelection,
        )
    }

    DialogPresence(target = recovery) { (archive, target) ->
        ConfirmationDialog(
            title = stringResource(R.string.recovery_legacy_media),
            text = stringResource(
                R.string.recovery_legacy_media_confirmation,
                archiveLabel(archive),
                archive.id.take(12),
                targetLabel(target),
            ),
            confirmText = stringResource(R.string.recovery_legacy_media_action),
            onDismiss = onDismissRecovery,
            onConfirm = { onConfirmRecovery(archive, target) },
        )
    }
}

@Composable
private fun archiveLabel(archive: ProtectedProfileHistory.Archive): String = when (archive.kind) {
    ProtectedProfileHistory.Kind.MEDIA -> stringResource(
        R.string.recovery_legacy_archive_audio, checkNotNull(archive.media).sourceLocation.text,
    )
    ProtectedProfileHistory.Kind.IMAGES -> stringResource(R.string.recovery_legacy_archive_images)
    ProtectedProfileHistory.Kind.WAVEFORMS -> stringResource(R.string.storage_breakdown_waveforms)
}
