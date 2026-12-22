package app.n_zik.android.feature.onboarding.components

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.selection.SettingsChoiceRadio
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardRowOutset
import app.n_zik.android.feature.settings.components.common.controls.settingsCardRowHorizontalPadding
import app.n_zik.android.design.feedback.horizontalLayoutOutset
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.feature.profiles.screen.faceSourceIcon
import app.n_zik.android.feature.profiles.screen.faceSourceLabel
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_DISCORD
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_LASTFM
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_PROFILE
import app.n_zik.android.data.profiles.preferences.FACE_SOURCE_YOUTUBE
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.semiBold

/** The four face sources, in selector order - the name source and the avatar
 * source share the same options, labels and icons as the settings face card. */
private val faceSources = listOf(
    FACE_SOURCE_PROFILE,
    FACE_SOURCE_YOUTUBE,
    FACE_SOURCE_DISCORD,
    FACE_SOURCE_LASTFM,
)

@Composable
internal fun FaceSourceOptions(
    title: String,
    selection: String,
    lockedSources: Set<String>,
    marqueeEnabled: Boolean,
    onSelect: (String) -> Unit,
) {
    CardCategoryLabel(title, Modifier.padding(top = 8.dp))
    Column(Modifier.selectableGroup()) {
        faceSources.forEach { option ->
            FaceSourceOptionRow(
                option = option,
                selected = selection == option,
                locked = option in lockedSources,
                marqueeEnabled = marqueeEnabled,
                onSelect = { onSelect(option) },
            )
        }
    }
}

@Composable
private fun FaceSourceOptionRow(
    option: String,
    selected: Boolean,
    locked: Boolean,
    marqueeEnabled: Boolean,
    onSelect: () -> Unit,
) {
    val palette = colorPalette()
    val outset = LocalSettingsCardRowOutset.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .horizontalLayoutOutset(outset)
            .fillMaxWidth()
            .clip(uiRoundnessShape())
            .selectable(selected = selected, enabled = !locked, role = Role.RadioButton, onClick = onSelect)
            .alpha(if (locked) 0.5f else 1f)
            .conditional(selected) { background(palette.accent.copy(alpha = 0.1f)) }
            .padding(horizontal = settingsCardRowHorizontalPadding(outset), vertical = 8.dp)
    ) {
        Icon(
            painter = painterResource(faceSourceIcon(option)),
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(32.dp)
                .iconBadgeBackground(palette.accent.copy(alpha = 0.1f), uiRoundnessShape())
                .padding(8.dp)
        )

        Text(
            text = faceSourceLabel(option),
            style = typography().xs.semiBold,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).profileMarquee(marqueeEnabled)
        )

        if (locked) {
            Text(
                text = stringResource(R.string.profile_identity_source_not_connected),
                style = typography().xxs,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.5f, fill = false).profileMarquee(marqueeEnabled)
            )
        } else {
            SettingsChoiceRadio(selected = selected)
        }
    }
}

internal fun Modifier.profileMarquee(enabled: Boolean): Modifier =
    conditional(enabled) { basicMarquee(iterations = Int.MAX_VALUE) }
