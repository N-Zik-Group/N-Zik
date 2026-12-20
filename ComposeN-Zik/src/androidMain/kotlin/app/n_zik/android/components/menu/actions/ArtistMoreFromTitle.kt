package app.n_zik.android.components.menu.actions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.core.metadata.cleanPrefix

@Composable
internal fun artistMoreFromTitle(artistName: String?): String =
    stringResource(R.string.artist_more_from_format, cleanPrefix(artistName.orEmpty()))
