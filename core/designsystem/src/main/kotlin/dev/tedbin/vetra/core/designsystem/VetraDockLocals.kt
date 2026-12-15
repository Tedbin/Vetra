package dev.tedbin.vetra.core.designsystem

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dynamically measured height of the compact floating bottom dock (excluding system
 * navigation bar insets). Equals `0.dp` when the dock is hidden or when a navigation rail
 * is active on medium/expanded screens.
 */
val LocalVetraBottomDockHeight = compositionLocalOf<Dp> { 0.dp }

/**
 * Dynamically computed bottom clearance (system navigation bar insets + measured bottom dock
 * height + FAB clearance when present) so scrollable screens can reserve exact bottom
 * `contentPadding` without hardcoded offsets that collide under large font or UI scales.
 *
 * Defaults to [VetraDockContentBottomPadding] when rendered outside `VetraAdaptiveScaffold`
 * (such as isolated previews or screenshot tests).
 */
val LocalVetraBottomDockClearance = compositionLocalOf<Dp> { VetraDockContentBottomPadding }
