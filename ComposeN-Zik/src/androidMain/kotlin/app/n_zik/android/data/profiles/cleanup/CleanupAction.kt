package app.n_zik.android.data.profiles.cleanup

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
