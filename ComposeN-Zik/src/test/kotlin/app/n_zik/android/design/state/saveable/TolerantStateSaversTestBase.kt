package app.n_zik.android.design.state.saveable

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope

internal abstract class TolerantStateSaversTestBase {
    /** Minimal [SaverScope] for exercising `Saver.save` on the JVM. */
    protected val scope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    /** The exact crash payload of 15:23:55: a saved `List<Any>` delivered to a Boolean slot. */
    protected val crashPayload: Any = ArrayList<Any>()

    protected fun <T, S : Any> Saver<T, S>.saveIn(sc: SaverScope, value: T): S? =
        with(sc) { save(value) }
}
