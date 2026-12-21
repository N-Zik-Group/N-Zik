@file:JvmName("OnboardingProfileScreenKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.onboarding.components

/** First-composition behavior of the profile step, as a pure mapping (unit-tested in [OnboardingProfileStepActionTest]). */
enum class OnboardingProfileStepAction {
    /** Show the step as usual â€” the import restored no profile and the base has no custom name. */
    SHOW,

    /** Auto-advance â€” the import settled the clone's identity (restored profiles and/or base name). */
    AUTO_ADVANCE
}

/**
 * Profiles restored by the import step (a non-empty profile list â€” the state file
 * carries it), or a custom base name already stored (restored by the import), mean
 * the clone's identity is settled by the import: the step advances on its own, the
 * restored names and face sources are kept as-is, never silently overwritten (the
 * base without a custom name keeps the default name, renamable on the profiles
 * page). A database-only import restores no profile, so the step is still shown.
 */
fun profileStepInitialAction(
    baseHasCustomName: Boolean,
    importedProfilesPresent: Boolean
): OnboardingProfileStepAction =
    if (baseHasCustomName || importedProfilesPresent) OnboardingProfileStepAction.AUTO_ADVANCE
    else OnboardingProfileStepAction.SHOW
