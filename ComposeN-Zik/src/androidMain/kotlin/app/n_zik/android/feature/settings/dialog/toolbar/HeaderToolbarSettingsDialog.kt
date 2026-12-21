package app.n_zik.android.feature.settings.dialog.toolbar

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface

internal object HeaderToolbarSettingsDialog : CustomToolbarSettingsDialog(
    entryId = "ui.toolbar.header",
    label = R.string.settings_toolbar_global_header,
    icon = R.drawable.person,
    surfaces = listOf(ToolbarSurface.HEADER),
)
