package app.n_zik.android.feature.settings.dialog.toolbar

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface

internal object PodcastToolbarSettingsDialog : CustomToolbarSettingsDialog(
    entryId = "ui.toolbar.podcast",
    label = R.string.settings_toolbar_online_podcast,
    icon = R.drawable.musical_notes,
    surfaces = listOf(ToolbarSurface.PODCAST),
)
