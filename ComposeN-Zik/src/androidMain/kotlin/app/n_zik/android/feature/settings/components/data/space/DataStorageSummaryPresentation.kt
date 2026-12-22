package app.n_zik.android.feature.settings.components.data.space

import java.text.NumberFormat
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.data.profiles.legacy.LegacySeparationStatus
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.design.glass.controls.glassChipBackground
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility

@Composable
internal fun StorageSeparationPending(profiles: List<ProfileStorageUsage>, selected: ProfileStorageUsage?) {
    val consumers = profiles.filter { it.identity.id != DEFAULT_PROFILE_ID }
    val pending = selected?.let { profile -> profile.sharedItems.map { profile to it } }
        ?: consumers.flatMap { profile -> profile.sharedItems.map { profile to it } }
    val failures by LegacySeparationStatus.failures.collectAsStateWithLifecycle()
    val reasons = pending.map { (profile, item) ->
        val cause = failures[profile.identity to item] ?: if (profile.identity.id == DEFAULT_PROFILE_ID) {
            consumers.firstNotNullOfOrNull { failures[it.identity to item] }
        } else null
        val label = stringResource(when (item) {
            ProfileDataItem.DOWNLOADS -> StorageCategory.DOWNLOADS.label
            ProfileDataItem.MEDIA_CACHE -> StorageCategory.STREAMING.label
            ProfileDataItem.IMAGES -> StorageCategory.IMAGES.label
            ProfileDataItem.WAVEFORMS -> StorageCategory.WAVEFORMS.label
        })
        val reason = stringResource(when (cause) {
            LegacySeparationStatus.Cause.CONFLICT -> R.string.storage_separation_conflict
            LegacySeparationStatus.Cause.QUOTA -> R.string.storage_separation_quota
            LegacySeparationStatus.Cause.SPACE -> R.string.storage_separation_space
            LegacySeparationStatus.Cause.UNVERIFIED, null -> R.string.storage_separation_unverified
        })
        if (selected == null) "${profile.label} · $label · $reason" else "$label · $reason"
    }
    SettingsEntryVisibility(visible = pending.isNotEmpty()) {
        OtherSettingsEntry(
            title = stringResource(R.string.storage_separation_retry),
            text = reasons.joinToString("\n"),
            icon = R.drawable.refresh,
            modifier = Modifier.testTag("data.storage.separation.pending"),
            onClick = { if (pending.isNotEmpty()) RestartAppDialog.showDialog() },
        )
    }
}

@Composable
internal fun storageSectionTitle(profile: ProfileStorageUsage?): String {
    if (profile == null) return stringResource(R.string.storage_breakdown_nzik_section)
    val context = LocalContext.current
    val label = if (isProcessStorageProfile(context, profile.identity.id)) R.string.storage_breakdown_named_active_profile
        else R.string.storage_breakdown_named_inactive_profile
    return stringResource(label, profile.label)
}

