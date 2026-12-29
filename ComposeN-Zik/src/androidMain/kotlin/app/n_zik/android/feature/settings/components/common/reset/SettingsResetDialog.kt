package app.n_zik.android.feature.settings.components.common.reset

import android.content.Context
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.policy.rememberGlassStore
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.registry.SettingsCategories
import app.n_zik.android.feature.settings.components.data.DataResetAction
import app.n_zik.android.feature.settings.components.data.DataResetCard
import app.n_zik.android.feature.settings.components.data.hasPendingDataResetCacheMove
import app.n_zik.android.feature.settings.components.data.readStorageCacheLimits
import app.n_zik.android.feature.settings.components.data.rememberDataResetAction
import app.n_zik.android.feature.settings.components.general.applyPlaybackDefaults
import app.n_zik.android.feature.settings.components.network.applyDownloadDefaults

private val resetScopeNames = listOf("general", "ui", "appearance", "ai", "data", "accounts", "network", "other")
private const val GLASS_RESET_SCOPE = -1
private const val ALL_RESET_SCOPE = -2
private const val DATA_RESET_SCOPE = 4
internal const val DOWNLOAD_RESET_SCOPE = -3
internal const val LISTEN_TOGETHER_RESET_SCOPE = -4
internal const val PLAYBACK_RESET_SCOPE = -5
internal const val PRIVACY_RESET_SCOPE = -6
internal const val REWIND_RESET_SCOPE = -7
internal const val SettingsResetChooserTarget = "settings.reset.choose_scope"
internal const val SettingsResetAllTarget = "settings.reset.all"
internal const val SettingsResetGlassTarget = "settings.reset.glass"
internal const val SettingsResetDownloadsTarget = "settings.reset.downloads"
internal const val SettingsResetListenTogetherTarget = "settings.reset.listen_together"
internal const val SettingsResetPlaybackTarget = "settings.reset.playback"
internal const val SettingsResetPrivacyTarget = "settings.reset.privacy"
internal const val SettingsResetRewindTarget = "settings.reset.rewind"
internal val LocalSettingsResetRestart = staticCompositionLocalOf<(() -> Unit)?> { null }

internal fun showDataResetFeedback(downloadLimitRetained: Boolean) {
    if (downloadLimitRetained) Toaster.w(R.string.storage_download_limit_preserves_audio)
    else Toaster.done()
}

private data class ResetDialogStep(val scope: Int?)

internal fun resetScopeForTarget(target: String): Int? = when (target) {
    "glass.settings_reset.settings_reset", SettingsResetGlassTarget -> GLASS_RESET_SCOPE
    SettingsResetAllTarget -> ALL_RESET_SCOPE
    SettingsResetDownloadsTarget -> DOWNLOAD_RESET_SCOPE
    SettingsResetListenTogetherTarget -> LISTEN_TOGETHER_RESET_SCOPE
    SettingsResetPlaybackTarget -> PLAYBACK_RESET_SCOPE
    SettingsResetPrivacyTarget -> PRIVACY_RESET_SCOPE
    SettingsResetRewindTarget -> REWIND_RESET_SCOPE
    else -> resetScopeNames.indices.firstOrNull { tab ->
        target == "card.$tab.settings_reset" || target == "${resetScopeNames[tab]}.settings_reset.settings_reset"
    }
}

internal fun isSettingsResetDialogTarget(target: String): Boolean =
    target == SettingsResetChooserTarget || resetScopeForTarget(target) != null

private fun resetScopeLabel(scope: Int): Int = when (scope) {
    ALL_RESET_SCOPE -> R.string.settings_reset_all
    GLASS_RESET_SCOPE -> R.string.glass_effect_title
    DOWNLOAD_RESET_SCOPE -> R.string.downloads_title
    LISTEN_TOGETHER_RESET_SCOPE -> R.string.listen_together_title
    PLAYBACK_RESET_SCOPE -> R.string.common_playback_section_title
    PRIVACY_RESET_SCOPE -> R.string.settings_category_privacy
    REWIND_RESET_SCOPE -> R.string.rewind_settings_title
    else -> SettingsCategories.first { it.tab == scope }.labelRes
}

