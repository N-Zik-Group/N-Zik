package app.n_zik.android.feature.settings.components.other

import java.io.IOException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY
import app.n_zik.android.data.ondevice.blockedLocalFoldersFile
import app.n_zik.android.data.ondevice.deviceAudioPermission
import app.n_zik.android.data.ondevice.hasDeviceAudioPermission
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.localSongRefreshRequests
import app.n_zik.android.data.ondevice.observeDeviceLibraryEnabled
import app.n_zik.android.data.ondevice.scanDeviceLibraryResult
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.index.OnDeviceRefreshSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.OnDeviceSummarySettingsTarget
import app.n_zik.android.feature.settings.components.common.search.LocalMusicPermissionTarget
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog

@UnstableApi
@Composable
internal fun OtherOnDeviceCard(search: Search, target: ProfileStorageIdentity) {
    SettingsSectionCard(
        title = stringResource(R.string.library_on_device_title),
        icon = R.drawable.folder,
        headerModifier = Modifier.settingsSearchTarget("other.on_device.section"),
        content = { OnDeviceSettings(search, target) },
    )
}

@Composable
private fun OnDeviceSettings(search: Search, target: ProfileStorageIdentity) {
    val context = LocalContext.current
    val prefs = remember(target) { profileDataPrefs(context, target.id) }
    val enabled by remember(context, target) {
        context.observeDeviceLibraryEnabled(target.id)
    }.collectAsStateWithLifecycle(context.isDeviceLibraryEnabled(target.id))
    var pendingPermission by rememberSaveable(target.id, target.generation) { mutableStateOf(false) }
    var permissionDenied by rememberSaveable(target.id, target.generation) { mutableStateOf(false) }
    var enableAfterSettings by rememberSaveable(target.id, target.generation) { mutableStateOf(false) }
    var hasPermission by remember(context) { mutableStateOf(context.hasDeviceAudioPermission()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permissionTargeted = LocalSettingsTargets.current?.storageEntryTarget == LocalMusicPermissionTarget

    ObserveDeviceAudioPermission(
        lifecycle = lifecycle,
        context = context,
        target = target,
        shouldRefresh = { !hasPermission && enabled },
        onPermission = { granted ->
            if (granted) permissionDenied = false
            hasPermission = granted
        },
    )

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionDenied = !granted
        if (pendingPermission && granted) setDeviceMusicEnabled(context, target, prefs, true)
        pendingPermission = false
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (enableAfterSettings && context.hasDeviceAudioPermission()) setDeviceMusicEnabled(context, target, prefs, true)
        enableAfterSettings = false
    }
    OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("other.on_device.enabled"),
        title = stringResource(R.string.settings_local_music_enabled_title),
        text = stringResource(R.string.settings_local_music_enabled_description),
        icon = R.drawable.folder,
        isChecked = enabled,
        enabled = !pendingPermission,
        onCheckedChange = { checked ->
            if (!checked) {
                permissionDenied = false
                enableAfterSettings = false
                setDeviceMusicEnabled(context, target, prefs, false)
            } else if (context.hasDeviceAudioPermission()) {
                setDeviceMusicEnabled(context, target, prefs, true)
            } else {
                pendingPermission = true
                permissionLauncher.launch(deviceAudioPermission)
            }
        },
    )
    if (!hasPermission && (enabled || permissionDenied || permissionTargeted)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget(LocalMusicPermissionTarget),
            title = stringResource(R.string.visualizer_action_open_permission_settings),
            text = stringResource(R.string.library_local_media_permission_message),
            icon = R.drawable.locked,
            onClick = {
                enableAfterSettings = permissionDenied
                openDevicePermissions(
                    context,
                    launch = { settingsLauncher.launch(it) },
                    onFailure = { enableAfterSettings = false },
                )
            },
        )
    }
    SettingsEntryVisibility(visible = enabled && hasPermission) {
        Column { OnDeviceOptions(search, target) }
    }
}

