@file:JvmName("ButtonKt")

package app.n_zik.android.app.navigation.tabs.toolbar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key

@FunctionalInterface
interface Button {
    val toolbarIdentity: Any get() = javaClass

    @Composable
    fun ToolBarButton()
}

@Composable
internal fun List<Button>.RenderToolbarButtons() {
    val occurrences = mutableMapOf<Any, Int>()
    for (button in this) {
        val identity = button.toolbarIdentity
        val occurrence = occurrences.getOrDefault(identity, 0)
        occurrences[identity] = occurrence + 1
        key(identity, occurrence) { button.ToolBarButton() }
    }
}
