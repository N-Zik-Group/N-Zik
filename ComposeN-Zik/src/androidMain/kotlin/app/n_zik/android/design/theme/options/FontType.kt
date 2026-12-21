package app.n_zik.android.design.theme.options

import androidx.compose.runtime.Composable
import app.n_zik.android.core.resources.TextView

enum class FontType: TextView {
    Rubik,
    Poppins;

    override val text: String
        @Composable
        get() = this.name
}
