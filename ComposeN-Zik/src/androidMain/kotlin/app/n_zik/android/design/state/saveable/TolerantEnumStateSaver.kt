package app.n_zik.android.design.state.saveable

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope

/** Old auto-saved slots contain MutableState holding the serialized enum. */
internal class TolerantEnumStateSaver<E : Enum<E>>(
    private val default: E,
) : Saver<MutableState<E>, Any> {
    override fun SaverScope.save(value: MutableState<E>): String = value.value.name

    override fun restore(value: Any): MutableState<E> {
        val legacy = (value as? MutableState<*>)?.value ?: value
        val restored = default.declaringJavaClass.enumConstants?.firstOrNull {
            it === legacy || it.name == value
        }
        return mutableStateOf(restored ?: default)
    }
}
