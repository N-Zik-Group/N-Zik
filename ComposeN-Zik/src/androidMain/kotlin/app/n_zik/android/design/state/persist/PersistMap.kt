package app.n_zik.android.design.state.persist

import androidx.compose.runtime.compositionLocalOf

typealias PersistMap = HashMap<String, Any?>

val LocalPersistMap = compositionLocalOf<PersistMap?> { 
    // Don't log error when PersistMap is not available (it's disabled)
    null 
}
