package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.glass.controls.PageIconButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationBlocked
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationSessionExpired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationUnchanged
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationWorkflowPermission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeReviewSubmission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.notifyCreatorSubmissionSent
import app.n_zik.android.feature.settings.components.appearance.preview.creators.submitCreatorProfile

internal suspend fun sendStoreReview(
    context: Context,
    authorId: Long,
    review: () -> ThemeReviewSubmission,
    onSent: () -> Unit,
) {
    try {
        val token = checkNotNull(GitHubAccount.tokenFor(context, authorId))
        val url = submitCreatorProfile(token, authorId, emptyMap(),
            review = review())
        val number = url.substringAfterLast('/').toInt()
        context.getSharedPreferences("theme_creator_submissions", 0).edit()
            .putString("$authorId:$number", "open").apply()
        notifyCreatorSubmissionSent(context, authorId, number, R.string.theme_store_review_sent)
        Toaster.s(R.string.theme_store_review_sent)
        onSent()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (blocked: CreatorPublicationBlocked) {
        Toaster.e(blocked.publicMessage, Toast.LENGTH_LONG)
    } catch (_: CreatorPublicationUnchanged) {
        Toaster.i(R.string.theme_store_review_unchanged)
    } catch (_: CreatorPublicationWorkflowPermission) {
        GitHubAccount.requireWorkflowAuthorization(context)
        Toaster.i(R.string.theme_store_creator_workflow_authorization)
    } catch (_: CreatorPublicationSessionExpired) {
        GitHubAccount.clearPublicationToken(context)
        Toaster.i(R.string.theme_store_creator_session_expired)
    } catch (error: Exception) {
        Timber.tag("ThemeStore").w(error, "Review submission failed")
        Toaster.e(R.string.theme_store_review_error)
    }
}

@Composable
internal fun StoreReviewEditor(
    back: () -> Unit,
    busy: Boolean,
    awaiting: Boolean,
    rating: Int,
    comment: String,
    onRating: (Int) -> Unit,
    onComment: (String) -> Unit,
    onSend: () -> Unit,
) {
    DefaultDialog(
        title = stringResource(R.string.theme_store_review_write), onDismiss = back,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), back, danger = true, enabled = !busy && !awaiting),
                DialogButton(stringResource(R.string.theme_store_review_send), onSend,
                    primary = true, enabled = rating in 1..5 && comment.isNotBlank() && !busy && !awaiting)
            ))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (star in 1..5) {
                    PageIconButton(onClick = { onRating(star) }) {
                        Icon(painterResource(R.drawable.star_brilliant),
                            stringResource(R.string.theme_store_review_rating, star),
                            Modifier.size(20.dp),
                            tint = if (star <= rating) colorPalette().accent else colorPalette().textSecondary)
                    }
                }
            }
            TextField(comment, { if (it.themeTextLength <= 2000) onComment(it) },
                Modifier.fillMaxWidth(), enabled = !busy, minLines = 3, maxLines = 5,
                label = { Text(stringResource(R.string.theme_store_review_comment)) },
                shape = uiRoundnessShape(), colors = InputDialog.defaultTextFieldColors())
        }
    }
}
