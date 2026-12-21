package app.n_zik.android.feature.settings.components.data.space

import androidx.compose.ui.graphics.Color
import app.n_zik.android.R
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity

internal enum class StorageCategory(val label: Int, val description: Int, val color: Color) {
    IMAGES(R.string.storage_breakdown_cached_images, R.string.storage_info_images, Color(0xFFE09B40)),
    STREAMING(R.string.storage_breakdown_streamed_audio, R.string.storage_info_streaming, Color(0xFF9B70D0)),
    DOWNLOADS(R.string.storage_breakdown_downloaded_audio, R.string.storage_info_downloads, Color(0xFF43A064)),
    WAVEFORMS(R.string.storage_breakdown_waveforms, R.string.storage_info_waveforms, Color(0xFF44A9A7)),
    THEMES(R.string.storage_cleanup_option_theme_catalog, R.string.storage_cleanup_theme_cache_description, Color(0xFF8A77DD)),
    LYRICS(R.string.storage_breakdown_lyrics, R.string.storage_info_lyrics, Color(0xFF56A7DB)),
    COVERS(R.string.storage_breakdown_custom_covers, R.string.storage_info_covers, Color(0xFFCA6A96)),
    NETWORK(R.string.storage_breakdown_network, R.string.storage_info_network, Color(0xFF6B9AC0)),
    DIAGNOSTICS(R.string.storage_breakdown_diagnostics, R.string.storage_info_diagnostics, Color(0xFFC7789D)),
    TEMPORARY(R.string.storage_breakdown_temporary, R.string.storage_info_temporary, Color(0xFFAA7B57)),
    OTHER_NZIK(R.string.storage_breakdown_other_nzik_data, R.string.storage_info_other_nzik, Color(0xFFB58664)),
    INSTALLATION(R.string.storage_breakdown_installation, R.string.storage_info_installation, Color(0xFFBD8F7E)),
    HISTORICAL(R.string.storage_breakdown_historical, R.string.storage_info_historical, Color(0xFFB2A480)),
    MIGRATION(R.string.storage_breakdown_preparation, R.string.storage_info_preparation, Color(0xFF85775F)),
    OTHER_USED(R.string.storage_breakdown_other_used_space, R.string.storage_info_other_used, Color(0xFF608FE1)),
    FREE(R.string.storage_breakdown_free_space, R.string.storage_info_free, Color(0xFFA3A7B4)),
}

internal data class StorageBreakdown(
    val totalBytes: Long,
    val bytes: Map<StorageCategory, Long>,
    val profiles: List<ProfileStorageUsage> = emptyList(),
    val otherVolumes: List<StorageBreakdown> = emptyList(),
    val volumeLabel: String? = null,
    val filePresence: StorageFilePresence? = null,
) {
    val nzikBytes: Long
        get() = totalBytes - (bytes[StorageCategory.OTHER_USED] ?: 0L) - (bytes[StorageCategory.FREE] ?: 0L)
}

/** A volume with empty Android-created directories has no N-Zik files to show in its detail. */
internal data class StorageFilePresence(val any: Boolean, val owners: Set<String>)

internal fun StorageBreakdown.hasAppFilesFor(profile: ProfileStorageIdentity?): Boolean {
    val measured = filePresence
    if (measured != null && (if (profile == null) !measured.any else profile.id !in measured.owners)) return false
    return appChartFor(profile).nzikBytes > 0L
}

internal fun StorageBreakdown.appChartFor(profile: ProfileStorageIdentity?): StorageBreakdown =
    if (profile == null) this else profiles.firstOrNull { it.identity == profile }?.chart ?: StorageBreakdown(0L, emptyMap())

private val displayCategories = listOf(
    StorageCategory.DOWNLOADS, StorageCategory.STREAMING, StorageCategory.WAVEFORMS,
    StorageCategory.IMAGES, StorageCategory.THEMES, StorageCategory.LYRICS, StorageCategory.NETWORK,
    StorageCategory.DIAGNOSTICS, StorageCategory.TEMPORARY,
    StorageCategory.OTHER_NZIK, StorageCategory.INSTALLATION, StorageCategory.COVERS,
    StorageCategory.HISTORICAL, StorageCategory.MIGRATION,
)

internal fun storageAppCategories(isProfile: Boolean) =
    if (isProfile) displayCategories - setOf(StorageCategory.INSTALLATION, StorageCategory.THEMES) else displayCategories

internal fun storageCategoryLabel(category: StorageCategory, isProfile: Boolean): Int = when (category) {
    StorageCategory.OTHER_NZIK -> if (isProfile) R.string.storage_breakdown_other_profile_data
        else R.string.storage_breakdown_other_profiles_data
    StorageCategory.OTHER_USED -> R.string.storage_breakdown_other_device_data
    StorageCategory.FREE -> R.string.storage_breakdown_device_free
    else -> category.label
}

internal fun StorageBreakdown.displayChart(includeDevice: Boolean): StorageBreakdown {
    val order = if (includeDevice) listOf(StorageCategory.OTHER_USED) + displayCategories + StorageCategory.FREE
        else displayCategories
    val ordered = order.associateWith { bytes[it] ?: 0L }.filterValues { it > 0L }
    return StorageBreakdown(if (includeDevice) totalBytes else nzikBytes, ordered)
}

internal data class ProfileStorageUsage(
    val identity: ProfileStorageIdentity,
    val label: String,
    val bytes: Map<StorageCategory, Long>,
    val sharedItems: Set<ProfileDataItem> = emptySet(),
    val fileCategories: Set<StorageCategory> = emptySet(),
) {
    val chart: StorageBreakdown get() = StorageBreakdown(bytes.values.sum(), bytes)
}
