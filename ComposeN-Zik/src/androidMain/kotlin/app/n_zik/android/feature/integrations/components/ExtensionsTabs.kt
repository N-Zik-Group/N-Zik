package app.n_zik.android.feature.integrations.components

import android.content.Context
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.buttons.UiButton
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.integration.downloadable.native.FfmpegModule
import app.n_zik.android.integration.downloadable.catalog.ModuleCatalog
import app.n_zik.android.integration.downloadable.catalog.ModuleDefinition
import app.n_zik.android.integration.downloadable.ModuleManager
import app.n_zik.android.integration.downloadable.source.ModuleRemoteProbe
import app.n_zik.android.integration.downloadable.catalog.ModuleState
import app.n_zik.android.integration.downloadable.catalog.ModuleUpdateStatus
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_SIZE_NORMAL
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_STROKE_WIDTH
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.design.helpers.ui.semiBold

/** Shows installed modules and their update status. */
@Composable
internal fun InstalledTab(
    states: Map<String, ModuleState>,
    onCancelUpdate: (String) -> Unit,
    onUninstall: (ModuleDefinition) -> Unit,
    onInfo: (ModuleDefinition, String) -> Unit,
) {
    val palette = colorPalette()
    val modules = ModuleCatalog.all.map { def ->
        key(def.id) { def to rememberModuleUi(def) }
    }
    val installed = modules.filter { (def, module) ->
        when (states[def.id]) {
            ModuleState.READY, is ModuleState.UPDATING -> true
            ModuleState.NOT_DOWNLOADED, is ModuleState.FAILED ->
                module.update != null && module.update != ModuleUpdateStatus.NotInstalled
            else -> false
        }
    }

    ShimmerSlot(installed.isEmpty() && modules.any { (def, module) -> def.id !in states || module.update == null }, placeholder = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp),
            contentAlignment = Alignment.Center,
        ) {
            ItemTextPlaceholder(null, typography().xs, width = 0.44f)
        }
    }) {
        Column {
            if (installed.isEmpty()) Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = stringResource(R.string.modules_nothing_installed),
                    style = typography().xs.copy(color = palette.textSecondary),
                )
            }
            installed.forEach { (def, module) ->
                key(def.id) {
                    InstalledModuleCard(def, module, states[def.id], onCancelUpdate, onUninstall, onInfo)
                }
            }
        }
    }
}

/** One installed module: the settings card with its version, size and actions. */
@Composable
private fun InstalledModuleCard(
    def: ModuleDefinition,
    module: ModuleUi,
    state: ModuleState?,
    onCancelUpdate: (String) -> Unit,
    onUninstall: (ModuleDefinition) -> Unit,
    onInfo: (ModuleDefinition, String) -> Unit,
) {
    val context = LocalContext.current
    val update = module.update as? ModuleUpdateStatus.UpdateAvailable
    val installedVersion = update?.installedVersion ?: def.version

    SettingsSectionCard(
        title = context.getString(def.displayNameRes),
        icon = R.drawable.extension,
        description = context.getString(def.descriptionRes),
        content = {
            ModuleInfoRow(stringResource(R.string.modules_version), installedVersion)
            ModuleInfoRow(stringResource(R.string.modules_size), module.sizeText)
            if (state is ModuleState.UPDATING) {
                DownloadingSettingsEntry(
                    title = stringResource(R.string.modules_updating),
                    progress = state.progress,
                    onCancel = { onCancelUpdate(def.id) },
                )
            } else if (update != null) {
                val failed = state as? ModuleState.FAILED
                if (failed != null) Text(failed.message)
                OtherSettingsEntry(
                    title = stringResource(if (failed != null) R.string.modules_retry else R.string.common_action_update),
                    text = stringResource(
                        R.string.modules_update_available_body,
                        update.installedVersion,
                        def.version,
                    ),
                    icon = R.drawable.update,
                    onClick = module.startDownload,
                )
            }
            OtherSettingsEntry(
                title = stringResource(R.string.modules_info),
                text = "",
                icon = R.drawable.information,
                onClick = { onInfo(def, installedVersion) },
            )
            if (state !is ModuleState.UPDATING) {
                OtherSettingsEntry(
                    title = stringResource(R.string.modules_uninstall),
                    text = "",
                    icon = R.drawable.trash,
                    onClick = { onUninstall(def) },
                )
            }
        },
    )
}

/** Shows the catalog and download availability. */
@Composable
internal fun MarketplaceTab(
    states: Map<String, ModuleState>,
    scope: CoroutineScope,
    manager: ModuleManager,
    onInfo: (ModuleDefinition) -> Unit,
) {
    ModuleCatalog.all.forEach { def ->
        MarketplaceModuleCard(def, states[def.id], scope, manager, onInfo)
    }
}

