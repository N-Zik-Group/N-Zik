package app.n_zik.android.feature.settings.components.data.cleanup

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.data.profiles.cleanup.CleanupResult
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestart
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestart
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.data.space.ProfileStorageUsage
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup

internal suspend fun <T> runStorageCleanupOffMain(clean: suspend () -> T): T =
    withContext(NzikDispatchers.DATA) { clean() }

private val cleanupInProgress = MutableStateFlow(false)
private val cleanupRevision = MutableStateFlow(0L)
internal val storageCleanupRevision = cleanupRevision.asStateFlow()
private val incompleteCleanupResult = MutableStateFlow<List<CleanupReportItem>?>(null)

private data class CleanupReportItem(
    val profileLabel: String?,
    val action: CleanupAction,
    val result: CleanupResult,
    val blockedReason: Int?,
)

/** Clears only the confirmed live streaming cache, using Storage's restart and mutation guards. */
@UnstableApi
internal suspend fun cleanConfirmedStreamingFromLibrary(
    context: Context,
    target: ActiveStreamingCleanup.Target,
    binder: PlayerServiceModern.Binder?,
    restart: SettingsPlayerRestart?,
): CleanupResult {
    if (!cleanupInProgress.compareAndSet(false, true)) return CleanupResult.SKIPPED
    try {
        return runStorageCleanupOffMain {
            if (hasUnpublishedCleanupCopy(context, target.bound.owner, CleanupAction.STREAMING)) {
                CleanupResult.SKIPPED
            } else {
                cleanActiveMedia(context, ConfirmedStorageTarget.ActiveStreaming(target), null, binder, restart).first
                    ?: CleanupResult.FAILED
            }
        }
    } finally {
        cleanupRevision.update { it + 1 }
        cleanupInProgress.value = false
    }
}

/** Captures the same live target used by Storage with no access to inactive or inherited files. */
@UnstableApi
internal fun captureLibraryStreamingCleanup(
    context: Context,
    owner: ProfileStorageIdentity,
    bound: ActiveStreamingCleanup.BoundCache?,
): ActiveStreamingCleanup.Target? {
    if (hasUnpublishedCleanupCopy(context, owner, CleanupAction.STREAMING)) return null
    return ActiveStreamingCleanup.capture(context, owner, bound, playing = null, includeReading = true)
}

private data class StorageCleanupPlan(
    val targets: List<CleanupPlanItem>,
    val scopeLabel: String,
    val actions: Set<CleanupAction>,
    val global: Boolean,
)

@UnstableApi
@Composable
internal fun DataStorageCleanup(
    profiles: List<ProfileStorageUsage>,
    selected: ProfileStorageUsage?,
) {
    val context = LocalContext.current.applicationContext
    val scope = if (selected == null) profiles else listOf(selected)
    val binder = LocalPlayerServiceBinder.current
    val restartPlayer = LocalSettingsPlayerRestart.current
    val planningScope = rememberCoroutineScope()
    var choosing by remember(selected?.identity) { mutableStateOf(false) }
    val eligibleActions = cleanupActions(selected == null)
    val cacheActions = eligibleActions.filterNot { it == CleanupAction.DOWNLOADS || it == CleanupAction.DIAGNOSTIC_LOGS }.toSet()
    val cleanupChoices = remember(selected?.identity) { mutableStateOf(emptySet<CleanupAction>()) }
    var choices by cleanupChoices
    var planning by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<StorageCleanupPlan?>(null) }
    val inProgress by cleanupInProgress.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val incompleteResult by incompleteCleanupResult.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val searchRegistry = LocalSettingsTargets.current
    val searchAction = CleanupAction.entries.firstOrNull { it.searchTargetId == searchRegistry?.storageEntryTarget }
    val searchProfile = searchRegistry?.storageProfileTarget
    LaunchedEffect(searchAction, searchProfile, selected?.identity, inProgress, incompleteResult) {
        if (searchRegistry != null && searchRegistry.shouldOpenCleanup(
                searchAction, eligibleActions, searchProfile, selected, planning,
            )
        ) {
            searchRegistry.storageCleanupOpened = true
            choices = emptySet()
            choosing = true
        }
    }
    SettingsCardSectionDivider()
    CardCategoryLabel(stringResource(if (selected == null) R.string.storage_cleanup_global_title else R.string.storage_cleanup_profile_title))

    val canChooseCleanup = !planning && !cleanupInProgress.value && incompleteCleanupResult.value == null
    OtherSettingsEntry(
        title = stringResource(R.string.storage_cleanup_picker_title),
        text = stringResource(R.string.storage_cleanup_picker_description),
        icon = R.drawable.trash,
        modifier = Modifier.testTag("data.storage.cleanup.all"),
        isEnabled = canChooseCleanup,
        onClick = {
            if (canChooseCleanup) {
                choices = emptySet()
                choosing = true
            }
        },
    )

    DialogPresence(visible = choosing) {
        StorageCleanupPicker(
            selection = cleanupChoices,
            eligibleActions = eligibleActions,
            cacheActions = cacheActions,
            onDismiss = { choosing = false },
            onReview = {
                val actions = choices
                val profilesAtClick = scope.toList()
                val globalAtClick = selected == null
                val scopeLabel = selected?.label ?: context.getString(R.string.storage_cleanup_all_profiles)
                choosing = false
                planning = true
                planningScope.launch {
                    try {
                        val targets = captureStorageCleanupTargets(context, profilesAtClick, actions, globalAtClick, binder, restartPlayer)
                        confirmation = StorageCleanupPlan(targets, scopeLabel, actions, globalAtClick)
                    } finally {
                        planning = false
                    }
                }
            },
        )
    }

    DialogPresence(target = confirmation) { plan ->
        StorageCleanupConfirmation(
            context = context,
            plan = plan,
            onDismiss = { confirmation = null },
            onConfirm = {
                confirmation = null
                beginConfirmedCleanup(context, plan, binder, restartPlayer)
            },
        )
    }
    DialogPresence(target = incompleteResult) { report ->
        CleanupReportDialog(report)
    }
}