@Composable
internal fun StorageScopeSummary(volume: StorageBreakdown?, profile: ProfileStorageUsage?) {
    val context = LocalContext.current
    val ownBytes = profile?.chart?.nzikBytes ?: volume?.nzikBytes
    val free = volume?.bytes?.getValue(StorageCategory.FREE)
    val chart = (profile?.chart ?: volume)?.displayChart(includeDevice = profile == null)
    val section = storageSectionTitle(profile)
    val totalLabel = stringResource(
        if (profile == null) R.string.storage_breakdown_nzik_total else R.string.storage_breakdown_profile_total,
    )
    val content: @Composable (StorageChartScope?) -> Unit = { chartScope ->
        StorageSectionBand(section, if (chart == null) Modifier else Modifier.testTag("data.storage.nzik-section"))
        if (chart == null || chart.totalBytes > 0) {
            Spacer(Modifier.height(16.dp))
            ShimmerSlot(chart == null, placeholder = {
                Spacer(Modifier.fillMaxWidth().height(20.dp).clip(CircleShape).shimmerEffect())
            }) {
                if (chartScope != null && chart != null) {
                    val barTotal = Formatter.formatShortFileSize(context, chart.totalBytes)
                    val description = if (profile == null) {
                        stringResource(R.string.storage_breakdown_device_bar_accessibility, barTotal)
                    } else {
                        stringResource(R.string.storage_breakdown_bar_accessibility, section, barTotal)
                    }
                    chartScope.Bar(description)
                }
            }
            Spacer(Modifier.height(7.dp))
        } else Spacer(Modifier.height(4.dp))
        storageAppCategories(profile != null).forEach { category ->
            val bytes = chart?.let { it.bytes[category] ?: 0L }
            val label = stringResource(storageCategoryLabel(category, profile != null))
            StorageAmountRow(label, bytes, category.color, chart = chartScope, category = category)
        }
        Spacer(Modifier.height(12.dp))
        StorageAmountRow(
            totalLabel,
            ownBytes,
            emphasizeLabel = true,
            modifier = if (chart == null) Modifier else Modifier.testTag("data.storage.used"),
        )

        if (profile == null) {
            Column(if (chart == null) Modifier else Modifier.testTag("data.storage.device")) {
                Spacer(Modifier.height(16.dp))
                StorageSectionBand(stringResource(R.string.storage_breakdown_device_section))
                Spacer(Modifier.height(7.dp))
                val other = volume?.bytes?.getValue(StorageCategory.OTHER_USED)
                StorageAmountRow(
                    stringResource(R.string.storage_breakdown_other_device_data),
                    other,
                    StorageCategory.OTHER_USED.color,
                    chart = chartScope,
                    category = StorageCategory.OTHER_USED,
                )
                StorageAmountRow(
                    stringResource(R.string.storage_breakdown_device_free),
                    free,
                    StorageCategory.FREE.color,
                    chart = chartScope,
                    category = StorageCategory.FREE,
                )
                Spacer(Modifier.height(12.dp))
                StorageAmountRow(
                    stringResource(R.string.storage_breakdown_device_capacity),
                    volume?.totalBytes,
                    emphasizeLabel = true,
                    compact = true,
                )
            }
            StorageUsagePercentage(if (volume != null && free != null) volume.totalBytes - free else null, volume?.totalBytes)
        }
    }
    StorageChart(chart ?: StorageBreakdown(0L, emptyMap())) { content(if (chart == null) null else this) }
}

@Composable
private fun storageUsagePercentageText(used: Long, capacity: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val ratio = if (capacity > 0L) (used.toDouble() / capacity).coerceIn(0.0, 1.0) else 0.0
    return if (ratio > 0.0 && ratio < 0.01) {
        stringResource(R.string.storage_breakdown_under_percent, formatter.format(0.01))
    } else formatter.format(ratio)
}

@Composable
private fun StorageUsagePercentage(used: Long?, capacity: Long?) {
    val style = typography().xxs.semiBold.copy(color = colorPalette().text)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(stringResource(R.string.storage_breakdown_usage), Modifier.weight(1f), style = style)
        ShimmerSlot(used == null || capacity == null, placeholder = {
            StorageAmountPlaceholder()
        }) {
            BasicText(
                text = storageUsagePercentageText(requireNotNull(used), requireNotNull(capacity)),
                modifier = Modifier.testTag("data.storage.chart.percentage"),
                style = style.copy(textAlign = TextAlign.End),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StorageSectionBand(label: String, modifier: Modifier = Modifier) {
    val palette = colorPalette()
    BasicText(
        text = label,
        modifier = modifier.fillMaxWidth()
            .glassChipBackground(palette.accent, thumbnailShape())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = typography().xxs.semiBold.copy(color = palette.onAccent),
    )
}

@Composable
internal fun StorageAmountRow(
    label: String,
    bytes: Long?,
    marker: Color? = null,
    emphasizeLabel: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    chart: StorageChartScope? = null,
    category: StorageCategory? = null,
) {
    val context = LocalContext.current
    val palette = colorPalette()
    val normal = palette.text
    val color = if (chart != null && category != null) chart.color(category, normal) else normal
    val row = if (chart != null && category != null) chart.row(category) else Modifier.semantics(mergeDescendants = true) {}
    val style = typography().xxs.copy(color = color)
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = if (compact) 18.dp else 30.dp)
            .then(row),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (marker != null) {
            val dotColor = if (chart != null && category != null) chart.color(category, marker) else marker
            val dot = if (chart != null && category != null) chart.marker(category) else Modifier
            Box(Modifier.size(10.dp).then(dot).background(dotColor, CircleShape))
        }
        BasicText(text = label, modifier = Modifier.weight(1f), style = if (emphasizeLabel) style.semiBold else style)
        ShimmerSlot(bytes == null, placeholder = {
            StorageAmountPlaceholder()
        }) {
            BasicText(
                text = Formatter.formatShortFileSize(context, requireNotNull(bytes)),
                style = style.semiBold.copy(textAlign = TextAlign.End),
            )
        }
    }
}

@Composable
private fun StorageAmountPlaceholder() {
    Spacer(Modifier.size(width = 42.dp, height = 10.dp).clip(thumbnailShape()).shimmerEffect())
}
