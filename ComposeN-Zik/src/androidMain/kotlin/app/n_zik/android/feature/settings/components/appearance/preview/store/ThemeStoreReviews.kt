package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReview
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreReviewSummary
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogButtonPlacement
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.accounts.github.rememberGitHubPublicationAuthorization
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorAvatar
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationBlocked
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationSessionExpired
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeReviewSubmission
import app.n_zik.android.feature.settings.components.appearance.preview.creators.pendingThemeStoreReports
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.creators.submitThemeReport
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

private val pendingReportsByAccount = MutableStateFlow<Map<Long, Set<String>>>(emptyMap())

@Composable
internal fun rememberPendingThemeStoreReports(refreshVersion: Int): Set<String> {
    val accountId = signedInCreatorId()
    val login by GitHubAccount.login.collectAsStateWithLifecycle()
    val offline by OfflineMode.rememberEnabled()
    val reports by pendingReportsByAccount.collectAsStateWithLifecycle()
    LaunchedEffect(accountId, login, offline, refreshVersion) {
        val currentLogin = login
        if (!offline && accountId != null && currentLogin != null) {
            try {
                val pending = pendingThemeStoreReports(accountId, currentLogin)
                pendingReportsByAccount.value = pendingReportsByAccount.value + (accountId to pending)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not load pending reports")
            }
        }
    }
    return reports[accountId].orEmpty()
}

internal data class StoreReviewRead(val summary: StoreReviewSummary?, val initialPending: Boolean)

@Composable
internal fun rememberStoreReviews(
    catalog: ThemeStoreCatalog,
    theme: StoreTheme,
    enabled: Boolean,
    refreshVersion: Int,
    retry: Int = 0,
): StoreReviewRead {
    var summary by remember(catalog, theme.themeId, theme.revision) { mutableStateOf<StoreReviewSummary?>(null) }
    var loading by remember(catalog, theme.themeId, theme.revision) { mutableStateOf(enabled) }
    LaunchedEffect(catalog, theme, enabled, refreshVersion, retry) {
        if (!enabled) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        try {
            catalog.reviews(theme)?.let { summary = it }
        } finally {
            loading = false
        }
    }
    return StoreReviewRead(summary, enabled && loading && summary == null)
}