private fun cleanupActions(global: Boolean): List<CleanupAction> =
    CleanupAction.entries.filter { it != CleanupAction.ALL && (it != CleanupAction.THEMES || global) }

private fun SettingsTargetRegistry.shouldOpenCleanup(
    searchAction: CleanupAction?,
    eligibleActions: List<CleanupAction>,
    searchProfile: ProfileStorageIdentity?,
    selected: ProfileStorageUsage?,
    planning: Boolean,
): Boolean = !storageCleanupOpened &&
    (searchAction == CleanupAction.ALL || searchAction in eligibleActions) &&
    storageEntryTarget == searchAction?.searchTargetId &&
    (searchProfile == null || searchProfile == selected?.identity) && !planning &&
    !cleanupInProgress.value && incompleteCleanupResult.value == null

@UnstableApi
@Composable
private fun StorageCleanupConfirmation(
    context: Context,
    plan: StorageCleanupPlan,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val blocked = plan.targets.isNotEmpty() && plan.targets.none { it.target != null } &&
        plan.targets.any { it.blockedReason != R.string.storage_cleanup_no_files }
    val description = when {
        blocked -> stringResource(R.string.storage_cleanup_dialog_unavailable)
        plan.targets.none { it.target != null } -> stringResource(R.string.storage_cleanup_no_files)
        else -> stringResource(R.string.storage_cleanup_selected_confirmation)
    }
    val containsDownloads = plan.targets.any { it.action == CleanupAction.DOWNLOADS && it.target != null }
    val details = cleanupDescription(context, plan, description, containsDownloads)
    if (plan.targets.none { it.target != null }) {
        DialogFrame(
            onDismiss = onDismiss,
            title = stringResource(R.string.storage_cleanup_picker_title),
            footer = {
                ButtonRow(listOf(DialogButton(
                    stringResource(R.string.common_action_close), onDismiss, danger = true,
                )))
            },
        ) {
            BasicText(
                details,
                style = typography().s.copy(color = colorPalette().text),
            )
        }
    } else ConfirmationDialog(
        title = stringResource(R.string.storage_cleanup_picker_title),
        confirmText = stringResource(
            R.string.common_action_clear,
        ),
        text = details,
        bodyModifier = Modifier.testTag("data.storage.cleanup.confirmation"),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@UnstableApi
private fun cleanupDescription(
    context: Context,
    plan: StorageCleanupPlan,
    description: String,
    containsDownloads: Boolean,
): String {
    return buildString {
        append(context.getString(R.string.storage_cleanup_dialog_scope, plan.scopeLabel, description))
        if (plan.global) {
            val verifiedProfiles = plan.targets.filter { it.target != null }.mapNotNull { it.profile }
                .distinctBy { it.identity }
            if (verifiedProfiles.isNotEmpty()) {
                append('\n')
                append(verifiedProfiles.joinToString("\n") { it.label })
            }
        }
        append("\n\n")
        append(plan.actions.joinToString("\n") { context.getString(it.selectionLabel()) })
        appendBlockedReasons(context, plan)
        appendCleanupWarnings(context, plan, containsDownloads)
    }
}

private fun StringBuilder.appendBlockedReasons(context: Context, plan: StorageCleanupPlan) {
    plan.targets.forEach { item ->
        val reason = item.blockedReason?.takeUnless { it == R.string.storage_cleanup_no_files } ?: return@forEach
        append('\n')
        append(context.getString(
            R.string.storage_cleanup_target_detail,
            item.profile?.label ?: context.getString(R.string.storage_breakdown_installation),
            context.getString(item.action.selectionLabel()),
            context.getString(reason),
        ))
    }
}

@UnstableApi
private fun StringBuilder.appendCleanupWarnings(
    context: Context,
    plan: StorageCleanupPlan,
    containsDownloads: Boolean,
) {
    val restartNotice = when {
        plan.targets.any { (it.target as? ConfirmedStorageTarget.ActiveDownloads)?.includesPlaying == true } ->
            R.string.storage_cleanup_media_restart_notice
        plan.targets.any { it.target is ConfirmedStorageTarget.ActiveStreaming } ->
            R.string.storage_cleanup_streaming_restart_notice
        else -> null
    }
    if (restartNotice != null) {
        append("\n\n")
        append(context.getString(restartNotice))
    }
    if (containsDownloads) {
        append(' ')
        append(context.getString(R.string.storage_cleanup_downloads_warning))
    }
}

@UnstableApi
private fun beginConfirmedCleanup(
    context: Context,
    plan: StorageCleanupPlan,
    binder: PlayerServiceModern.Binder?,
    restartPlayer: SettingsPlayerRestart?,
) {
    if (incompleteCleanupResult.value != null || !cleanupInProgress.compareAndSet(false, true)) {
        return
    }
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        try {
            val targets = plan.targets.filter { it.target != null || it.blockedReason != R.string.storage_cleanup_no_files }
            val outcomes = runStorageCleanupOffMain {
                executeStorageCleanupTargets(context, targets, plan.targets, binder, restartPlayer)
            }
            reportCleanupOutcomes(targets, outcomes)
            WaveformExtractor.refreshSignal.tryEmit(System.currentTimeMillis())
        } finally {
            cleanupRevision.update { it + 1 }
            cleanupInProgress.value = false
        }
    }
}

private fun reportCleanupOutcomes(targets: List<CleanupPlanItem>, outcomes: List<CleanupResult>) {
    if (outcomes.any { it == CleanupResult.SKIPPED || it == CleanupResult.FAILED || it == CleanupResult.TARGET_CHANGED }) {
        incompleteCleanupResult.value = targets.zip(outcomes) { item, outcome ->
            CleanupReportItem(item.profile?.label, item.action, outcome, item.blockedReason)
        }
    } else if (outcomes.any { it == CleanupResult.COMPLETED }) {
        Toaster.s(R.string.storage_cleanup_completed)
    }
}

@Composable
private fun CleanupReportDialog(report: List<CleanupReportItem>) {
    val result = stringResource(
        R.string.storage_cleanup_result_counts,
        report.count { it.result == CleanupResult.COMPLETED },
        report.count { it.result == CleanupResult.SKIPPED || it.result == CleanupResult.TARGET_CHANGED },
        report.count { it.result == CleanupResult.FAILED },
    )
    val dismiss: () -> Unit = { incompleteCleanupResult.compareAndSet(report, null) }
    DialogFrame(
        onDismiss = dismiss,
        title = stringResource(R.string.storage_breakdown_title),
        footer = {
            ButtonRow(listOf(DialogButton(
                stringResource(R.string.common_action_close), dismiss, danger = true,
            )))
        },
    ) {
        val style = typography().s.copy(color = colorPalette().text)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            BasicText(result, style = style)
            report.forEach { item ->
                val reason = when (item.result) {
                    CleanupResult.FAILED -> R.string.storage_cleanup_failed
                    CleanupResult.TARGET_CHANGED -> R.string.storage_cleanup_target_changed
                    CleanupResult.SKIPPED -> item.blockedReason ?: R.string.storage_cleanup_unverified
                    else -> null
                }
                if (reason != null) {
                    BasicText(
                        stringResource(
                            R.string.storage_cleanup_target_detail,
                            item.profileLabel ?: stringResource(R.string.storage_breakdown_installation),
                            stringResource(item.action.selectionLabel()),
                            stringResource(reason),
                        ),
                        style = style,
                    )
                }
            }
        }
    }
}
