package app.n_zik.android.feature.settings.components.data.space

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileDisplayName
import app.n_zik.android.data.profiles.preferences.resolveProfileDisplayName
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.controls.GlassCustomChip
import app.n_zik.android.design.menu.entries.menuPageInteraction
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionHeaderIcon
import app.n_zik.android.feature.settings.components.common.controls.settingsCardAlignedInset
import app.n_zik.android.feature.settings.components.common.controls.settingsEntryEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsEntryExit
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsStorageSelection
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsStorageSelectionSaver
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.data.backup.DataAutoBackupCard
import app.n_zik.android.feature.settings.components.data.cleanup.DataStorageCleanup
import app.n_zik.android.feature.settings.components.data.cleanup.storageCleanupRevision
import app.n_zik.android.feature.settings.components.other.OtherOnDeviceCard
import app.n_zik.android.feature.settings.dialog.shared.SettingsDialogTabRow

@Composable
private fun rememberScreenInteractive(context: Context): Boolean {
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var interactive by remember(power) { mutableStateOf(power.isInteractive) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                interactive = power.isInteractive
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        interactive = power.isInteractive
        onDispose { context.unregisterReceiver(receiver) }
    }
    return interactive
}

private data class StorageSummaryScope(val ready: Boolean, val profile: ProfileStorageIdentity?)
private enum class StorageDialog { INFO, VOLUMES }

@UnstableApi
@Composable
internal fun DataStorageCard(
    search: Search,
    requestPlayerRestart: () -> Unit,
    measure: suspend (Context) -> StorageBreakdown? = ::measureStorage,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val interactive = rememberScreenInteractive(appContext)
    var breakdown by remember(appContext) { mutableStateOf<StorageBreakdown?>(null) }
    val cleanupRevision by storageCleanupRevision.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    var storageDialog by remember { mutableStateOf<StorageDialog?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    val storageSelection = LocalSettingsStorageSelection.current
        ?: rememberSaveable(stateSaver = SettingsStorageSelectionSaver) { mutableStateOf<ProfileStorageIdentity?>(null) }
    var selectedProfile by storageSelection
    val searchProfile = LocalSettingsTargets.current?.storageProfileTarget
    var appliedSearchProfile by remember { mutableStateOf<ProfileStorageIdentity?>(null) }
    val pageQuery = search.inputValue
    val pageEntryTargets = remember(context, pageQuery) {
        if (pageQuery.isBlank()) emptySet() else searchSettingsEntries(context, pageQuery).map { it.id }.toSet()
    }
    // Search already verified its profile. Keep the matching tab and controls available
    // while disk measurement runs, without treating the pending profile as measured.
    val profiles = breakdown?.profiles.orEmpty()
    val profileTabs = storageProfileTabs(context, breakdown, searchProfile)
    val cacheTarget = profileTabs.firstOrNull { (identity) -> identity == selectedProfile }?.first
    val selected = profiles.firstOrNull { it.identity == cacheTarget }
    val additionalVolumes = breakdown?.otherVolumes.orEmpty().filter { it.hasAppFilesFor(selected?.identity) }
    val summaryScope = StorageSummaryScope(breakdown != null, cacheTarget)
    LaunchedEffect(searchProfile) {
        if (searchProfile != null) selectedProfile = searchProfile
        appliedSearchProfile = searchProfile
    }
    LaunchedEffect(pageQuery) {
        selectSearchProfile(context, pageQuery, storageSelection, searchProfile, pageEntryTargets)
    }
    LaunchedEffect(breakdown, selectedProfile) {
        if (breakdown != null && selectedProfile != null && selected == null) selectedProfile = null
    }
    LaunchedEffect(appContext, lifecycle, interactive, cleanupRevision, measure) {
        if (interactive) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            storageSamples { measure(appContext) }.collect { sample ->
                unavailable = sample == null
                if (sample != null) breakdown = sample
            }
        }
    }

    Column {
        SettingsSectionCard(
            modifier = Modifier.testTag("data.card.storage"),
            title = stringResource(R.string.storage_breakdown_title),
            icon = R.drawable.folder,
            headerAction = {
                SettingsSectionHeaderIcon(
                    onClick = { storageDialog = StorageDialog.INFO },
                    icon = R.drawable.information,
                    contentDescription = stringResource(R.string.storage_breakdown_info_title),
                    modifier = Modifier.testTag("data.storage.info"),
                )
            },
            content = {
                Box(Modifier.fillMaxWidth().settingsCardAlignedInset()) {
                    SettingsDialogTabRow(
                        labels = listOf(stringResource(R.string.storage_breakdown_tab_total)) + profileTabs.map { it.second },
                        selectedTabIndex = profileTabs.indexOfFirst { it.first == cacheTarget } + 1,
                        containerTestTag = "data.storage.tabs",
                        onTabSelected = { index -> selectedProfile = profileTabs.getOrNull(index - 1)?.first },
                        equalWidthWhenFitting = true,
                        followNestedTarget = false,
                    )
                }
                StorageSummary(unavailable, breakdown, summaryScope)
                AdditionalStorageVolumes(additionalVolumes.size) { storageDialog = StorageDialog.VOLUMES }
                StorageSeparationPending(profiles, selected)
                StorageScopeCleanup(
                    breakdown = breakdown,
                    selected = selected,
                    selectedProfile = selectedProfile,
                    appliedSearchProfile = appliedSearchProfile,
                    searchProfile = searchProfile,
                )
            },
        )
        if (cacheTarget != null) key(cacheTarget) {
            DataCacheCard(search, requestPlayerRestart, cacheTarget, searchEntryIds = pageEntryTargets)
            DataAutoBackupCard(cacheTarget)
            OtherOnDeviceCard(search, cacheTarget)
        }
    }
    DialogPresence(target = storageDialog) { dialog ->
        DataStorageInfoDialog(
            otherVolumes = if (dialog == StorageDialog.VOLUMES) additionalVolumes else emptyList(),
            selectedProfile = selected?.identity,
            sectionTitle = if (dialog == StorageDialog.INFO) storageSectionTitle(selected) else null,
            onDismiss = { storageDialog = null },
        )
    }
}

