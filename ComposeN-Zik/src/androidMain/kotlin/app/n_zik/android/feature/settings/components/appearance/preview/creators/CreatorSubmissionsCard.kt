package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.notifications.THEME_STORE_CREATOR_SUBMISSIONS_CHANNEL_ID
import app.n_zik.android.core.notifications.ensureStartupNotificationChannel
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLoadingShape
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard

@Composable
internal fun CreatorSubmissionsCard(refreshVersion: Int) {
    val context = LocalContext.current
    val id = signedInCreatorId() ?: return
    val account by GitHubAccount.login.collectAsStateWithLifecycle()
    val login = account ?: return
    val offline by OfflineMode.rememberEnabled()
    var showHistory by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }
    var retry by remember(id) { mutableIntStateOf(0) }
    var loading by remember(id, login, refreshVersion, offline, retry) { mutableStateOf(!offline) }
    val submissions by produceState<List<CreatorSubmission>?>(null, id, login, refreshVersion, offline, retry) {
        if (!offline) {
            try {
                value = creatorSubmissions(id, login, GitHubAccount.tokenFor(context, id))
                if (GitHubAccount.backgroundChecksEnabled(context)) notifyCreatorDecisions(context, id, value.orEmpty())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not load creator submissions")
                value = null
            } finally {
                loading = false
            }
        }
    }
    val latestOpen = submissions?.asSequence()?.filter { it.state == "open" }?.maxWithOrNull(compareBy(CreatorSubmission::stateDate, CreatorSubmission::number))
    val latestDecision = submissions?.asSequence()?.filter { it.state != "open" }?.maxWithOrNull(compareBy(CreatorSubmission::stateDate, CreatorSubmission::number))
    @Composable
    fun latestStatus(submission: CreatorSubmission?, fallback: Int): String =
        submission?.let { "${it.title} · ${stringResource(submissionStatus(it))}" } ?: stringResource(fallback)
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_submissions),
        icon = R.drawable.github_icon,
        horizontalPadding = 0.dp,
        groupTitleRes = R.string.theme_store_group_review_status,
        content = {
            OtherSettingsEntry(stringResource(R.string.theme_store_submissions_in_progress),
                latestStatus(latestOpen, R.string.theme_store_submissions_in_progress_description), R.drawable.github_icon,
                onClick = { showHistory = false })
            OtherSettingsEntry(stringResource(R.string.theme_store_submissions_history),
                latestStatus(latestDecision, R.string.theme_store_submissions_history_description), R.drawable.github_icon,
                onClick = { showHistory = true })
        },
    )
    showHistory?.let { history ->
        val dismiss = { showHistory = null }
        DefaultDialog(
            title = stringResource(if (history) R.string.theme_store_submissions_history else R.string.theme_store_submissions_in_progress),
            onDismiss = dismiss,
            footer = {
                ButtonRow(buildList {
                    add(DialogButton(stringResource(R.string.common_action_close), dismiss, danger = true))
                    if (!offline && !loading && submissions == null) {
                        add(DialogButton(stringResource(R.string.common_action_retry), { retry++ }, primary = true))
                    }
                })
            },
        ) {
            val entries = submissions?.filter { submission ->
                val isPastSubmission = submission.state != "open"
                isPastSubmission == history
            }
            ShimmerSlot(loading && entries == null, placeholder = {
                Column {
                    repeat(3) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StoreLoadingShape(Modifier.size(32.dp))
                            Column(Modifier.weight(1f)) {
                                StoreLoadingLine(null, typography().s.semiBold)
                                Spacer(Modifier.height(2.dp))
                                StoreLoadingLine(null, typography().xs, width = 0.42f)
                            }
                            StoreLoadingShape(Modifier.size(16.dp))
                        }
                    }
                }
            }) {
                Column {
                    if (entries.isNullOrEmpty()) {
                        SettingsDescription(stringResource(if (entries == null) R.string.theme_store_creator_submissions_unavailable else R.string.theme_store_creator_submissions_empty))
                    } else {
                        entries.forEach { submission ->
                            val status = stringResource(submissionStatus(submission))
                            OtherSettingsEntry(submission.title, listOfNotNull(status, submission.reason).joinToString("\n"), R.drawable.github_icon,
                                onClick = { context.openCreatorSubmission(submission.number) })
                        }
                    }
                }
            }
        }
    }
}

private fun submissionStatus(submission: CreatorSubmission) = when (submission.state) {
    "open" -> R.string.theme_store_creator_submission_pending
    "accepted" -> R.string.theme_store_creator_submission_accepted
    "refused" -> R.string.theme_store_creator_submission_refused
    "banned" -> R.string.theme_store_creator_submission_banned
    else -> R.string.theme_store_creator_submission_closed
}

internal fun notifyCreatorSubmissionSent(context: Context, id: Long, number: Int, titleRes: Int = R.string.theme_store_creator_pr_submitted) {
    if (number <= 0 || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = ensureStartupNotificationChannel(context, THEME_STORE_CREATOR_SUBMISSIONS_CHANNEL_ID, getActiveProfile(context))
    val open = creatorSubmissionIntent(context, number)
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.notification2)
        .setContentTitle(context.getString(titleRes))
        .setContentText(context.getString(R.string.theme_store_creator_submission_number, number))
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    try {
        manager.notify("creator-submission:$id", number, notification)
    } catch (_: SecurityException) {
        Timber.tag("ThemeStore").w("Creator notification permission revoked")
    }
}

