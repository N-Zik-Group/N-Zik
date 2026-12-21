package app.n_zik.android.integration.bridge.session

import app.n_zik.android.bridge.BridgeStopCode
import app.n_zik.android.bridge.ServerStoppedFrame

internal fun serverStoppedFrame(code: BridgeStopCode): ServerStoppedFrame = ServerStoppedFrame(
    code = code,
    message = when (code) {
        BridgeStopCode.STOP_USER -> "Server stopped from the phone"
        BridgeStopCode.AUTO_STOP -> "Server stopped automatically"
        BridgeStopCode.TIMEOUT -> "Android background time limit reached"
    },
)
