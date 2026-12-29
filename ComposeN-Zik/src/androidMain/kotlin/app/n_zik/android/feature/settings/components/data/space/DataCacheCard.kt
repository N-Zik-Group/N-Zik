package app.n_zik.android.feature.settings.components.data.space

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.cache.PROFILE_IMAGE_CACHE_CUSTOM_MB
import app.n_zik.android.core.coil.cache.imageCacheCustomMb
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.images.ORIGINAL_IMAGE_QUALITY_KEY
import app.n_zik.android.data.images.readOriginalImageQuality
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.settings.coilDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerCacheLocationKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.CoilDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.dialog.common.input.InputNumericDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

private val customCacheSizeRange = 32..10_000
private val observedCacheKeys = setOf(
    coilDiskCacheMaxSizeKey, PROFILE_IMAGE_CACHE_CUSTOM_MB, ORIGINAL_IMAGE_QUALITY_KEY,
    exoPlayerDiskCacheMaxSizeKey, exoPlayerCustomCacheKey, exoPlayerDiskDownloadCacheMaxSizeKey, exoPlayerCacheLocationKey,
)

internal enum class CacheSaveResult { Saved, LimitBlocked, Failed }

/** Called inside the profile mutation lock, once its identity has been confirmed. */
internal fun SharedPreferences.saveCacheChoice(
    key: String,
    value: Any,
    customSize: Pair<String, Int>? = null,
    downloadBytes: () -> Long,
): CacheSaveResult {
    val limit = (value as? ExoPlayerDiskDownloadCacheMaxSize)?.persistentMaxBytes
    if (limit != null && downloadBytes() > limit) return CacheSaveResult.LimitBlocked
    val editor = edit()
    val originals = all
    when (value) {
        is Enum<*> -> editor.putString(key, value.name)
        is Boolean -> editor.putBoolean(key, value)
        else -> return CacheSaveResult.Failed
    }
    customSize?.let { (sizeKey, size) -> editor.putInt(sizeKey, size) }
    if (editor.commit()) return CacheSaveResult.Saved

    // A failed commit can still update the in-memory preferences.
    val rollback = edit()
    when (val original = originals[key]) {
        is String -> rollback.putString(key, original)
        is Boolean -> rollback.putBoolean(key, original)
        null -> rollback.remove(key)
    }
    customSize?.let { (sizeKey, _) ->
        val originalSize = originals[sizeKey] as? Int
        if (originalSize == null) rollback.remove(sizeKey) else rollback.putInt(sizeKey, originalSize)
    }
    rollback.commit()
    return CacheSaveResult.Failed
}

/** Owns cache limits and location preferences. */
@UnstableApi
@Composable
internal fun DataCacheCard(
    search: Search,
    requestPlayerRestart: () -> Unit,
    target: ProfileStorageIdentity,
    searchEntryIds: Set<String>? = null,
) {
    val context = LocalContext.current
    val query = search.inputValue.trim()
    val showLocation = query.isEmpty() || if (searchEntryIds != null) {
        DataCacheOption.Location.searchId in searchEntryIds
    } else {
        remember(context, query) {
            searchSettingsEntries(context, query).any { it.id == DataCacheOption.Location.searchId }
        }
    }
    SettingsSectionCard(
        title = stringResource(R.string.storage_cache_settings_title),
        icon = R.drawable.folder,
        headerModifier = Modifier.settingsSearchTarget("data.cache.section"),
        content = { DataCacheSettings(requestPlayerRestart, target, showLocation) },
    )
}

