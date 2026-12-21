package app.n_zik.android.app.navigation.policy

import androidx.compose.runtime.staticCompositionLocalOf

/** Opens the page queue without adding a transient destination that changes navigation insets. */
val LocalMiniPlayerQueueRequest = staticCompositionLocalOf<(() -> Unit)?> { null }
