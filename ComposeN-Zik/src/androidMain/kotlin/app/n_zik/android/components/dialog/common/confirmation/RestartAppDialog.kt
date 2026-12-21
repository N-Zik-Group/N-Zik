package app.n_zik.android.components.dialog.common.confirmation

import kotlin.system.exitProcess
import android.app.Activity
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.download.services.MyDownloadService
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.intents.intent

object RestartAppDialog: ConfirmDialog {

    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.common_restart_required_title )

    override var isActive: Boolean by mutableStateOf(false)
    override fun requestDismiss() = Unit

    override fun onConfirm() {
        MyDownloadHelper.cancelOfflineDownloadsForExit()
        appContext().stopService( appContext().intent<PlayerServiceModern>() )
        appContext().stopService( appContext().intent<MyDownloadService>() )

        // Close other activities
        (appContext() as? Activity)?.finishAffinity()

        // Close app with exit 0 notify that no problem occurred
        exitProcess( 0 )
    }

    @Composable
    override fun Buttons() = ButtonRow(
        buttons = listOf(
            DialogButton(
                text = stringResource(R.string.common_action_close_app),
                onClick = ::onConfirm,
                danger = true
            )
        )
    )

    @Composable
    override fun DialogBody() {
        BasicText(
            text = stringResource( R.string.common_restart_required_message, BuildConfig.APP_NAME ),
            style = typography().xs.copy( color = colorPalette().text )
        )
    }
}
