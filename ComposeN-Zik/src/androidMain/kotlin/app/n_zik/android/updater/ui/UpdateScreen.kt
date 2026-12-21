@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.updater.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.common.registry.UPDATER_CHANGELOG_TARGET
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.updater.models.CheckUpdateState
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.design.helpers.ui.bold
import app.n_zik.android.data.settings.checkBetaUpdatesKey
import app.n_zik.android.data.settings.checkUpdateStateKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.core.configuration.contentTranslationChoices
import app.n_zik.android.core.configuration.contentTranslationLanguage
import app.n_zik.android.data.settings.lastUpdateCheckKey
import app.n_zik.android.data.settings.otherLanguageAppUpdateKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary

@Composable
fun UpdateScreen(navController: NavController, settingsTarget: String = "") {
    UpdaterGlassScope { UpdateScreenContent(settingsTarget) }
}

@Composable
private fun UpdateScreenContent(settingsTarget: String) {
    val context = LocalContext.current
    val downloadState = if (BuildConfig.IS_AUTOUPDATE) {
        UpdateDownloadManager.downloadState.collectAsStateWithLifecycle().value
    } else UpdateDownloadManager.DownloadState.Idle
    val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)

    val checkUpdatePreference = rememberPreference(checkUpdateStateKey, CheckUpdateState.Enabled)
    // Beta builds enable the beta channel by default.
    val checkBetaPreference = rememberPreference(checkBetaUpdatesKey, Updater.isBetaFamily(BuildConfig.VERSION_NAME))

    // Ignore stale channel preferences for builds without auto-update.
    val (effectiveCheckState, effectiveCheckBeta) =
        Updater.effectiveUpdaterSettings(checkUpdatePreference.value, checkBetaPreference.value, BuildConfig.IS_AUTOUPDATE)
    LaunchedEffect(effectiveCheckState, effectiveCheckBeta) {
        Updater.reconcileUpdatePreferences(effectiveCheckState, effectiveCheckBeta)
    }

    var otherLanguageApp by rememberPreference(otherLanguageAppUpdateKey, Languages.System)
    val appLocale = Locale.getDefault()
    val appLang = appLocale.language
    val activeTranslateLang = remember(otherLanguageApp, appLocale) {
        if (otherLanguageApp != Languages.System) otherLanguageApp
        else contentTranslationLanguage(appLocale)
    }
    val changelogTranslationTarget = activeTranslateLang.changelogTranslationTarget
    var isTranslationActive by rememberPreference("updateTranslationActive", BuildConfig.IS_AUTOUPDATE && appLang != "en")
    var showLanguageDialog by remember { mutableStateOf(false) }

    val installPreparation = if (BuildConfig.IS_AUTOUPDATE) rememberUpdateInstallPreparation() else null

    // Preserve download results and any active download across screen exits.
    DisposableEffect(Unit) {
        onDispose {
            val currentState = UpdateDownloadManager.downloadState.value
            if (BuildConfig.IS_AUTOUPDATE && currentState is UpdateDownloadManager.DownloadState.Failed) {
                UpdateDownloadManager.resetFailure(currentState)
            }
        }
    }

    val currentVersion = BuildConfig.VERSION_NAME
    val release = Updater.githubRelease.takeIf { BuildConfig.IS_AUTOUPDATE }
    val noCompatibleRelease = BuildConfig.IS_AUTOUPDATE && Updater.noCompatibleRelease
    val newVersion = if (release != null) Updater.getDisplayVersion() else currentVersion
    val hasUpdate = release != null && Updater.availableRelease === release
    val isFoss = BuildConfig.BUILD_TYPE.equals("foss", ignoreCase = true)
    val currentLabel = Updater.flavorLabel(currentVersion, isFoss) ?: Updater.FlavorLabel(R.string.updates_build_release_label)
    val currentBuildTypeLabel = if (currentLabel.literal != null) currentLabel.literal
    else stringResource(currentLabel.resId) + if (currentLabel.append32) " 32" else ""
    val updateLabel = Updater.flavorLabel(newVersion, isFoss) ?: Updater.FlavorLabel(R.string.updates_build_release_label)
    val updateBuildTypeLabel = if (updateLabel.literal != null) updateLabel.literal
    else stringResource(updateLabel.resId) + if (updateLabel.append32) " 32" else ""
    // Selection can clear after a failed re-check while the last APK remains cached.
    val fileSize = if (hasUpdate) try { Updater.build.readableSize } catch (_: Exception) { "" } else ""

    val footerBackdrop = rememberLayerBackdrop()
    val updaterGlass = rememberGlassSettings()
    val captureFooterBackdrop = updaterGlass.usesGlassMaterial(GlassArea.SettingsCards) &&
        glassContentCaptureEnabled(updaterGlass)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colorPalette().background0,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            UpdaterFooter(
                backdrop = footerBackdrop.takeIf { captureFooterBackdrop },
                singleDownloadSurface = updaterGlass.usesSingleUpdaterDownloadSurface(),
                downloadState = downloadState,
                autoUpdateEnabled = BuildConfig.IS_AUTOUPDATE,
                release = release,
                hasUpdate = hasUpdate,
                currentVersion = currentVersion,
                currentBuildTypeLabel = currentBuildTypeLabel,
                fileSize = fileSize,
                effectiveCheckBeta = effectiveCheckBeta,
                onDownloadFailed = { state ->
                    Toaster.e(state.error)
                    UpdateDownloadManager.resetFailure(state)
                },
                onInstall = { installPreparation?.request(it) },
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize()
            .then(if (captureFooterBackdrop) Modifier.layerBackdrop(footerBackdrop) else Modifier)) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(rememberPageChromeContentPadding(base = paddingValues))
            ) {

                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(animationSpec = tween(600)) + scaleIn(
                        animationSpec = tween(600),
                        initialScale = 0.8f
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                    ) {
                        UpdaterCard(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = surfaceColor(colorPalette().background1)
                            ),
                            shape = uiRoundnessShape(),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                UpdaterOptions(
                                    context = context,
                                    settingsTarget = settingsTarget,
                                    checkUpdatePreference = checkUpdatePreference,
                                    checkBetaPreference = checkBetaPreference,
                                    effectiveCheckState = effectiveCheckState,
                                    effectiveCheckBeta = effectiveCheckBeta,
                                    otherLanguageApp = otherLanguageApp,
                                    downloadState = downloadState,
                                    onShowLanguageDialog = { showLanguageDialog = true },
                                )

                                DialogPresence(visible = showLanguageDialog) {
                                    ValueSelectorDialog(
                                        title = stringResource(R.string.common_translation_title),
                                        selectedValue = otherLanguageApp,
                                        onValueSelected = {
                                            val changed = otherLanguageApp != it
                                            otherLanguageApp = it
                                            isTranslationActive = it.translatorLanguage != Language.ENGLISH
                                            if (changed) Toaster.done()
                                            showLanguageDialog = false
                                        },
                                        valueText = { it.text },
                                        values = contentTranslationChoices,
                                        onDismiss = { showLanguageDialog = false }
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp, bottom = 32.dp, start = 16.dp, end = 16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val isReinstalling = downloadState !is UpdateDownloadManager.DownloadState.Idle && UpdateDownloadManager.downloadingVersion == currentVersion
                                    if (hasUpdate || isReinstalling) {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(uiRoundnessShape())
                                                .iconBadgeBackground(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape()),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(if (isReinstalling) R.drawable.download else R.drawable.arrow_up),
                                                contentDescription = null,
                                                tint = colorPalette().accent,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        BasicText(
                                            text = if (isReinstalling) stringResource(R.string.updates_reinstalling_status) else stringResource(R.string.updates_channel_available_format, updateBuildTypeLabel),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().l.bold.copy(color = colorPalette().text, textAlign = TextAlign.Center)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        BasicText(
                                            text = if (isReinstalling) currentVersion else newVersion,
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.copy(color = colorPalette().textSecondary, textAlign = TextAlign.Center)
                                        )
                                        if (fileSize.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            BasicText(
                                                text = stringResource(R.string.updates_file_size, fileSize),
                                                style = typography().xs.copy(color = colorPalette().textSecondary)
                                            )
                                        }
                                    } else if (release != null || noCompatibleRelease) {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(uiRoundnessShape())
                                                .iconBadgeBackground(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape()),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.checkmark),
                                                contentDescription = null,
                                                tint = colorPalette().accent,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        BasicText(
                                            text = stringResource(
                                                if (noCompatibleRelease) R.string.updates_no_update_available else R.string.updates_up_to_date,
                                            ),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().l.bold.copy(color = colorPalette().text, textAlign = TextAlign.Center)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        BasicText(
                                            text = stringResource(R.string.updates_current_version_format, currentVersion),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.copy(color = colorPalette().textSecondary, textAlign = TextAlign.Center)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(uiRoundnessShape())
                                                .iconBadgeBackground(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape()),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.information),
                                                contentDescription = null,
                                                tint = colorPalette().accent,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        BasicText(
                                            text = BuildConfig.APP_NAME,
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().l.bold.copy(color = colorPalette().text, textAlign = TextAlign.Center)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val stateStr = when(effectiveCheckState) {
                                            CheckUpdateState.Enabled -> stringResource(R.string.updates_check_mode_enabled_status)
                                            CheckUpdateState.Ask -> stringResource(R.string.updates_check_mode_ask_status)
                                            CheckUpdateState.Disabled -> stringResource(R.string.updates_check_mode_disabled_status)
                                        }
                                        BasicText(
                                            text = stringResource(
                                                R.string.updates_version_and_status,
                                                stringResource(R.string.updates_current_version_format, currentVersion),
                                                stateStr,
                                            ),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.copy(color = colorPalette().textSecondary, textAlign = TextAlign.Center)
                                        )
                                    }
                                    if (BuildConfig.IS_AUTOUPDATE) {
                                        val lastCheckTime by rememberPreference(lastUpdateCheckKey, 0L)
                                        val sdf = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
                                        val lastCheckStr = if (lastCheckTime > 0) sdf.format(Date(lastCheckTime)) else stringResource(R.string.updates_never_checked)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        BasicText(
                                            text = if (lastCheckTime > 0) stringResource(R.string.updates_last_check_format, lastCheckStr) else stringResource(R.string.updates_never_checked),
                                            style = typography().xxs.secondary.copy(color = colorPalette().textSecondary.copy(alpha = 0.7f))
                                        )
                                    } else {
                                        BasicText(
                                            text = stringResource(R.string.updates_manual_update_install_source_message),
                                            modifier = Modifier.padding(top = 8.dp),
                                            style = typography().xxs.secondary.copy(textAlign = TextAlign.Center),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val changelogRequester = remember { BringIntoViewRequester() }
                var changelogPlaced by remember { mutableStateOf(false) }
                var changelogTargetHandled by rememberSaveable(settingsTarget) { mutableStateOf(false) }
                val targetChangelog = settingsTarget == UPDATER_CHANGELOG_TARGET && !changelogTargetHandled
                LaunchedEffect(targetChangelog, changelogPlaced) {
                    if (targetChangelog && changelogPlaced) {
                        changelogRequester.bringIntoView()
                        changelogTargetHandled = true
                    }
                }
                UpdaterReleaseNotes(
                    headerModifier = if (targetChangelog) Modifier
                        .bringIntoViewRequester(changelogRequester)
                        .onGloballyPositioned { changelogPlaced = it.size.height > 0 }
                    else Modifier,
                    isReinstalling = downloadState !is UpdateDownloadManager.DownloadState.Idle &&
                        UpdateDownloadManager.downloadingVersion == currentVersion,
                    hasUpdate = hasUpdate,
                    currentVersion = currentVersion,
                    newVersion = newVersion,
                    colorPaletteMode = colorPaletteMode,
                    isTranslationActive = isTranslationActive,
                    changelogTranslationTarget = changelogTranslationTarget,
                    onToggleTranslation = { isTranslationActive = !isTranslationActive },
                    onChooseTranslationLanguage = { showLanguageDialog = true },
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        if (installPreparation != null) {
            UpdateInstallPreparationDialogs(installPreparation)
        }
    }
}

/** Clears update APKs on the caller's data dispatcher. */
internal suspend fun clearUpdateCache(context: Context): Boolean =
    UpdateDownloadManager.clearCache(context)
