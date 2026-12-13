package com.iiitnr.inventoryapp.ui.components.demo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.demo.demoRoleTitle
import com.iiitnr.inventoryapp.data.demo.formatDemoCountdown
import com.iiitnr.inventoryapp.data.models.UserRole
import com.iiitnr.inventoryapp.ui.components.common.WideContentWidth
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/**
 * A quiet reminder that the data on screen is disposable. It sits above the
 * nav host so every screen shows the same reset countdown and role-switch
 * affordance without duplicating it in each top bar.
 */
@Composable
fun DemoBanner(
    secondsUntilReset: Long?,
    currentRole: UserRole?,
    onSwitchRole: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = MaterialTheme.inventoryColors.warning
    val background =
        lerp(
            start = MaterialTheme.colorScheme.surfaceContainerLow,
            stop = tint,
            fraction = if (LocalIsDarkTheme.current) 0.14f else 0.07f,
        )

    Surface(
        color = background,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier =
                    Modifier
                        .widthIn(max = WideContentWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Demo mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "· ${formatDemoCountdown(secondsUntilReset)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.weight(1f))
                currentRole?.let { role -> DemoRoleChip(role = role, tint = tint) }
                TextButton(
                    onClick = onSwitchRole,
                    modifier = Modifier.handCursor(),
                ) {
                    Text("Switch role")
                }
            }
        }
    }
}

@Composable
private fun DemoRoleChip(
    role: UserRole,
    tint: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = tint.copy(alpha = if (LocalIsDarkTheme.current) 0.24f else 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
    ) {
        Text(
            text = demoRoleTitle(role),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