@Composable
private fun OnDeviceOptions(search: Search, target: ProfileStorageIdentity) {
    val context = LocalContext.current
    val prefs = remember(target) { profileDataPrefs(context, target.id) }
    val defaultFolderState = remember(target) { mutableStateOf(prefs.getString(defaultFolderKey, "/").orEmpty()) }
    val showFoldersState = remember(target) { mutableStateOf(prefs.getBoolean(showFoldersOnDeviceKey, true)) }
    val file = remember(target) { blockedLocalFoldersFile(context, target.id) }
    val blockedPaths = remember(target) { mutableStateOf<List<String>?>(null) }
    val blockedPathWrites = remember(target) { Mutex() }
    LaunchedEffect(target) {
        try {
            blockedPaths.value = withContext(NzikDispatchers.DATA) {
                if (file.isFile) file.readLines() else emptyList()
            }
        } catch (error: IOException) {
            Timber.tag("OnDeviceSettings").e(error, "Could not read blocked folders")
        }
    }

    val activeProfile = target.id == getActiveProfile(context)
    var scanOnStartup by remember(target) { mutableStateOf(prefs.getBoolean(SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY, true)) }
    val latestScan by remember(target) { DeviceLibraryResults.forProfile(target.id) }
        .collectAsStateWithLifecycle(DeviceLibraryResults.current(target.id))
    val scope = rememberCoroutineScope()
    var showSummary by remember(target) { mutableStateOf(false) }
    val scan = remember(target) { DeviceScan() }

    val summaryTitle = stringResource(R.string.settings_local_music_summary_title)
    val summaryDescription = stringResource(R.string.settings_local_music_summary_description)
    val songCount = (latestScan ?: scan.summary)?.let {
        pluralStringResource(R.plurals.library_song_count, it.songIds.size, it.songIds.size)
    }
    if (activeProfile && (summaryTitle.contains(search.inputValue, true) || summaryDescription.contains(search.inputValue, true))) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget(OnDeviceSummarySettingsTarget),
            title = summaryTitle,
            text = summaryDescription,
            icon = R.drawable.folder,
            onClick = {
                showSummary = true
                scan.refresh(context, target, scope, notifyBrowsers = false)
            },
        )
    }
    DialogPresence(visible = showSummary && activeProfile) {
        DeviceScanSummary(summaryTitle, scan.summary ?: latestScan, scan.scanFailed) { showSummary = false }
    }

    DeviceStartupEntry(search, scanOnStartup) { enabled ->
        if (ProfileWorkOwner.exists(context, target)) {
            prefs.edit().putBoolean(SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY, enabled).apply()
            scanOnStartup = enabled
        }
    }

    DeviceRefreshEntry(search, activeProfile, scan, songCount) {
        scan.refresh(context, target, scope, notifyBrowsers = true)
    }

    BlockedDeviceFolders(search, target, blockedPaths) { change ->
        changeBlockedPaths(context, target, file, blockedPathWrites, change) { blockedPaths.value = it }
    }

    DeviceFolderSettings(
        search = search,
        context = context,
        target = target,
        prefs = prefs,
        defaultFolderState = defaultFolderState,
        showFoldersState = showFoldersState,
    )
}

@Composable
private fun ObserveDeviceAudioPermission(
    lifecycle: Lifecycle,
    context: Context,
    target: ProfileStorageIdentity,
    shouldRefresh: () -> Boolean,
    onPermission: (Boolean) -> Unit,
) {
    DisposableEffect(lifecycle, context, target) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = context.hasDeviceAudioPermission()
                if (granted && shouldRefresh() && ProfileWorkOwner.exists(context, target)) {
                    localSongRefreshRequests.request(target.id)
                }
                onPermission(granted)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

private fun setDeviceMusicEnabled(
    context: Context,
    target: ProfileStorageIdentity,
    prefs: SharedPreferences,
    checked: Boolean,
) {
    if (ProfileWorkOwner.exists(context, target)) {
        prefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, checked).apply()
        localSongRefreshRequests.request(target.id)
    }
}

private fun openDevicePermissions(
    context: Context,
    launch: (Intent) -> Unit,
    onFailure: () -> Unit,
) {
    runCatching {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        })
    }.onFailure { error ->
        onFailure()
        Timber.tag("OnDeviceSettings").w(error, "Could not open permission settings")
        Toaster.e(R.string.library_on_device_permission_settings_failed)
    }
}

@Stable
private class DeviceScan {
    var scanning by mutableStateOf(false)
        private set
    var summary by mutableStateOf<DeviceLibrarySnapshot?>(null)
        private set
    var scanFailed by mutableStateOf(false)
        private set

    fun refresh(context: Context, target: ProfileStorageIdentity, scope: CoroutineScope, notifyBrowsers: Boolean) {
        if (scanning || target.id != getActiveProfile(context) || !ProfileWorkOwner.exists(context, target)) return
        scanning = true
        scanFailed = false
        scope.launch {
            try {
                val result = context.scanDeviceLibraryResult(refresh = notifyBrowsers)
                summary = result.getOrNull()
                scanFailed = result.isFailure
            } finally {
                scanning = false
            }
        }
    }
}