@Composable
internal fun ThemeReviewsDialog(
    theme: StoreTheme,
    reviewRead: StoreReviewRead,
    catalog: ThemeStoreCatalog,
    offline: Boolean,
    reviewScroll: ScrollState,
    onRetry: () -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shimmer = forceLoadingShimmerPreview()
    val reviews = reviewRead.summary
    val scope = rememberCoroutineScope()
    val authorId = signedInCreatorId()
    val pending = rememberPendingThemeStoreReports(0)
    var editing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reportedReviewer by rememberSaveable { mutableStateOf<Long?>(null) }
    var reportAllReviews by rememberSaveable { mutableStateOf(false) }
    if (reportAllReviews && !offline) {
        ThemeReportDialog(theme, null, allReviews = true) { reportAllReviews = false }
        return
    }
    val reportedReview = reviews?.comments?.firstOrNull { it.author.githubId == reportedReviewer }
    if (reportedReview != null && !offline) {
        ThemeReportDialog(theme, reportedReview) { reportedReviewer = null }
        return
    }
    val awaiting by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    val existing = reviews?.comments?.firstOrNull { it.author.githubId == authorId }
    var rating by rememberSaveable(authorId, existing) { mutableIntStateOf(existing?.rating ?: 0) }
    var comment by rememberSaveable(authorId, existing) { mutableStateOf(existing?.comment.orEmpty()) }
    if (editing && authorId != null) {
        val submit: () -> Unit = {
            busy = true
            scope.launch {
                try {
                    sendStoreReview(
                        context = context,
                        authorId = authorId,
                        review = { ThemeReviewSubmission(theme, rating, comment) },
                        onSent = { editing = false },
                    )
                } finally {
                    busy = false
                }
            }
        }
        val authorize = rememberGitHubPublicationAuthorization(submit)
        val back = { if (!busy && !awaiting) editing = false }
        StoreReviewEditor(
            back = back,
            busy = busy,
            awaiting = awaiting,
            rating = rating,
            comment = comment,
            onRating = { if (!busy) rating = it },
            onComment = { comment = it },
            onSend = {
                if (GitHubAccount.tokenFor(context, authorId) != null) submit()
                else authorize(authorId)
            },
        )
        return
    }
    DefaultDialog(
        title = stringResource(R.string.theme_store_reviews),
        scrollState = reviewScroll,
        onDismiss = dismiss,
        footer = {
            StoreReviewActions(
                reviewRead = reviewRead,
                offline = offline,
                authorId = authorId,
                dismiss = dismiss,
                reportAll = { reportAllReviews = true },
                edit = { editing = true },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ShimmerSlot(reviewRead.initialPending, placeholder = {
                ReviewLoadingRows()
            }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ReviewSummary(reviewRead, offline, shimmer, onRetry)
                    reviews?.comments.orEmpty().forEach { review ->
                        StoreReviewComment(theme, review, catalog, pending, shimmer, offline) {
                            reportedReviewer = review.author.githubId
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeReportDialog(theme: StoreTheme, review: StoreReview?, allReviews: Boolean = false, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountId = signedInCreatorId()
    var reason by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val awaiting by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    val title = stringResource(reportTitle(review, allReviews))
    val close = { if (!sending && !awaiting) dismiss() }
    val submit: () -> Unit = {
        val submittedReason = reason.trim()
        sending = true
        scope.launch {
            try {
                sendThemeReport(context, theme, review, allReviews, submittedReason, dismiss)
            } finally {
                sending = false
            }
        }
    }
    val authorize = rememberGitHubPublicationAuthorization(submit)
    DefaultDialog(title = title, onDismiss = close, footer = {
        ButtonRow(listOf(
            DialogButton(stringResource(R.string.common_action_cancel), close, danger = true, enabled = !sending && !awaiting),
            DialogButton(stringResource(R.string.theme_store_report_send), {
                if (accountId != null && GitHubAccount.tokenFor(context, accountId) != null) submit()
                else authorize(accountId)
            }, primary = true, enabled = reason.isNotBlank() && !sending && !awaiting),
        ))
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsDescription(stringResource(R.string.theme_store_report_public_notice))
            TextField(reason, { if (it.themeTextLength <= 2000) reason = it },
                Modifier.fillMaxWidth(), enabled = !sending && !awaiting, minLines = 3, maxLines = 5,
                label = { Text(stringResource(R.string.theme_store_report_reason)) },
                shape = uiRoundnessShape(), colors = InputDialog.defaultTextFieldColors())
        }
    }
}

@Composable
internal fun reviewLabel(reviews: StoreReviewSummary?): String = when {
    reviews == null -> stringResource(R.string.theme_store_reviews_unavailable)
    reviews.count == 0 -> stringResource(R.string.theme_store_no_reviews)
    else -> stringResource(R.string.theme_store_rating_count, reviews.average, reviews.count)
}

@Composable
private fun StoreReviewActions(
    reviewRead: StoreReviewRead,
    offline: Boolean,
    authorId: Long?,
    dismiss: () -> Unit,
    reportAll: () -> Unit,
    edit: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!offline && !reviewRead.summary?.comments.isNullOrEmpty()) {
            ButtonRow(listOf(DialogButton(
                stringResource(R.string.theme_store_report_all_reviews),
                reportAll,
            )))
        }
        ButtonRow(listOf(
            DialogButton(stringResource(R.string.common_action_close), dismiss, danger = true,
                placement = DialogButtonPlacement.Start),
            DialogButton(
                text = stringResource(R.string.theme_store_review_send),
                onClick = {
                    when {
                        authorId == null -> Toaster.i(R.string.theme_store_review_sign_in)
                        offline -> Toaster.e(R.string.theme_store_offline_unavailable)
                        else -> edit()
                    }
                },
                enabled = !reviewRead.initialPending,
                primary = authorId != null && !offline,
                textColor = colorPalette().textSecondary.takeIf { authorId == null || offline },
                placement = DialogButtonPlacement.End,
                wrapLabel = true,
            ),
        ))
    }
}

@Composable
private fun StoreReviewComment(
    theme: StoreTheme,
    review: StoreReview,
    catalog: ThemeStoreCatalog,
    pending: Set<String>,
    shimmer: Boolean,
    offline: Boolean,
    report: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shimmer) Spacer(Modifier.size(30.dp).clip(artistThumbnailShape()).shimmerEffect())
            else CreatorAvatar(null, review.author, catalog, 30.dp)
            val handle = "@${review.author.login}"
            Box(Modifier.weight(1f, fill = false)) {
                if (shimmer) StoreLoadingLine(handle, typography().s)
                else StoreText(handle)
            }
            DetailIcon(R.drawable.star_brilliant, Modifier.size(14.dp))
            val label = stringResource(R.string.theme_store_review_rating, review.rating)
            if (shimmer) StoreLoadingLine(label, typography().s)
            else StoreText(label, secondary = true)
        }
        val hidden = "${theme.themeId}:reviews:${theme.revision}" in pending ||
            "${theme.themeId}:review:${theme.revision}:${review.author.githubId}" in pending
        val comment = if (hidden) stringResource(R.string.theme_store_report_message_hidden) else review.comment
        if (shimmer) StoreLoadingLine(comment, typography().xxs, maxLines = Int.MAX_VALUE)
        else SettingsDescription(comment)
        if (!offline) UiTextButton(onClick = report) {
            StoreText(stringResource(R.string.theme_store_report_review))
        }
    }
}

private suspend fun sendThemeReport(
    context: Context,
    theme: StoreTheme,
    review: StoreReview?,
    allReviews: Boolean,
    submittedReason: String,
    dismiss: () -> Unit,
) {
    try {
        val id = checkNotNull(GitHubAccount.userId(context))
        val token = checkNotNull(GitHubAccount.tokenFor(context, id))
        val result = submitThemeReport(token, id, theme, review, allReviews, submittedReason)
        val message = if (result.updated) R.string.theme_store_report_updated else R.string.theme_store_report_sent
        Toaster.s(context.getString(message, result.number))
        if (result.pending) {
            recordPendingReport(id, theme, review, allReviews)
        }
        dismiss()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (blocked: CreatorPublicationBlocked) {
        Toaster.e(blocked.publicMessage)
    } catch (_: CreatorPublicationSessionExpired) {
        GitHubAccount.clearPublicationToken(context)
        Toaster.i(R.string.theme_store_creator_session_expired)
    } catch (error: Exception) {
        Timber.tag("ThemeStore").w(error, "Could not submit report")
        Toaster.e(R.string.theme_store_report_error)
    }
}

private fun recordPendingReport(
    id: Long,
    theme: StoreTheme,
    review: StoreReview?,
    allReviews: Boolean,
) {
    val target = when {
        review != null -> "review:${theme.revision}:${review.author.githubId}"
        allReviews -> "reviews:${theme.revision}"
        else -> "theme"
    }
    pendingReportsByAccount.update { reports ->
        reports + (id to reports[id].orEmpty() + "${theme.themeId}:$target")
    }
}

private fun reportTitle(review: StoreReview?, allReviews: Boolean): Int = when {
    review != null -> R.string.theme_store_report_review
    allReviews -> R.string.theme_store_report_all_reviews
    else -> R.string.theme_store_report_theme
}

@Composable
private fun ReviewLoadingRows() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StoreLoadingLine(null, typography().s)
        repeat(2) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(30.dp).clip(artistThumbnailShape()).shimmerEffect())
                    Box(Modifier.weight(1f)) { StoreLoadingLine(null, typography().s, width = 0.45f) }
                    DetailIcon(R.drawable.star_brilliant, Modifier.size(14.dp))
                    Box(Modifier.width(48.dp)) { StoreLoadingLine(null, typography().s, width = 1f) }
                }
                StoreLoadingLine(null, typography().xxs, width = 0.85f)
            }
        }
    }
}

@Composable
private fun ReviewSummary(
    reviewRead: StoreReviewRead,
    offline: Boolean,
    shimmer: Boolean,
    onRetry: () -> Unit,
) {
    val reviews = reviewRead.summary
    if (shimmer) StoreLoadingLine(reviewLabel(reviews), typography().s)
    else StoreText(reviewLabel(reviews))
    if (reviews == null && !offline) {
        UiTextButton(onClick = onRetry) { StoreText(stringResource(R.string.common_action_retry)) }
    }
}