@Composable
private fun MarketplaceModuleCard(
    def: ModuleDefinition,
    state: ModuleState?,
    scope: CoroutineScope,
    manager: ModuleManager,
    onInfo: (ModuleDefinition) -> Unit,
) {
    val context = LocalContext.current
    val available = Build.SUPPORTED_ABIS.any { it in def.abis }
    // Real remote size from a lightweight HEAD probe (a few bytes), falling back
    // to the pinned catalog size when the URL is unreachable
    val remoteSize by produceState<Long?>(null) {
        value = ModuleRemoteProbe.remoteSizeBytes(def.downloadUrl)
    }

    SettingsSectionCard(
        title = context.getString(def.displayNameRes),
        icon = R.drawable.extension,
        description = context.getString(def.descriptionRes),
        content = {
            ModuleInfoRow(stringResource(R.string.modules_version), def.version)
            ModuleInfoRow(stringResource(R.string.modules_size), formatBytes(context, remoteSize ?: def.downloadSizeBytes))

            OtherSettingsEntry(
                title = stringResource(R.string.modules_info),
                text = "",
                icon = R.drawable.information,
                onClick = { onInfo(def) },
            )

            if (!available) {
                DisabledSettingsEntry(
                    title = stringResource(R.string.modules_download),
                    text = stringResource(R.string.modules_not_available_arch),
                    icon = R.drawable.download,
                )
                return@SettingsSectionCard
            }
            ShimmerSlot(state == null, placeholder = {
                OtherSettingsEntry(
                    title = stringResource(R.string.modules_download),
                    text = "",
                    icon = R.drawable.download,
                    shimmer = true,
                    onClick = {},
                )
            }) {
                when (state) {
                    null -> Unit
                    ModuleState.NOT_DOWNLOADED -> OtherSettingsEntry(
                        title = stringResource(R.string.modules_download),
                        text = "",
                        icon = R.drawable.download,
                        onClick = { scope.launch { manager.ensureReady(def) } },
                    )

                    is ModuleState.FAILED -> Column {
                        Text(state.message)
                        UiButton(
                            onClick = { scope.launch { manager.ensureReady(def) } },
                        ) {
                            Text(stringResource(R.string.modules_retry))
                        }
                    }

                    ModuleState.READY -> DisabledSettingsEntry(
                        title = stringResource(R.string.modules_already_installed),
                        text = "",
                        icon = R.drawable.download,
                    )

                    is ModuleState.DOWNLOADING -> DownloadingSettingsEntry(
                        title = stringResource(R.string.modules_downloading),
                        progress = state.progress,
                        onCancel = { manager.cancelDownload(def.id) },
                    )

                    is ModuleState.UPDATING -> DownloadingSettingsEntry(
                        title = stringResource(R.string.modules_updating),
                        progress = state.progress,
                        onCancel = { manager.cancelDownload(def.id) },
                    )
                }
            }
        },
    )
}

/** Live per-module update state + actions for the Installed card (off-Main collection, see [FfmpegModule] KDoc). */
class ModuleUi(
    val update: ModuleUpdateStatus?,
    val sizeText: String,
    val startDownload: () -> Unit,
)

@Composable
fun rememberModuleUi(def: ModuleDefinition): ModuleUi {
    val context = LocalContext.current
    val manager = FfmpegModule.manager
    // Fire-and-forget (deliberately never cancelled): a download keeps running
    // after the sheet leaves the composition
    val scope = remember { NzikDispatchers.fireAndForget(NzikDispatchers.UI) }

    val states by manager.states.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)

    // Byte progress does not change the installed files.
    val phase = states[def.id]?.javaClass
    val update by produceState<ModuleUpdateStatus?>(null, def, phase) {
        value = withContext(NzikDispatchers.DATA) { manager.checkForUpdate(def) }
    }
    val installedSize by produceState<Long?>(null, def, phase) {
        value = withContext(NzikDispatchers.DATA) { manager.installedSize(def) }
    }

    return ModuleUi(
        update = update,
        sizeText = formatBytes(context, installedSize ?: def.downloadSizeBytes),
        startDownload = { scope.launch { manager.ensureReady(def) } },
    )
}

/** Keeps progress and cancellation in the same row. */
@Composable
private fun DownloadingSettingsEntry(
    title: String,
    progress: Float?,
    onCancel: () -> Unit,
) {
    val palette = colorPalette()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(uiRoundnessShape()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .iconBadgeBackground(
                        color = palette.accent.copy(alpha = 0.1f),
                        shape = uiRoundnessShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (progress != null) {
                    CircularWavyProgressIndicator(
                        progress = { progress },
                        color = palette.accent,
                        trackColor = palette.textDisabled,
                        modifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_NORMAL.dp),
                        stroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                        trackStroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                    )
                } else {
                    CircularWavyProgressIndicator(
                        color = palette.accent,
                        trackColor = palette.textDisabled,
                        modifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_NORMAL.dp),
                        stroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                        trackStroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = typography().s.semiBold.copy(color = palette.text),
                )
                if (progress != null && progress > 0.01f) {
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        text = percentLabel((progress * 100).toInt()),
                        style = typography().xs.copy(color = palette.textSecondary),
                    )
                }
            }
            UiTextButton(onClick = onCancel) {
                Text(stringResource(R.string.common_action_cancel))
            }
        }
    }
}

/** Displays an unavailable action with the settings row geometry. */
@Composable
private fun DisabledSettingsEntry(
    title: String,
    text: String,
    icon: Int,
) {
    val palette = colorPalette()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .iconBadgeBackground(
                        color = palette.accent.copy(alpha = 0.1f),
                        shape = uiRoundnessShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    tint = palette.textDisabled,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = typography().s.semiBold.copy(color = palette.textDisabled),
                )
                if (text.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        text = text,
                        style = typography().xs.copy(color = palette.textDisabled),
                    )
                }
            }
        }
    }
}

/** Label + value info row inside a module card. */
@Composable
private fun ModuleInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        BasicText(
            text = label,
            style = typography().xs.copy(fontWeight = FontWeight.SemiBold, color = colorPalette().textSecondary),
            modifier = Modifier.padding(end = 8.dp),
        )
        BasicText(
            text = value,
            style = typography().xs.copy(fontWeight = FontWeight.SemiBold, color = colorPalette().text),
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun formatBytes(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes)
