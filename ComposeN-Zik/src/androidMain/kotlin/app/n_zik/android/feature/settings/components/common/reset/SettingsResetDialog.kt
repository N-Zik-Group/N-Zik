package app.n_zik.android.feature.settings.components.common.reset

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.policy.rememberGlassStore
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
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences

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
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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
    var resetting by remember { mutableStateOf(false) }
    val availableScopes = scopes.flatMap { if (it == 1) listOf(it, GLASS_RESET_SCOPE) else listOf(it) }
    val initialScope = resetScopeForTarget(target)?.takeIf { it in availableScopes || (allowAllSettings && it == ALL_RESET_SCOPE) }
    var open by rememberSaveable(target) { mutableStateOf(initialScope != null || target == SettingsResetChooserTarget) }
    var selectedScope by rememberSaveable(target) { mutableStateOf(initialScope) }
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
                onClick = { selectedScope = null; open = true },
            )
        },
    )
    DialogPresence(target = ResetDialogStep(selectedScope).takeIf { open }) { step ->
        // Render the retained step until the shared dialog fade reaches its invisible midpoint.
        val scope = step.scope
        DialogFrame(
            onDismiss = {
                if (selectedScope == null) open = false else selectedScope = null
            },
            bodyPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            title = scope?.let { scope ->
                stringResource(resetScopeLabel(scope))
            } ?: stringResource(R.string.settings_reset),
            footer = {
                ButtonRow(buttons = buildList {
                    if (scope == ALL_RESET_SCOPE) {
                        add(DialogButton(
                            text = stringResource(R.string.settings_reset_all_confirm),
                            danger = true,
                            onClick = {
                                if (open && selectedScope == ALL_RESET_SCOPE && !resetting) {
                                    open = false
                                    resetting = true
                                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        try {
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
                                        } finally {
                                            resetting = false
                                        }
                                    }
                                }
                            },
                        ))
                    }
                    if (scope != null) {
                        add(DialogButton(
                            text = stringResource(R.string.settings_reset_scope_back),
                            onClick = { selectedScope = null },
                        ))
                    }
                    add(DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = { open = false },
                        danger = true,
                    ))
                })
            }
        ) {
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false)
                    .testTag("settings.reset.dialog").verticalScroll(rememberScrollState())
                    .padding(vertical = 24.dp)
            ) {
                if (scope == null) {
                    if (allowAllSettings) {
                        OtherSettingsEntry(
                            title = stringResource(R.string.settings_reset_all),
                            text = stringResource(R.string.settings_reset_all_description),
                            icon = R.drawable.refresh,
                            modifier = Modifier.testTag("settings.reset.all.open"),
                            onClick = { if (open && selectedScope == null) selectedScope = ALL_RESET_SCOPE },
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
                            onClick = { if (open && selectedScope == null) selectedScope = tab },
                        )
                    }
                } else if (scope == ALL_RESET_SCOPE) {
                    Text(
                        text = stringResource(R.string.settings_reset_all_confirmation) + "\n\n" +
                            stringResource(R.string.settings_reset_account_usage_notice) + "\n\n" +
                            stringResource(R.string.settings_reset_profile_scope_notice) + "\n\n" +
                            stringResource(R.string.settings_reset_listen_together_preservation_notice),
                        color = colorPalette().text,
                        style = typography().xs,
                        modifier = Modifier.testTag("settings.reset.all.confirmation"),
                    )
                } else if (scope == DATA_RESET_SCOPE) {
                    DataResetCard(dataReset)
                } else if (scope == DOWNLOAD_RESET_SCOPE) {
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(DOWNLOAD_RESET_SCOPE),
                        description = stringResource(R.string.settings_restore_default_settings),
                        modifier = Modifier.testTag("settings.reset.downloads.action"),
                        onReset = {
                            if (open && selectedScope == DOWNLOAD_RESET_SCOPE) {
                                applyDownloadDefaults(context)
                                Toaster.done()
                            }
                        },
                    )
                } else if (scope == LISTEN_TOGETHER_RESET_SCOPE) {
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(LISTEN_TOGETHER_RESET_SCOPE),
                        description = stringResource(R.string.settings_reset_listen_together_preservation_notice),
                        modifier = Modifier.testTag("settings.reset.listenTogether.action"),
                        onReset = {
                            if (open && selectedScope == LISTEN_TOGETHER_RESET_SCOPE) {
                                resetListenTogetherSettingsDefaults(context)
                                Toaster.done()
                            }
                        },
                    )
                } else if (scope == PLAYBACK_RESET_SCOPE) {
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(PLAYBACK_RESET_SCOPE),
                        description = stringResource(R.string.settings_reset_playback_description),
                        modifier = Modifier.testTag("settings.reset.playback.action"),
                        onReset = {
                            if (open && selectedScope == PLAYBACK_RESET_SCOPE) {
                                applyPlaybackDefaults(context)
                                onRestartRequired()
                                Toaster.done()
                            }
                        },
                    )
                } else if (scope == PRIVACY_RESET_SCOPE) {
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(PRIVACY_RESET_SCOPE),
                        description = stringResource(R.string.settings_restore_default_settings),
                        modifier = Modifier.testTag("settings.reset.privacy.action"),
                        onReset = {
                            if (open && selectedScope == PRIVACY_RESET_SCOPE) {
                                applyPrivacyDefaults(context.preferences)
                                Toaster.done()
                            }
                        },
                    )
                } else if (scope == REWIND_RESET_SCOPE) {
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(REWIND_RESET_SCOPE),
                        description = stringResource(R.string.settings_restore_default_settings),
                        modifier = Modifier.testTag("settings.reset.rewind.action"),
                        onReset = {
                            if (open && selectedScope == REWIND_RESET_SCOPE) {
                                resetRewindSettingsDefaults(context)
                                Toaster.done()
                            }
                        },
                    )
                } else if (scope == GLASS_RESET_SCOPE) {
                    val store = rememberGlassStore()
                    SettingsResetEntry(
                        scopeLabel = resetScopeLabel(GLASS_RESET_SCOPE),
                        description = stringResource(R.string.settings_reset_glass_appearance_description),
                        modifier = Modifier.testTag("settings.reset.glass.action"),
                        onReset = {
                            if (open && selectedScope == GLASS_RESET_SCOPE) {
                                store.reset()
                                Toaster.done()
                            }
                        },
                    )
                } else {
                    CompositionLocalProvider(LocalSettingsResetRestart provides onRestartRequired) {
                        resetContent(scope)
                    }
                }
            }
        }
    }
}
