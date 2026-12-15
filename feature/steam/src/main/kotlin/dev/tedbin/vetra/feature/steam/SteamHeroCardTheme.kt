package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Minimal neutral theme identifier retained for internal compatibility.
 * Steam Guard cards use 1Password 8 / Ente Auth neutral `14.dp` zero-shadow surfaces
 * rather than colored hero banners.
 */
internal enum class SteamCardTheme {
    NEUTRAL,
}

internal fun Modifier.steamCardBackdrop(
    @Suppress("UNUSED_PARAMETER") theme: SteamCardTheme = SteamCardTheme.NEUTRAL,
    @Suppress("UNUSED_PARAMETER") showBorder: Boolean = false,
): Modifier = this.clip(RoundedCornerShape(14.dp))
