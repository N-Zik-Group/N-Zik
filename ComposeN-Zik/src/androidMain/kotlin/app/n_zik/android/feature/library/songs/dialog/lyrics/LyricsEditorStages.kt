package app.n_zik.android.feature.library.songs.dialog.lyrics

import androidx.compose.runtime.Composable

import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeStoreDraftDialog

internal enum class LyricsEditorStage { Actions, Editor, RestoreDraft }

@Composable
internal fun LyricsEditorStageContent(
    stage: LyricsEditorStage,
    restoreSubject: () -> String,
    onRestoreDismiss: () -> Unit,
    onRestoreDiscard: () -> Unit,
    onRestoreContinue: () -> Unit,
    editor: @Composable () -> Unit,
    onActionsDismiss: () -> Unit,
    onModifyText: () -> Unit,
    canExport: () -> Boolean,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    when (stage) {
        LyricsEditorStage.RestoreDraft -> ThemeStoreDraftDialog(
            subject = restoreSubject(),
            onDismiss = onRestoreDismiss,
            onDiscard = onRestoreDiscard,
            onContinue = onRestoreContinue,
        )
        LyricsEditorStage.Editor -> editor()
        LyricsEditorStage.Actions -> LyricsEditorActionDialog(
            onDismiss = onActionsDismiss,
            onModifyText = onModifyText,
            canExport = canExport,
            onImport = onImport,
            onExport = onExport,
        )
    }
}