internal fun StorageBreakdown.cleanupProfiles(): List<ProfileStorageUsage> {
    val categories = mutableMapOf<ProfileStorageIdentity, MutableSet<StorageCategory>>()
    for (volume in otherVolumes) {
        for (profile in volume.profiles.distinctBy { it.identity }) {
            categories.getOrPut(profile.identity) { linkedSetOf() }.addAll(profile.fileCategories)
        }
    }
    return profiles.map { profile ->
        profile.copy(fileCategories = profile.fileCategories + categories[profile.identity].orEmpty())
    }
}

@UnstableApi
@Composable
private fun storageProfileTabs(
    context: Context,
    breakdown: StorageBreakdown?,
    searchProfile: ProfileStorageIdentity?,
): List<Pair<ProfileStorageIdentity, String>> {
    return breakdown?.profiles?.map { it.identity to it.label } ?: searchProfile?.let { profile ->
        val label = resolveProfileDisplayName(
            profile.id, context.profileDisplayName(profile.id), stringResource(R.string.profile_base_name),
        )
        listOf(profile to label)
    }.orEmpty()
}

private suspend fun selectSearchProfile(
    context: Context,
    pageQuery: String,
    selection: MutableState<ProfileStorageIdentity?>,
    searchProfile: ProfileStorageIdentity?,
    pageEntryTargets: Set<String>,
) {
    var selectedProfile by selection
    if (pageQuery.isBlank() || selectedProfile != null || searchProfile != null) return
    if (pageEntryTargets.none {
            (it.startsWith("data.cache.") && !it.startsWith("data.cache.clear-")) ||
                it.startsWith("embedded.auto_backup.") || it.startsWith("other.on_device.")
        }
    ) return
    val active = withContext(NzikDispatchers.DATA) {
        profileStorageIdentity(context, getActiveProfile(context))
    }
    if (selectedProfile == null && active != null) selectedProfile = active
}

@UnstableApi
@Composable
private fun StorageSummary(
    unavailable: Boolean,
    breakdown: StorageBreakdown?,
    summaryScope: StorageSummaryScope,
) {
    SettingsEntryVisibility(visible = unavailable) {
        SettingsDescription(
            stringResource(
                if (breakdown == null) R.string.storage_breakdown_measurement_unavailable
                else R.string.storage_breakdown_measurement_stale,
            ),
            important = true,
        )
    }
    AnimatedContent(
        targetState = summaryScope,
        modifier = Modifier.settingsCardAlignedInset().padding(top = 14.dp, bottom = 4.dp),
        transitionSpec = { settingsEntryEnter togetherWith settingsEntryExit },
        label = "storageSummaryScope",
    ) { scope ->
        val snapshot = if (scope.ready) breakdown else null
        val scoped = snapshot?.profiles?.firstOrNull { it.identity == scope.profile }
        Box(Modifier.fillMaxWidth().menuPageInteraction(scope == summaryScope)) {
            if (snapshot == null && !unavailable) {
                val loadingDescription = stringResource(R.string.storage_breakdown_waiting)
                Box(Modifier.fillMaxWidth().semantics { contentDescription = loadingDescription }) {
                    StorageScopeSummary(volume = null, profile = null)
                }
            } else if (snapshot != null && (scope.profile == null || scoped != null)) {
                StorageScopeSummary(snapshot, scoped)
            }
        }
    }
}

@Composable
private fun AdditionalStorageVolumes(volumeCount: Int, onOpen: () -> Unit) {
    AnimatedContent(
        targetState = volumeCount,
        transitionSpec = { settingsEntryEnter togetherWith settingsEntryExit },
        label = "storageOtherVolumes",
    ) { count ->
        if (count > 0) {
            GlassCustomChip(
                color = colorPalette().accent.copy(alpha = 0.1f),
                modifier = Modifier.settingsCardAlignedInset()
                    .heightIn(min = 48.dp)
                    .menuPageInteraction(count == volumeCount)
                    .testTag("data.storage.additional-volumes"),
                onClick = { if (volumeCount > 0) onOpen() },
            ) { chipModifier ->
                Box(chipModifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    BasicText(
                        text = stringResource(R.string.storage_breakdown_other_volume_details, count),
                        style = typography().xxs.semiBold.copy(color = colorPalette().accent),
                    )
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun StorageScopeCleanup(
    breakdown: StorageBreakdown?,
    selected: ProfileStorageUsage?,
    selectedProfile: ProfileStorageIdentity?,
    appliedSearchProfile: ProfileStorageIdentity?,
    searchProfile: ProfileStorageIdentity?,
) {
    val cleanupScopeReady = breakdown != null &&
        (selected != null || (selectedProfile == null && appliedSearchProfile == searchProfile))
    SettingsEntryVisibility(visible = cleanupScopeReady) {
        key(selected?.identity) {
            val scopeWithAllVolumes =
                remember(breakdown) {
                    breakdown?.cleanupProfiles().orEmpty()
                }
            DataStorageCleanup(
                scopeWithAllVolumes,
                selected?.let { current -> scopeWithAllVolumes.firstOrNull { it.identity == current.identity } },
            )
        }
    }
}
