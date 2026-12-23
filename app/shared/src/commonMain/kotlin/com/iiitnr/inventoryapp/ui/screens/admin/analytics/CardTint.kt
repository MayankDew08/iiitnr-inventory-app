package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme

/** Colours of a card that may need attention, per docs/ui-conventions.md. */
internal class CardTint(
    val container: Color,
    val border: Color,
)

/** Neutral when [active] is false; otherwise [hue] blended onto the surface with a matching border. */
@Composable
internal fun cardTint(
    hue: Color,
    active: Boolean,
): CardTint {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    if (!active) return CardTint(surface, MaterialTheme.colorScheme.outlineVariant)
    val amount = if (LocalIsDarkTheme.current) 0.14f else 0.07f
    return CardTint(lerp(surface, hue, amount), hue.copy(alpha = 0.35f))
}
