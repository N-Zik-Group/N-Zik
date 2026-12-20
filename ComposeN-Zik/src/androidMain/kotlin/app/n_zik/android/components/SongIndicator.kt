package app.n_zik.android.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.controls.explicitBadgeIconId
import app.n_zik.android.components.glass.controls.glassExplicitBadgeBackground
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.tab.toolbar.Clickable
import app.n_zik.android.components.tab.toolbar.Icon
import app.n_zik.android.ui.styling.uiRoundnessShape

internal interface SongIndicator: Icon {
    override val sizeDp: Dp
        get() = 18.dp
    override val color: Color
        @Composable
        get() = colorPalette().accent

    override fun onShortClick() { /* Does nothing */ }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun ToolBarButton() {
        if (iconId == R.drawable.explicit) {
            app.n_zik.android.components.ExplicitBadge(
                color = if (isEnabled) color else color.copy(alpha = 0.5f),
                modifier = this.modifier.size(sizeDp),
            )
            Spacer(Modifier.padding(horizontal = 3.dp))
            return
        }
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = this.modifier
                .size(sizeDp)
                .then(if (iconId == R.drawable.explicit) Modifier.glassExplicitBadgeBackground() else Modifier)
                .clip(uiRoundnessShape())
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = glassGlobalIndication(ripple(
                        bounded = false,
                        radius = 20.dp
                    )),
                    enabled = isEnabled,
                    onClick = ::onShortClick,
                    onLongClick = {
                        if (this is Clickable)
                            this.onLongClick()
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(if (iconId == R.drawable.explicit) explicitBadgeIconId() else iconId),
                contentDescription = null,
                modifier = Modifier.size(sizeDp),
                tint = if (isEnabled) color else color.copy(alpha = 0.5f)
            )
        }

        Spacer( Modifier.padding(horizontal = 3.dp) )
    }
}
