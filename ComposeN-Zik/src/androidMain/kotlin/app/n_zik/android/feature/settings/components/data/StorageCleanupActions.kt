package app.n_zik.android.feature.settings.components.data

import app.n_zik.android.R

internal enum class CleanupAction(
    val searchTargetId: String,
    val label: Int,
    val icon: Int,
    val description: Int,
    val dialogTitle: Int,
) {
    IMAGES(
        "data.cache.clear-images",
        R.string.settings_cache_clear_images_dialog_title,
        R.drawable.image,
        R.string.storage_cleanup_images_action_description,
        R.string.settings_cache_clear_images_dialog_title,
    ),
    STREAMING(
        "data.cache.clear-songs",
        R.string.storage_cleanup_clear_streaming_cache,
        R.drawable.music_file,
        R.string.storage_cleanup_streaming_action_description,
        R.string.storage_cleanup_clear_streaming_cache,
    ),
    DOWNLOADS(
        "data.cache.clear-downloads",
        R.string.storage_cleanup_clear_downloads,
        R.drawable.download,
        R.string.storage_cleanup_downloads_confirmed_description,
        R.string.storage_cleanup_clear_downloads,
    ),
    WAVEFORMS(
        "data.storage.clear-waveforms",
        R.string.storage_cleanup_waveforms_dialog_title,
        R.drawable.equalizer,
        R.string.storage_cleanup_waveforms_action_description,
        R.string.storage_cleanup_waveforms_dialog_title,
    ),
    NETWORK(
        "data.storage.cleanup.network",
        R.string.storage_cleanup_clear_network_cache,
        R.drawable.server,
        R.string.storage_cleanup_network_description,
        R.string.storage_cleanup_clear_network_cache,
    ),
    DIAGNOSTIC_LOGS(
        "data.storage.cleanup.diagnostic_logs",
        R.string.storage_cleanup_diagnostic_logs,
        R.drawable.trash,
        R.string.storage_cleanup_logs_action_description,
        R.string.storage_cleanup_diagnostic_logs,
    ),
    TEMPORARY_FILES(
        "data.storage.cleanup.temporary_files",
        R.string.storage_cleanup_clear_temporary_files,
        R.drawable.trash,
        R.string.storage_cleanup_temporary_action_description,
        R.string.storage_cleanup_clear_temporary_files,
    ),
    THEMES(
        "data.storage.cleanup.themes",
        R.string.storage_cleanup_clear_theme_cache,
        R.drawable.ui,
        R.string.storage_cleanup_theme_cache_description,
        R.string.storage_cleanup_clear_theme_cache,
    ),
    LYRICS(
        "data.storage.cleanup.lyrics",
        R.string.storage_cleanup_clear_lyrics,
        R.drawable.song_lyrics,
        R.string.storage_cleanup_lyrics_description,
        R.string.storage_cleanup_clear_lyrics,
    ),
    ALL(
        "data.storage.clear-all",
        R.string.storage_cleanup_all,
        R.drawable.trash,
        R.string.storage_cleanup_all_confirmed_description,
        R.string.storage_cleanup_all,
    ),
}

internal fun isStorageCleanupSearchTarget(id: String): Boolean = CleanupAction.entries.any { it.searchTargetId == id }

internal fun storageCleanupSearchLabels(id: String): List<Int> = CleanupAction.entries
    .firstOrNull { it.searchTargetId == id }
    ?.let { listOf(it.selectionLabel(), it.description) }
    .orEmpty()

internal fun CleanupAction.selectionLabel(): Int = when (this) {
    CleanupAction.IMAGES -> R.string.storage_cleanup_option_cached_images
    CleanupAction.STREAMING -> R.string.storage_cleanup_option_streamed_audio
    CleanupAction.WAVEFORMS -> R.string.storage_cleanup_option_waveforms
    CleanupAction.NETWORK -> R.string.storage_cleanup_option_network_cache
    CleanupAction.DIAGNOSTIC_LOGS -> R.string.storage_cleanup_option_diagnostic_logs
    CleanupAction.TEMPORARY_FILES -> R.string.storage_cleanup_option_temporary_files
    CleanupAction.THEMES -> R.string.storage_cleanup_option_theme_catalog
    CleanupAction.LYRICS -> R.string.storage_cleanup_option_fetched_lyrics
    CleanupAction.DOWNLOADS -> R.string.storage_cleanup_option_offline_downloads
    CleanupAction.ALL -> R.string.storage_cleanup_picker_title
}

internal fun CleanupAction.category(): StorageCategory = when (this) {
    CleanupAction.IMAGES -> StorageCategory.IMAGES
    CleanupAction.STREAMING -> StorageCategory.STREAMING
    CleanupAction.DOWNLOADS -> StorageCategory.DOWNLOADS
    CleanupAction.WAVEFORMS -> StorageCategory.WAVEFORMS
    CleanupAction.NETWORK -> StorageCategory.NETWORK
    CleanupAction.DIAGNOSTIC_LOGS -> StorageCategory.DIAGNOSTICS
    CleanupAction.TEMPORARY_FILES -> StorageCategory.TEMPORARY
    CleanupAction.THEMES -> StorageCategory.THEMES
    CleanupAction.LYRICS -> StorageCategory.LYRICS
    CleanupAction.ALL -> StorageCategory.OTHER_NZIK
}
