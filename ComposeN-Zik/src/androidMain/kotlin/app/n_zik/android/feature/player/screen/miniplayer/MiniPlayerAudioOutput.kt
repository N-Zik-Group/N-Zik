package app.n_zik.android.feature.player.screen.miniplayer

import android.content.Context
import android.content.Intent
import android.os.Build
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.player.menu.AudioDeviceMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.helpers.toast.Toaster

internal fun openMiniPlayerAudioOutput(context: Context, menuState: MenuState) {
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            menuState.display {
                AudioDeviceMenu(onDismiss = menuState::hide)
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
            val intent = Intent("android.settings.panel.action.MEDIA_OUTPUT").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            kotlin.runCatching {
                context.startActivity(intent)
            }.onFailure { e ->
                Timber.tag("MiniPlayer").w(e, "MEDIA_OUTPUT panel not available, trying broadcast fallback")
                val broadcastIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
                    setPackage("com.android.systemui")
                    putExtra("package_name", context.packageName)
                }
                @Suppress("DEPRECATION")
                val receivers = context.packageManager.queryBroadcastReceivers(broadcastIntent, 0)
                if (receivers.isNotEmpty()) {
                    context.sendBroadcast(broadcastIntent)
                } else {
                    Timber.tag("MiniPlayer").w("No broadcast receiver found for LAUNCH_MEDIA_OUTPUT_DIALOG")
                    Toaster.w(R.string.audio_output_not_supported)
                }
            }
        }
        else -> {
            Toaster.w(R.string.audio_output_android_10_required_message)
        }
    }
}
