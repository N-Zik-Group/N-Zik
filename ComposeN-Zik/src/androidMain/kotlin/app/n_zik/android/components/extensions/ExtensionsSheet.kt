package app.n_zik.android.components.extensions

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.components.glass.menu.SampledMenuSheet
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.modules.FfmpegModule
import app.n_zik.android.modules.ModuleCatalog
import app.n_zik.android.modules.ModuleDefinition
import app.n_zik.android.modules.ModuleRemoteProbe
import app.n_zik.android.modules.ModuleState
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

private const val TAG = "ExtensionsSheet"

private data class ModuleInfoRequest(
    val definition: ModuleDefinition,
    val marketplace: Boolean,
    val installedVersion: String? = null,
)

/** Opens the installed modules and extension marketplace. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val manager = FfmpegModule.manager
    // Fire-and-forget (deliberately never cancelled): a download keeps running
    // after the sheet leaves the composition
    val scope = remember { NzikDispatchers.fireAndForget(NzikDispatchers.UI) }
    val states by manager.states.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)

    // Fallback for modules the manager never reported (fresh process with a
    // verified module on disk): computed once, off Main. Map.plus gives the
    // SECOND operand precedence, so the live states must come last: with
    // "states + initial" the stale sheet-open snapshot would shadow every
    // download/uninstall until the sheet is reopened.
    var initial by remember { mutableStateOf<Map<String, ModuleState>>(emptyMap()) }
    LaunchedEffect(manager) {
        initial = withContext(NzikDispatchers.DATA) {
            ModuleCatalog.all.associate { def -> def.id to manager.stateOf(def) }
        }
    }
    val effectiveStates: Map<String, ModuleState> = initial + states

    var selectedTab by remember { mutableIntStateOf(0) }
    var uninstallTarget by remember { mutableStateOf<ModuleDefinition?>(null) }
    // The Info source follows the tab where the entry was tapped.
    var infoTarget by remember { mutableStateOf<ModuleInfoRequest?>(null) }
    // Opens exactly like the Maintenance sheet: transparent container, top-only
    // shape, statusBarsPadding, skipPartiallyExpanded = false
    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismissRequest,
        modifier = modifier.statusBarsPadding(),
        containerColor = Color.Transparent,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        partiallyExpanded = true,
        shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
            RoundedCornerShape(
                topStart = it.topStart,
                topEnd = it.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        } ?: uiRoundnessShape(),
    ) {
        DialogPresence(target = infoTarget) { request ->
            key(request) {
                val text by produceState<String?>(null) {
                    value = try {
                        withContext(NzikDispatchers.DATA) {
                            val installedVersion = request.installedVersion
                            when {
                                request.marketplace -> remoteModuleInfo(context, request.definition)
                                installedVersion != null && installedVersion != request.definition.version ->
                                    "${context.getString(R.string.modules_version)}: $installedVersion"
                                else -> FfmpegModule.fetchVersionInfo()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag(TAG).e(error, "Could not fetch the module information")
                        context.getString(R.string.modules_load_failed)
                    }
                }
                ModuleInfoDialog(
                    title = stringResource(request.definition.displayNameRes),
                    content = text,
                    loadingText = if (request.marketplace && text == null) {
                        formatModuleInfo(context, request.definition, request.definition.downloadSizeBytes)
                    } else null,
                    onDismiss = { infoTarget = null },
                )
            }
        }

        DialogPresence(target = uninstallTarget) { uninstallPayload ->
            ConfirmationDialog(
                title = stringResource(R.string.modules_uninstall),
                confirmText = stringResource(R.string.modules_uninstall),
                text = stringResource(R.string.modules_uninstall_confirm),
                onDismiss = { uninstallTarget = null },
                onConfirm = {
                    val def = uninstallPayload
                    uninstallTarget = null
                    def?.let { scope.launch { manager.uninstall(it) } }
                },
            )
        }

        ListMenu.Menu(title = stringResource(R.string.modules_title)) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                divider = {},
                edgePadding = 8.dp,
                indicator = { tabPositions ->
                    if (selectedTab < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = colorPalette().accent,
                        )
                    }
                },
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.modules_tab_installed)) },
                    selectedContentColor = colorPalette().accent,
                    unselectedContentColor = colorPalette().textSecondary,
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.modules_tab_marketplace)) },
                    selectedContentColor = colorPalette().accent,
                    unselectedContentColor = colorPalette().textSecondary,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> InstalledTab(
                    states = effectiveStates,
                    onCancelUpdate = manager::cancelDownload,
                    onUninstall = { def -> uninstallTarget = def },
                    onInfo = { def, version -> infoTarget = ModuleInfoRequest(def, marketplace = false, installedVersion = version) },
                )

                else -> MarketplaceTab(
                    states = effectiveStates,
                    scope = scope,
                    manager = manager,
                    onInfo = { def -> infoTarget = ModuleInfoRequest(def, marketplace = true) },
                )
            }
        }
    }
}

/** Falls back to the catalog size when the remote size is unavailable. */
private suspend fun remoteModuleInfo(context: Context, def: ModuleDefinition): String =
    formatModuleInfo(context, def, ModuleRemoteProbe.remoteSizeBytes(def.downloadUrl) ?: def.downloadSizeBytes)

private fun formatModuleInfo(context: Context, def: ModuleDefinition, size: Long): String {
    val availableAbis = Build.SUPPORTED_ABIS.filter { it in def.abis }
    val abi = availableAbis.firstOrNull() ?: def.abis.first()
    return buildList {
        add("${context.getString(R.string.modules_version)}: ${def.version}")
        add("${context.getString(R.string.modules_size)}: ${formatBytes(context, size)}")
        add("${context.getString(R.string.modules_abi)}: ${def.abis.joinToString(", ")}")
        if (availableAbis.isEmpty()) {
            add(context.getString(R.string.modules_not_available_arch))
        }
        add(context.getString(R.string.modules_bundled_libraries))
        def.soFiles.getValue(abi).forEach { add("  $it") }
    }.joinToString("\n")
}