@UnstableApi
@Composable
private fun DataCacheSettings(
    requestPlayerRestart: () -> Unit,
    target: ProfileStorageIdentity,
    showLocation: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var read by remember(target) { mutableStateOf<Result<SharedPreferences>?>(null) }
    var retry by remember(target) { mutableStateOf(0) }
    LaunchedEffect(target, retry) {
        read = try {
            Result.success(withContext(NzikDispatchers.DATA) { profileDataPrefs(context, target.id) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DataCache").w(error, "Could not read profile cache preferences")
            Result.failure(error)
        }
    }
    val result = read
    val preferences = result?.getOrNull()
    if (preferences == null) {
        CacheSettingsUnavailable(result == null, showLocation) { read = null; retry++ }
        return
    }

    var cacheRevision by remember(preferences) { mutableStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in observedCacheKeys || ProfileCacheLocationMigration.isRequestKey(key)) cacheRevision++
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        cacheRevision++
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val pendingLocationState = remember(target, preferences, cacheRevision) {
        mutableStateOf(ProfileCacheLocationMigration.requested(context, target))
    }

    val downloadLimitBlocked = remember(target) { mutableStateOf(false) }
    val savingKeys = remember(target) { mutableStateOf(emptySet<String>()) }
    val writer = remember(context, target, preferences) {
        CacheSettingsWriter(context, target, preferences, savingKeys, downloadLimitBlocked)
    }

    val coilDiskCacheMaxSizeState = remember(preferences, cacheRevision) {
        mutableStateOf(preferences.getEnum(coilDiskCacheMaxSizeKey, CoilDiskCacheMaxSize.`128MB`))
    }
    val exoPlayerDiskCacheMaxSizeState = remember(preferences, cacheRevision) {
        mutableStateOf(preferences.getEnum(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`))
    }
    val exoPlayerDiskDownloadCacheMaxSizeState = remember(preferences, cacheRevision) {
        mutableStateOf(preferences.getEnum(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.`2GB`))
    }
    val exoPlayerCacheLocation = remember(preferences, cacheRevision) {
        preferences.getEnum(exoPlayerCacheLocationKey, ExoPlayerCacheLocation.System)
    }
    val showExoPlayerCustomCacheDialogState = remember(target) { mutableStateOf(false) }
    val exoPlayerCustomCacheState = remember(preferences, cacheRevision) { mutableStateOf(preferences.getInt(exoPlayerCustomCacheKey, 32)) }
    val showCoilCustomDiskCacheDialogState = remember(target) { mutableStateOf(false) }
    val coilCustomDiskCacheState = remember(preferences, cacheRevision) { mutableStateOf(imageCacheCustomMb(preferences)) }
    val originalArtworkState = remember(preferences, cacheRevision) {
        mutableStateOf(readOriginalImageQuality(preferences))
    }
    val showArtworkQualityDialogState = remember(target) { mutableStateOf(false) }
    ArtworkQualityOption(writer, originalArtworkState, showArtworkQualityDialogState)
    ImageCacheLimitOption(
        writer = writer,
        coilDiskCacheMaxSizeState = coilDiskCacheMaxSizeState,
        showCoilCustomDiskCacheDialogState = showCoilCustomDiskCacheDialogState,
        coilCustomDiskCacheState = coilCustomDiskCacheState,
    )

    SongCacheLimitOption(
        writer = writer,
        requestPlayerRestart = requestPlayerRestart,
        exoPlayerDiskCacheMaxSizeState = exoPlayerDiskCacheMaxSizeState,
        showExoPlayerCustomCacheDialogState = showExoPlayerCustomCacheDialogState,
        exoPlayerCustomCacheState = exoPlayerCustomCacheState,
    )

    DownloadCacheLimitOption(writer, exoPlayerDiskDownloadCacheMaxSizeState)

    CacheLocationOption(
        writer = writer,
        scope = scope,
        showLocation = showLocation,
        exoPlayerCacheLocation = exoPlayerCacheLocation,
        pendingLocationState = pendingLocationState,
    )

}

private enum class DataCacheOption(val title: Int, val description: Int, val icon: Int, val searchId: String) {
    ArtworkQuality(R.string.storage_image_quality_title, R.string.storage_image_quality_description, R.drawable.cover_edit, "data.cache.artwork_quality"),
    Images(R.string.settings_cache_image_size_limit_label, R.string.cache_image_limit_description, R.drawable.image, "data.cache.image_cache_max_size"),
    Songs(R.string.settings_cache_song_size_limit_label, R.string.cache_streaming_limit_description, R.drawable.music_file, "data.cache.song_cache_max_size"),
    Downloads(R.string.settings_downloads_storage_limit_label, R.string.cache_downloads_limit_description, R.drawable.download, "data.cache.song_download_max_size"),
    Location(R.string.settings_cache_location_label, R.string.cache_location_description, R.drawable.folder, "data.cache.set_cache_location"),
}

@Composable
private fun DataCacheOptionEntry(
    option: DataCacheOption,
    selectedValueText: String? = null,
    loading: Boolean = false,
    onClick: () -> Unit,
) = OtherSettingsEntry(
    title = stringResource(option.title),
    text = stringResource(option.description),
    icon = option.icon,
    modifier = Modifier.settingsSearchTarget(option.searchId),
    selectedValueText = selectedValueText,
    selectedValueLoading = loading,
    onClick = onClick,
)

@UnstableApi
@Composable
private fun CacheSettingsUnavailable(
    loading: Boolean,
    showLocation: Boolean,
    retry: () -> Unit,
) {
    if (loading) {
        DataCacheOption.entries.forEach { option ->
            if (option != DataCacheOption.Location || showLocation) {
                DataCacheOptionEntry(option, loading = true, onClick = {})
            }
        }
        SettingsDescription(stringResource(R.string.settings_cache_private_location_description), important = true)
    } else {
        OtherSettingsEntry(
            title = stringResource(R.string.common_load_failed),
            text = stringResource(R.string.common_action_retry),
            icon = R.drawable.refresh,
            onClick = retry,
        )
    }
}

@UnstableApi
@Composable
private fun ArtworkQualityOption(
    writer: CacheSettingsWriter,
    originalArtworkState: MutableState<Boolean>,
    showArtworkQualityDialogState: MutableState<Boolean>,
) {
    var originalArtwork by originalArtworkState
    var showArtworkQualityDialog by showArtworkQualityDialogState

    val artworkQualityTitle = stringResource(R.string.storage_image_quality_title)
    val artworkQualityLabel: @Composable (Boolean) -> String = {
        stringResource(if (it) R.string.storage_image_quality_original else R.string.storage_image_quality_optimized)
    }
    DataCacheOptionEntry(
        DataCacheOption.ArtworkQuality,
        selectedValueText = artworkQualityLabel(originalArtwork),
        onClick = { showArtworkQualityDialog = true },
    )
    DialogPresence(visible = showArtworkQualityDialog) {
        ValueSelectorDialog(
            title = artworkQualityTitle,
            selectedValue = originalArtwork,
            values = listOf(false, true),
            onValueSelected = { value ->
                writer.save(ORIGINAL_IMAGE_QUALITY_KEY, value) {
                    originalArtwork = value
                    if (writer.isActive()) ImageCacheFactory.refreshArtworkQuality()
                }
            },
            valueText = artworkQualityLabel,
            onDismiss = { showArtworkQualityDialog = false },
        )
    }
}

@UnstableApi
@Composable
private fun ImageCacheLimitOption(
    writer: CacheSettingsWriter,
    coilDiskCacheMaxSizeState: MutableState<CoilDiskCacheMaxSize>,
    showCoilCustomDiskCacheDialogState: MutableState<Boolean>,
    coilCustomDiskCacheState: MutableState<Int>,
) {
    var coilDiskCacheMaxSize by coilDiskCacheMaxSizeState
    var showCoilCustomDiskCacheDialog by showCoilCustomDiskCacheDialogState
    var coilCustomDiskCache by coilCustomDiskCacheState

    var showImageCacheDialog by remember { mutableStateOf(false) }

    DataCacheOptionEntry(
        DataCacheOption.Images,
        selectedValueText = when (coilDiskCacheMaxSize) {
            CoilDiskCacheMaxSize.Custom -> "${stringResource(R.string.common_option_custom)}: ${coilCustomDiskCache}MB"
            else -> coilDiskCacheMaxSize.text
        },
        loading = coilDiskCacheMaxSizeKey in writer.savingKeys,
        onClick = { if (coilDiskCacheMaxSizeKey !in writer.savingKeys) showImageCacheDialog = true },
    )

    DialogPresence(visible = showImageCacheDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_cache_image_size_limit_label),
            selectedValue = coilDiskCacheMaxSize,
            values = CoilDiskCacheMaxSize.values().toList(),
            onValueSelected = { mode ->
                if (mode == CoilDiskCacheMaxSize.Custom) {
                    showCoilCustomDiskCacheDialog = true
                } else if (mode != coilDiskCacheMaxSize) {
                    writer.save(coilDiskCacheMaxSizeKey, mode) {
                        coilDiskCacheMaxSize = mode
                        if (writer.isActive()) RestartAppDialog.showDialog()
                    }
                }
            },
            valueText = { it.text },
            onDismiss = { showImageCacheDialog = false }
        )
    }

    DialogPresence(visible = showCoilCustomDiskCacheDialog) {
        InputNumericDialog(
            title = stringResource(R.string.settings_cache_action_set_custom_size),
            placeholder = stringResource(R.string.settings_cache_custom_size_input_hint),
            value = coilCustomDiskCache.toString(),
            range = customCacheSizeRange,
            onDismiss = { showCoilCustomDiskCacheDialog = false },
            setValue = { size ->
                showCoilCustomDiskCacheDialog = false
                if (coilDiskCacheMaxSize != CoilDiskCacheMaxSize.Custom || size != coilCustomDiskCache) {
                    writer.save(
                        coilDiskCacheMaxSizeKey,
                        CoilDiskCacheMaxSize.Custom,
                        PROFILE_IMAGE_CACHE_CUSTOM_MB to size,
                    ) {
                        coilDiskCacheMaxSize = CoilDiskCacheMaxSize.Custom
                        coilCustomDiskCache = size
                        if (writer.isActive()) RestartAppDialog.showDialog()
                    }
                }
            }
        )
    }
}

@UnstableApi
@Composable
private fun SongCacheLimitOption(
    writer: CacheSettingsWriter,
    requestPlayerRestart: () -> Unit,
    exoPlayerDiskCacheMaxSizeState: MutableState<ExoPlayerDiskCacheMaxSize>,
    showExoPlayerCustomCacheDialogState: MutableState<Boolean>,
    exoPlayerCustomCacheState: MutableState<Int>,
) {
    var exoPlayerDiskCacheMaxSize by exoPlayerDiskCacheMaxSizeState
    var showExoPlayerCustomCacheDialog by showExoPlayerCustomCacheDialogState
    var exoPlayerCustomCache by exoPlayerCustomCacheState

    var showSongCacheDialog by remember { mutableStateOf(false) }

    DataCacheOptionEntry(
        DataCacheOption.Songs,
        selectedValueText = when (exoPlayerDiskCacheMaxSize) {
            ExoPlayerDiskCacheMaxSize.Custom -> "${stringResource(R.string.common_option_custom)}: ${exoPlayerCustomCache}MB"
            ExoPlayerDiskCacheMaxSize.Disabled -> stringResource(R.string.common_action_turn_off)
            else -> exoPlayerDiskCacheMaxSize.text
        },
        loading = exoPlayerDiskCacheMaxSizeKey in writer.savingKeys,
        onClick = { if (exoPlayerDiskCacheMaxSizeKey !in writer.savingKeys) showSongCacheDialog = true },
    )

    DialogPresence(visible = showSongCacheDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_cache_song_size_limit_label),
            selectedValue = exoPlayerDiskCacheMaxSize,
            values = ExoPlayerDiskCacheMaxSize.values().toList(),
            onValueSelected = { mode ->
                if (mode == ExoPlayerDiskCacheMaxSize.Custom) {
                    showExoPlayerCustomCacheDialog = true
                } else if (mode != exoPlayerDiskCacheMaxSize) {
                    writer.save(exoPlayerDiskCacheMaxSizeKey, mode) {
                        exoPlayerDiskCacheMaxSize = mode
                        if (writer.isActive()) requestPlayerRestart()
                    }
                }
            },
            valueText = { it.text },
            onDismiss = { showSongCacheDialog = false }
        )
    }

    DialogPresence(visible = showExoPlayerCustomCacheDialog) {
        InputNumericDialog(
            title = stringResource(R.string.settings_cache_action_set_custom_size),
            placeholder = stringResource(R.string.settings_cache_custom_size_input_hint),
            value = exoPlayerCustomCache.toString(),
            range = customCacheSizeRange,
            onDismiss = { showExoPlayerCustomCacheDialog = false },
            setValue = { size ->
                showExoPlayerCustomCacheDialog = false
                if (exoPlayerDiskCacheMaxSize != ExoPlayerDiskCacheMaxSize.Custom || size != exoPlayerCustomCache) {
                    writer.save(
                        exoPlayerDiskCacheMaxSizeKey,
                        ExoPlayerDiskCacheMaxSize.Custom,
                        exoPlayerCustomCacheKey to size,
                    ) {
                        exoPlayerDiskCacheMaxSize = ExoPlayerDiskCacheMaxSize.Custom
                        exoPlayerCustomCache = size
                        if (writer.isActive()) requestPlayerRestart()
                    }
                }
            }
        )
    }
}

@UnstableApi
@Composable
private fun DownloadCacheLimitOption(
    writer: CacheSettingsWriter,
    exoPlayerDiskDownloadCacheMaxSizeState: MutableState<ExoPlayerDiskDownloadCacheMaxSize>,
) {
    var exoPlayerDiskDownloadCacheMaxSize by exoPlayerDiskDownloadCacheMaxSizeState

    var showDownloadCacheDialog by remember { mutableStateOf(false) }

    DataCacheOptionEntry(
        DataCacheOption.Downloads,
        selectedValueText = exoPlayerDiskDownloadCacheMaxSize.text,
        onClick = { showDownloadCacheDialog = true },
    )

    DialogPresence(visible = showDownloadCacheDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_downloads_storage_limit_label),
            selectedValue = exoPlayerDiskDownloadCacheMaxSize,
            values = ExoPlayerDiskDownloadCacheMaxSize.values().toList(),
            onValueSelected = {
                writer.save(exoPlayerDiskDownloadCacheMaxSizeKey, it) {
                    exoPlayerDiskDownloadCacheMaxSize = it
                    if (writer.isActive()) RestartAppDialog.showDialog()
                }
            },
            valueText = { it.text },
            onDismiss = { showDownloadCacheDialog = false }
        )
    }

    if (writer.downloadLimitBlocked) SettingsDescription(stringResource(R.string.storage_download_limit_preserves_audio), important = true)
}

@UnstableApi
@Composable
private fun CacheLocationOption(
    writer: CacheSettingsWriter,
    scope: CoroutineScope,
    showLocation: Boolean,
    exoPlayerCacheLocation: ExoPlayerCacheLocation,
    pendingLocationState: MutableState<ExoPlayerCacheLocation?>,
) {
    var pendingLocation by pendingLocationState

    var showCacheLocationDialog by remember { mutableStateOf(false) }
    if (showLocation) {
        DataCacheOptionEntry(
            DataCacheOption.Location,
            selectedValueText = exoPlayerCacheLocation.text,
            loading = exoPlayerCacheLocationKey in writer.savingKeys,
            onClick = { if (exoPlayerCacheLocationKey !in writer.savingKeys) showCacheLocationDialog = true }
        )
    }

    SettingsDescription(stringResource(R.string.settings_cache_private_location_description), important = true)
    if (pendingLocation != null) {
        SettingsDescription(stringResource(R.string.settings_cache_location_change_pending), important = true)
    }

    DialogPresence(visible = showCacheLocationDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_cache_location_label),
            selectedValue = exoPlayerCacheLocation,
            values = ExoPlayerCacheLocation.values().toList(),
            onValueSelected = {
                writer.requestLocation(scope, it) {
                    pendingLocation = it.takeUnless { location -> location == exoPlayerCacheLocation }
                    if (writer.isActive() && pendingLocation != null) RestartAppDialog.showDialog()
                }
            },
            valueText = { it.text },
            onDismiss = { showCacheLocationDialog = false }
        )
    }
}