/** Reuses each category reset action and forwards restart requests to the settings page. */
@Composable
@AndroidOptIn(UnstableApi::class)
internal fun SettingsResetCard(
    scopes: List<Int>,
    target: String,
    onRestartRequired: () -> Unit = {},
    allowAllSettings: Boolean = true,
    dataResetAction: DataResetAction? = null,
    resetContent: @Composable (Int) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dataReset = dataResetAction ?: rememberDataResetAction(onPlayerRestartRequired = onRestartRequired)
    val resetting = remember { mutableStateOf(false) }
    val availableScopes = scopes.flatMap { if (it == 1) listOf(it, GLASS_RESET_SCOPE) else listOf(it) }
    val initialScope = resetScopeForTarget(target)?.takeIf { it in availableScopes || (allowAllSettings && it == ALL_RESET_SCOPE) }
    val open = rememberSaveable(target) { mutableStateOf(initialScope != null || target == SettingsResetChooserTarget) }
    val selectedScope = rememberSaveable(target) { mutableStateOf(initialScope) }
    val state = remember(open, selectedScope, resetting) { ResetSelection(open, selectedScope, resetting) }
    SettingsSectionCard(
        title = stringResource(R.string.settings_reset),
        groupTitleRes = R.string.settings_group_restore_defaults,
        icon = R.drawable.refresh,
        modifier = Modifier.testTag("settings.reset.card"),
        content = {
            OtherSettingsEntry(
                title = stringResource(R.string.settings_reset_choose_scope),
                text = stringResource(R.string.settings_reset_choose_scope_description),
                icon = R.drawable.refresh,
                modifier = Modifier.testTag("settings.reset.open"),
                onClick = {
                    state.selectedScope = null
                    state.open = true
                },
            )
        },
    )
    DialogPresence(target = ResetDialogStep(state.selectedScope).takeIf { state.open }) { step ->
        // Render the retained step until the shared dialog fade reaches its invisible midpoint.
        val scope = step.scope
        DialogFrame(
            onDismiss = {
                if (state.selectedScope == null) state.open = false else state.selectedScope = null
            },
            bodyPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            title = scope?.let { scope ->
                stringResource(resetScopeLabel(scope))
            } ?: stringResource(R.string.settings_reset),
            footer = {
                ResetFooter(scope, state) {
                    coroutineScope.resetAllSettings(context, state, onRestartRequired)
                }
            }
        ) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false)
                    .testTag("settings.reset.dialog").verticalScroll(rememberScrollState())
                    .padding(vertical = 24.dp)
            ) {
                when (scope) {
                    null -> ResetChooser(allowAllSettings, availableScopes, state)
                    ALL_RESET_SCOPE -> AllSettingsResetNotice()
                    DATA_RESET_SCOPE -> DataResetCard(dataReset)
                    else -> ScopedResetAction(scope, state, context, onRestartRequired, resetContent)
                }
            }
        }
    }
}

private class ResetSelection(
    open: MutableState<Boolean>,
    selectedScope: MutableState<Int?>,
    resetting: MutableState<Boolean>,
) {
    var open by open
    var selectedScope by selectedScope
    var resetting by resetting

    fun select(scope: Int) {
        if (open && selectedScope == null) selectedScope = scope
    }

    fun active(scope: Int): Boolean = open && selectedScope == scope
}

@Composable
private fun ResetFooter(
    scope: Int?,
    state: ResetSelection,
    onResetAll: () -> Unit,
) {
    ButtonRow(buttons = buildList {
        if (scope == ALL_RESET_SCOPE) {
            add(DialogButton(
                text = stringResource(R.string.settings_reset_all_confirm),
                danger = true,
                onClick = onResetAll,
            ))
        }
        if (scope != null) {
            add(DialogButton(
                text = stringResource(R.string.settings_reset_scope_back),
                onClick = { state.selectedScope = null },
            ))
        }
        add(DialogButton(
            text = stringResource(R.string.common_action_cancel),
            onClick = { state.open = false },
            danger = true,
        ))
    })
}

@AndroidOptIn(UnstableApi::class)
private fun CoroutineScope.resetAllSettings(
    context: Context,
    state: ResetSelection,
    onRestartRequired: () -> Unit,
) {
    if (!state.active(ALL_RESET_SCOPE) || state.resetting) return
    state.open = false
    state.resetting = true
    launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            applyResetDefaults(context, onRestartRequired)
        } finally {
            state.resetting = false
        }
    }
}

