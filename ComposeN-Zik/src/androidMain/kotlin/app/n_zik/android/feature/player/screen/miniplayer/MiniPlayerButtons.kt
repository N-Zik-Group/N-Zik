package app.n_zik.android.feature.player.screen.miniplayer

import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.feature.player.components.miniplayer.LocalMiniPlayerActionRowScrollable
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.miniPlayerSlot1Key
import app.n_zik.android.data.settings.miniPlayerSlot2Key
import app.n_zik.android.data.settings.miniPlayerSlot3Key
import app.n_zik.android.data.settings.miniPlayerSlot4Key
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showMiniPlayerAddToPlaylistKey
import app.n_zik.android.data.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.data.settings.showMiniPlayerDiscoverKey
import app.n_zik.android.data.settings.showMiniPlayerDownloadKey
import app.n_zik.android.data.settings.showMiniPlayerLikeKey
import app.n_zik.android.data.settings.showMiniPlayerLyricsKey
import app.n_zik.android.data.settings.showMiniPlayerPlayPauseKey
import app.n_zik.android.data.settings.showMiniPlayerQueueKey
import app.n_zik.android.data.settings.showMiniPlayerRadioKey
import app.n_zik.android.data.settings.showMiniPlayerRepeatKey
import app.n_zik.android.data.settings.showMiniPlayerShareKey
import app.n_zik.android.data.settings.showMiniPlayerShuffleKey
import app.n_zik.android.data.settings.showMiniPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showMiniPlayerSkipBackKey
import app.n_zik.android.data.settings.showMiniPlayerSkipForwardKey
import app.n_zik.android.data.settings.showMiniPlayerSleepTimerKey
import app.n_zik.android.data.settings.showMiniPlayerVisualizerKey
import org.json.JSONArray
import org.json.JSONException

internal val defaultMiniPlayerButtonOrder = listOf(
    "skip_back", "play_pause", "skip_forward", "audio_output",
    "queue", "shuffle", "smart_shuffle", "repeat", "radio", "sleep_timer",
    "like", "add_to_playlist", "download", "share", "discover", "lyrics", "visualizer",
)

internal fun parseMiniPlayerOrder(serialized: String): List<String> {
    if (serialized.isBlank()) return defaultMiniPlayerButtonOrder
    return try {
        val array = JSONArray(serialized)
        val savedIds = List(array.length()) { array.getString(it) }
            .filter { it in defaultMiniPlayerButtonOrder }
            .distinct()
        savedIds + defaultMiniPlayerButtonOrder.filterNot { it in savedIds }
    } catch (_: JSONException) {
        defaultMiniPlayerButtonOrder
    }
}

private data class MiniPlayerButtonSetting(val button: MiniPlayerButton, val key: String)

private val miniPlayerButtonSettings = mapOf(
    "play_pause" to MiniPlayerButtonSetting(MiniPlayerButton.PlayPause, showMiniPlayerPlayPauseKey),
    "skip_back" to MiniPlayerButtonSetting(MiniPlayerButton.SkipBack, showMiniPlayerSkipBackKey),
    "skip_forward" to MiniPlayerButtonSetting(MiniPlayerButton.SkipForward, showMiniPlayerSkipForwardKey),
    "shuffle" to MiniPlayerButtonSetting(MiniPlayerButton.Shuffle, showMiniPlayerShuffleKey),
    "smart_shuffle" to MiniPlayerButtonSetting(MiniPlayerButton.SmartShuffle, showMiniPlayerSmartShuffleKey),
    "repeat" to MiniPlayerButtonSetting(MiniPlayerButton.Repeat, showMiniPlayerRepeatKey),
    "like" to MiniPlayerButtonSetting(MiniPlayerButton.Like, showMiniPlayerLikeKey),
    "add_to_playlist" to MiniPlayerButtonSetting(MiniPlayerButton.AddToPlaylist, showMiniPlayerAddToPlaylistKey),
    "download" to MiniPlayerButtonSetting(MiniPlayerButton.Download, showMiniPlayerDownloadKey),
    "share" to MiniPlayerButtonSetting(MiniPlayerButton.Share, showMiniPlayerShareKey),
    "radio" to MiniPlayerButtonSetting(MiniPlayerButton.Radio, showMiniPlayerRadioKey),
    "audio_output" to MiniPlayerButtonSetting(MiniPlayerButton.AudioOutput, showMiniPlayerAudioOutputKey),
    "sleep_timer" to MiniPlayerButtonSetting(MiniPlayerButton.SleepTimer, showMiniPlayerSleepTimerKey),
    "lyrics" to MiniPlayerButtonSetting(MiniPlayerButton.Lyrics, showMiniPlayerLyricsKey),
    "visualizer" to MiniPlayerButtonSetting(MiniPlayerButton.Visualizer, showMiniPlayerVisualizerKey),
    "queue" to MiniPlayerButtonSetting(MiniPlayerButton.Queue, showMiniPlayerQueueKey),
    "discover" to MiniPlayerButtonSetting(MiniPlayerButton.Discover, showMiniPlayerDiscoverKey),
)