private val creatorDecisionNotificationLock = Any()

internal fun pendingCreatorDecisions(context: Context, id: Long): Set<Int> =
    context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE).all.mapNotNullTo(mutableSetOf()) { (key, state) ->
        val number = key.substringAfter(':').toIntOrNull()
        number?.takeIf { it > 0 && key == "$id:$it" && (state == "open" || state == "closed") }
    }

private const val OPEN_CHECK_MS = 2 * 60_000L
private const val FIRST_RETRY_MS = 15 * 60_000L
private const val MAX_RETRY_MS = 24 * 60 * 60_000L

internal fun dueCreatorDecisions(context: Context, id: Long, now: Long): Set<Int> {
    val preferences = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
    return pendingCreatorDecisions(context, id).filterTo(mutableSetOf()) { number ->
        val key = "$id:$number"
        val elapsed = now - preferences.getLong("checked:$key", 0L)
        elapsed !in 0 until preferences.getLong("delay:$key", 0L)
    }
}

internal fun recordCreatorCheck(context: Context, id: Long, number: Int, result: CreatorSubmission?, now: Long) {
    synchronized(creatorDecisionNotificationLock) {
        val preferences = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
        val key = "$id:$number"
        val state = preferences.getString(key, null)
        if (state != "closed" && state != "open") return
        val delay = if (result?.state == "open" && state == "open") {
            OPEN_CHECK_MS
        } else {
            (2 * preferences.getLong("delay:$key", 0L)).coerceIn(FIRST_RETRY_MS, MAX_RETRY_MS)
        }
        preferences.edit().putLong("checked:$key", now).putLong("delay:$key", delay).apply()
    }
}

internal fun notifyCreatorDecisions(
    context: Context,
    id: Long,
    submissions: List<CreatorSubmission>,
    profileId: String = getActiveProfile(context),
) {
    synchronized(creatorDecisionNotificationLock) {
        if (GitHubAccount.userId(context) == id) postCreatorDecisions(context, id, submissions, profileId)
    }
}

private fun postCreatorDecisions(context: Context, id: Long, submissions: List<CreatorSubmission>, profileId: String) {
    val preferences = context.getSharedPreferences("theme_creator_submissions", Context.MODE_PRIVATE)
    val notifications = context.getSystemService(NotificationManager::class.java) ?: return
    val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val channel = ensureStartupNotificationChannel(context, THEME_STORE_CREATOR_SUBMISSIONS_CHANNEL_ID, profileId)
    val available = enabled &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || notifications.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE)
    for (submission in submissions) {
        if (submission.number <= 0) continue
        updateCreatorDecision(preferences, "$id:${submission.number}", submission) {
            available && postCreatorDecision(context, id, notifications, channel, submission)
        }
    }
}

private fun postCreatorDecision(
    context: Context,
    id: Long,
    notifications: NotificationManager,
    channel: String,
    submission: CreatorSubmission,
): Boolean {
    val description = listOfNotNull(submission.title, submission.reason).joinToString("\n")
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.notification2)
        .setContentTitle(context.getString(submissionStatus(submission)))
        .setContentText(description)
        .setStyle(NotificationCompat.BigTextStyle().bigText(description))
        .setContentIntent(creatorSubmissionIntent(context, submission.number))
        .setAutoCancel(true)
        .build()
    return try {
        notifications.notify("creator-submission:$id", submission.number, notification)
        true
    } catch (_: SecurityException) {
        Timber.tag("ThemeStore").w("Creator notification permission revoked")
        false
    }
}

private val terminalSubmissionStates = setOf("accepted", "refused", "banned")

private fun updateCreatorDecision(
    preferences: SharedPreferences,
    key: String,
    submission: CreatorSubmission,
    post: () -> Boolean,
) {
    val old = preferences.getString(key, null)
    val timestampKey = "date:$key"
    val recordedDate = preferences.getString(timestampKey, null).orEmpty()
    if (submission.stateDate.isNotEmpty() && submission.stateDate < recordedDate) return
    if (old in terminalSubmissionStates) return
    val terminalDecision = submission.state in terminalSubmissionStates
    val notify = (old == "open" && submission.state != "open") || (old == "closed" && terminalDecision)
    if (notify && !post()) return
    if (old != submission.state || submission.stateDate > recordedDate) {
        val resetDelay = terminalDecision || (old != "open" && submission.state == "open")
        recordCreatorDecision(preferences, key, submission, resetDelay)
    }
}

private fun recordCreatorDecision(
    preferences: SharedPreferences,
    key: String,
    submission: CreatorSubmission,
    resetDelay: Boolean,
) {
    preferences.edit().putString(key, submission.state).apply {
        if (resetDelay) {
            remove("checked:$key")
            remove("delay:$key")
        }
        if (submission.stateDate.isNotEmpty()) putString("date:$key", submission.stateDate)
    }.apply()
}
