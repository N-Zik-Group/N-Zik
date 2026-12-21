package app.n_zik.android.data.settings.options

import androidx.annotation.Size
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ExoPlayerDiskDownloadCacheMaxSize(
    @Size val megabytes: Int
): TextView {
    `Disabled`( 16 ),
    `32MB`( 32 ),
    `512MB`( 512 ),
    `1GB`( 1024 ),
    `2GB`( 2048 ),
    `4GB`( 4096 ),
    `8GB`( 8192 ),
    Unlimited( 0 );

    val bytes: Long = megabytes.times( 1000L ).times( 1000 )

    /** Configured quota for persistent downloads. Disabled can still use a temporary cache. */
    internal val persistentMaxBytes: Long?
        get() = when (this) {
            Unlimited -> null
            Disabled -> 0L
            else -> bytes
        }

    override val text: String
        @Composable
        get() = when ( this ) {
            Disabled -> stringResource( R.string.common_action_turn_off )
            Unlimited -> stringResource( R.string.common_limit_unlimited_label )
            else -> this.name
        }
}