private val legacyMiniPlayerSlotKeys = listOf(miniPlayerSlot1Key, miniPlayerSlot2Key, miniPlayerSlot3Key, miniPlayerSlot4Key)
private val defaultVisibleMiniPlayerButtonIds = setOf("skip_back", "play_pause", "skip_forward", "audio_output")

internal data class MiniPlayerButtonConfiguration(
    val order: List<String>,
    val visibleIds: Set<String>,
)

internal fun readMiniPlayerButtonConfiguration(preferences: Map<String, *>): MiniPlayerButtonConfiguration {
    val serialized = preferences[miniPlayerButtonOrderKey] as? String ?: ""
    val legacyOrder = if (serialized.isBlank() && miniPlayerButtonSettings.values.none { it.key in preferences }) {
        legacyMiniPlayerSlotKeys.mapNotNull { key ->
            val value = (preferences[key] as? String)?.trim().orEmpty()
            miniPlayerButtonSettings.entries.firstOrNull { (id, setting) ->
                id.equals(value, ignoreCase = true) || setting.button.name.equals(value, ignoreCase = true)
            }?.key
        }.distinct()
    } else emptyList()
    if (legacyOrder.isNotEmpty()) {
        return MiniPlayerButtonConfiguration(
            legacyOrder + defaultMiniPlayerButtonOrder.filterNot { it in legacyOrder },
            legacyOrder.toSet(),
        )
    }
    return MiniPlayerButtonConfiguration(
        parseMiniPlayerOrder(serialized),
        miniPlayerButtonSettings.keys.filterTo(mutableSetOf()) { id ->
            val preference = miniPlayerButtonSettings.getValue(id)
            preferences[preference.key] as? Boolean ?: (id in defaultVisibleMiniPlayerButtonIds)
        },
    )
}

@Composable
internal fun rememberMiniPlayerButtons(): List<MiniPlayerButton> {
    val prefs = LocalContext.current.preferences
    val configuration = remember(prefs) { mutableStateOf(readMiniPlayerButtonConfiguration(prefs.all)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { source, key ->
            if (key == null || key == miniPlayerButtonOrderKey || key in legacyMiniPlayerSlotKeys ||
                miniPlayerButtonSettings.values.any { it.key == key }
            ) {
                configuration.value = readMiniPlayerButtonConfiguration(source.all)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        configuration.value = readMiniPlayerButtonConfiguration(prefs.all)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val current = configuration.value
    return remember(current) {
        current.order.filter { it in current.visibleIds }.map { miniPlayerButtonSettings.getValue(it).button }
    }
}

@Composable
internal fun MiniPlayerActionRow(
    horizontalArrangement: Arrangement.Horizontal,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val scrollable = scroll.maxValue > 0
    CompositionLocalProvider(LocalMiniPlayerActionRowScrollable provides scrollable) {
        Row(
            modifier = modifier.horizontalScroll(scroll, enabled = scrollable),
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
