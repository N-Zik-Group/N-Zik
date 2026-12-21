package app.n_zik.android.app.startup

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.MainActivity
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.integration.widgets.NZikWidgetManager
import app.n_zik.android.integration.widgets.PlaylistWidgetRefreshWorker

@UnstableApi
internal class MainActivityPlayerBinding(private val activity: MainActivity) {
    var binder by mutableStateOf<PlayerServiceModern.Binder?>(null)
        private set
    var isBound = false
        private set
    private var widgetLocaleRefreshPending = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service is PlayerServiceModern.Binder) {
                binder = service
                if (widgetLocaleRefreshPending) {
                    widgetLocaleRefreshPending = false
                    service.refreshArtworkWidgets()
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }

    fun bind() {
        runCatching {
            isBound = activity.bindService(
                activity.intent<PlayerServiceModern>(), serviceConnection, Context.BIND_AUTO_CREATE,
            )
        }.onFailure {
            Timber.tag("MainActivity").e("onStart bindService ${it.stackTraceToString()}")
        }
    }

    fun unbind() {
        if (!isBound) return
        runCatching { activity.unbindService(serviceConnection) }.onFailure {
            Timber.tag("MainActivity").e(it, "Failed to unbind the player service")
        }
        isBound = false
        binder = null
    }

    fun refreshWidgetLocale() {
        PlaylistWidgetRefreshWorker.schedule(activity.applicationContext)
        val player = binder
        if (player != null) player.refreshArtworkWidgets()
        else if (PlayerServiceModern.isRunning) widgetLocaleRefreshPending = true
        else activity.lifecycleScope.launch(NzikDispatchers.DATA) {
            NZikWidgetManager.updateIdleWidgets(activity)
        }
    }
}