@AndroidOptIn(UnstableApi::class)
private suspend fun applyResetDefaults(context: Context, onRestartRequired: () -> Unit) {
    val profileId = getActiveProfile(context)
    val priorLimits = readStorageCacheLimits(context, profileId)
    var downloadLimitRetained = false
    if (applyAllSettingsDefaults(
            context,
            profileId = profileId,
            onDownloadLimitRetained = { downloadLimitRetained = true },
            onSettingsApplied = {
                if (hasPendingDataResetCacheMove(context, profileId) ||
                    readStorageCacheLimits(context, profileId).requiresAppRestart(priorLimits)
                ) {
                    RestartAppDialog.showDialog()
                } else {
                    onRestartRequired()
                }
            },
        )
    ) showDataResetFeedback(downloadLimitRetained)
}

@Composable
private fun AllSettingsResetNotice() {
    Text(
        text = stringResource(R.string.settings_reset_all_confirmation) + "\n\n" +
            stringResource(R.string.settings_reset_account_usage_notice) + "\n\n" +
            stringResource(R.string.settings_reset_profile_scope_notice) + "\n\n" +
            stringResource(R.string.settings_reset_listen_together_preservation_notice),
        color = colorPalette().text,
        style = typography().xs,
        modifier = Modifier.testTag("settings.reset.all.confirmation"),
    )
}

@Composable
private fun ResetChooser(
    allowAllSettings: Boolean,
    availableScopes: List<Int>,
    state: ResetSelection,
) {
    if (allowAllSettings) {
        OtherSettingsEntry(
            title = stringResource(R.string.settings_reset_all),
            text = stringResource(R.string.settings_reset_all_description),
            icon = R.drawable.refresh,
            modifier = Modifier.testTag("settings.reset.all.open"),
            onClick = { state.select(ALL_RESET_SCOPE) },
        )
    }
    availableScopes.forEach { tab ->
        val label = resetScopeLabel(tab)
        OtherSettingsEntry(
            title = stringResource(label),
            text = when (tab) {
                LISTEN_TOGETHER_RESET_SCOPE -> stringResource(R.string.settings_reset_listen_together_preservation_notice)
                DOWNLOAD_RESET_SCOPE, PLAYBACK_RESET_SCOPE, PRIVACY_RESET_SCOPE ->
                    stringResource(R.string.settings_restore_default_settings)
                else -> stringResource(R.string.settings_reset_scope, stringResource(label))
            },
            icon = R.drawable.refresh,
            modifier = Modifier.testTag("settings.reset.scope.$tab"),
            onClick = { state.select(tab) },
        )
    }
}

@Composable
private fun GuardedResetEntry(
    scope: Int,
    state: ResetSelection,
    description: Int,
    tag: String,
    onReset: () -> Unit,
) {
    SettingsResetEntry(
        scopeLabel = resetScopeLabel(scope),
        description = stringResource(description),
        modifier = Modifier.testTag(tag),
        onReset = {
            if (state.active(scope)) {
                onReset()
                Toaster.done()
            }
        },
    )
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun ScopedResetAction(
    scope: Int,
    state: ResetSelection,
    context: Context,
    onRestartRequired: () -> Unit,
    resetContent: @Composable (Int) -> Unit,
) {
    when (scope) {
        DOWNLOAD_RESET_SCOPE -> {
            GuardedResetEntry(scope, state, R.string.settings_restore_default_settings, "settings.reset.downloads.action") {
                applyDownloadDefaults(context)
            }
        }
        LISTEN_TOGETHER_RESET_SCOPE -> {
            GuardedResetEntry(scope, state, R.string.settings_reset_listen_together_preservation_notice, "settings.reset.listenTogether.action") {
                resetListenTogetherSettingsDefaults(context)
            }
        }
        PLAYBACK_RESET_SCOPE -> {
            GuardedResetEntry(scope, state, R.string.settings_reset_playback_description, "settings.reset.playback.action") {
                applyPlaybackDefaults(context)
                onRestartRequired()
            }
        }
        PRIVACY_RESET_SCOPE -> {
            GuardedResetEntry(scope, state, R.string.settings_restore_default_settings, "settings.reset.privacy.action") {
                applyPrivacyDefaults(context.preferences)
            }
        }
        REWIND_RESET_SCOPE -> {
            GuardedResetEntry(scope, state, R.string.settings_restore_default_settings, "settings.reset.rewind.action") {
                resetRewindSettingsDefaults(context)
            }
        }
        GLASS_RESET_SCOPE -> {
            val store = rememberGlassStore()
            GuardedResetEntry(scope, state, R.string.settings_reset_glass_appearance_description, "settings.reset.glass.action") {
                store.reset()
            }
        }
        else -> {
            CompositionLocalProvider(LocalSettingsResetRestart provides onRestartRequired) {
                resetContent(scope)
            }
        }
    }
}
