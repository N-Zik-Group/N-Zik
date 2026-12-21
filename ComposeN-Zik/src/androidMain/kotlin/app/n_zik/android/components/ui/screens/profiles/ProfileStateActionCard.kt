package app.n_zik.android.components.ui.screens.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.components.ui.loading.ItemTextPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.ui.semiBold

/** Action card for profile creation and archive import or export. */
@Composable
internal fun ProfileStateActionCard(
    icon: Int,
    title: String,
    description: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = colorPalette()
    ProfileCardSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        onClick = onClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .iconBadgeBackground(palette.accent.copy(alpha = 0.1f), uiRoundnessShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    tint = palette.accent,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = title,
                    style = typography().s.semiBold.copy(color = palette.text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                ShimmerSlot(description == null, placeholder = {
                    ItemTextPlaceholder(null, typography().xxs, width = 0.62f)
                }) {
                    BasicText(
                        text = requireNotNull(description),
                        style = typography().xxs.copy(color = palette.textSecondary),
                    )
                }
            }
        }
    }
}