@Composable
private fun DeviceScanSummary(
    summaryTitle: String,
    result: DeviceLibrarySnapshot?,
    scanFailed: Boolean,
    dismiss: () -> Unit,
) {
    DialogFrame(
        onDismiss = dismiss,
        title = summaryTitle,
        footer = {
            ButtonRow(listOf(DialogButton(
                text = stringResource(R.string.common_action_ok),
                onClick = dismiss,
                primary = true,
            )))
        },
    ) {
        val entries = listOf(
            Triple(R.drawable.musical_notes, R.string.library_songs_title, result?.songIds?.size),
            Triple(R.drawable.album, R.string.library_albums_title, result?.albumIds?.size),
            Triple(R.drawable.artist, R.string.library_artists_title, result?.artistIds?.size),
            Triple(R.drawable.folder, R.string.settings_local_music_folders_label, result?.folders?.size),
        )
        Column(
            Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
        ) {
            if (scanFailed) {
                Text(stringResource(R.string.settings_local_music_scan_failed), color = colorPalette().text, style = typography().s)
                return@Column
            }
            entries.forEachIndexed { index, (icon, label, count) ->
                if (index > 0) HorizontalDivider(color = colorPalette().textSecondary.copy(alpha = 0.16f))
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(icon), null, Modifier.size(18.dp), tint = colorPalette().accent)
                    Text(stringResource(label), Modifier.weight(1f), color = colorPalette().text, style = typography().s)
                    ShimmerSlot(count == null, placeholder = {
                        ItemTextPlaceholder(null, typography().s.copy(fontWeight = FontWeight.SemiBold), Modifier.width(28.dp), width = 1f)
                    }) {
                        Text("%d".format(requireNotNull(count)), color = colorPalette().text, style = typography().s,
                            fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            result?.folders.orEmpty().sorted().forEach { folder ->
                Text(folder.ifEmpty { "/" }, Modifier.padding(start = 30.dp, bottom = 6.dp),
                    color = colorPalette().textSecondary, style = typography().xs)
            }
        }
    }
}

@Composable
private fun DeviceRefreshEntry(
    search: Search,
    activeProfile: Boolean,
    scan: DeviceScan,
    songCount: String?,
    onRefresh: () -> Unit,
) {
    val refreshTitle = stringResource(R.string.settings_local_music_refresh_title)
    val refreshDescription = stringResource(R.string.settings_local_music_refresh_description)
    if (activeProfile && (refreshTitle.contains(search.inputValue, true) || refreshDescription.contains(search.inputValue, true))) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget(OnDeviceRefreshSettingsTarget),
            title = refreshTitle,
            text = refreshDescription,
            icon = R.drawable.refresh,
            isEnabled = !scan.scanning,
            selectedValueText = when {
                scan.scanFailed -> stringResource(R.string.settings_local_music_scan_failed)
                else -> songCount ?: stringResource(R.string.settings_local_music_scan_not_run)
            },
            trailingContent = if (scan.scanning) {{ InlineCircularLoader(Modifier.size(20.dp)) }} else null,
            onClick = onRefresh,
        )
    }
}

@Composable
private fun DeviceStartupEntry(
    search: Search,
    scanOnStartup: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val startupTitle = stringResource(R.string.settings_local_music_scan_on_startup_title)
    val startupDescription = stringResource(R.string.settings_local_music_scan_on_startup_description)
    if (startupTitle.contains(search.inputValue, true) || startupDescription.contains(search.inputValue, true)) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("other.on_device.scan_on_startup"),
            title = startupTitle,
            text = startupDescription,
            icon = R.drawable.refresh,
            isChecked = scanOnStartup,
            onCheckedChange = onChange,
        )
    }
}

@Composable
private fun DeviceFolderSettings(
    search: Search,
    context: Context,
    target: ProfileStorageIdentity,
    prefs: SharedPreferences,
    defaultFolderState: MutableState<String>,
    showFoldersState: MutableState<Boolean>,
) {
    var defaultFolder by defaultFolderState
    var showFolders by showFoldersState

    if (search.matchesSetting(
        R.string.settings_local_music_folders_label,
        R.string.settings_local_music_folder_mode_description,
    )) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("other.on_device.folders"),
            title = stringResource(R.string.settings_local_music_folders_label),
            text = stringResource(R.string.settings_local_music_folder_mode_description),
            isChecked = showFolders,
            onCheckedChange = {
                if (ProfileWorkOwner.exists(context, target)) {
                    prefs.edit().putBoolean(showFoldersOnDeviceKey, it).apply()
                    showFolders = it
                }
            },
            icon = R.drawable.playlist
        )
    }

    val startFolderTarget = "other.on_device.folder_that_will_show_when_you_open_on_device_page"
    SettingsEntryVisibility(visible = showFolders) {

        var showFolderDialog by remember { mutableStateOf(false) }
        if (search.matchesSetting(
            R.string.settings_local_music_initial_folder_description,
            R.string.settings_local_music_start_folder_path_description,
        )) {
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget(startFolderTarget),
                title = stringResource(R.string.settings_local_music_initial_folder_description),
                text = stringResource(R.string.settings_local_music_start_folder_path_description),
                selectedValueText = defaultFolder,
                icon = R.drawable.music_file,
                onClick = { showFolderDialog = true }
            )
        }

        DialogPresence(visible = showFolderDialog) {
            SettingsInputDialog(
                title = stringResource(R.string.settings_local_music_initial_folder_description),
                initialValue = defaultFolder,
                placeholder = stringResource(R.string.settings_local_music_start_folder_path_example),
                onDismiss = { showFolderDialog = false },
                onSetValue = {
                    if (ProfileWorkOwner.exists(context, target)) {
                        prefs.edit().putString(defaultFolderKey, it).apply()
                        defaultFolder = it
                    }
                }
            ).apply {
                showDialog()
                Render()
            }
        }
    }
}
