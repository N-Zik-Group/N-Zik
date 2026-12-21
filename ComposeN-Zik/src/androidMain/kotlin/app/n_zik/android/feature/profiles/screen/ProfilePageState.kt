package app.n_zik.android.feature.profiles.screen

import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.preferences.ProfileFace

/** One card row of the profiles page, resolved off the composition (DATA dispatcher). */
internal data class ProfileRow(
    val owner: ProfileStorageIdentity,
    val displayName: String,
    val face: ProfileFace,
    val lastUsed: Long?,
    val dbSizeBytes: Long?,
    val settingsSizeBytes: Long?,
    /** Sizes of the profile's separate data directories. */
    val imagesSizeBytes: Long?,
    val songCacheSizeBytes: Long?,
    val downloadsSizeBytes: Long?,
    /** The items the profile shares with the base (the sharing toggles' state). */
    val sharedItems: Set<ProfileDataItem>,
) {
    val id: String get() = owner.id
}

/** Whole page state: the active profile, the base-first card rows and the export eligibility. */
internal data class ProfilePageState(
    val activeId: String,
    val rows: List<ProfileRow>,
    val hasState: Boolean,
)
