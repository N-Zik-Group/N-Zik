/*
 * Adapted from AndroidX AnimationModifier.kt.
 * Copyright 2020 The Android Open Source Project
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under
 * the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF
 * ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package app.n_zik.android.feature.player.components.information

import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.material.surfaces.unclippedGlassContentSize
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial

/** Retains sizing while letting metadata and repositioned transport overdraw their slots. */
@Composable
fun Modifier.playerInfoAwareContentSize(
    modernInfo: Boolean,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerInformation),
): Modifier {
    val settings = settings.inScope(GlassScope.PlayerInformation)
    val iconsVisible by rememberPreference(playerInfoShowIconsKey, true)
    val railVisible = modernInfo && iconsVisible && (settings.usesGlassMaterial(GlassArea.ActionButtons) ||
        settings.usesGlassContour(GlassArea.ActionButtons))
    // PlayerTransportCenter can move the transport beyond this measured controls box.
    // Essential metadata and hidden icon rails need that overflow just as Modern rails do.
    return if (settings.enabled || railVisible || LocalPlayerTransportGeometry.current != null)
        unclippedGlassContentSize(useBoundedHeightAfterNaturalLookahead = true) else animateContentSize()
}
