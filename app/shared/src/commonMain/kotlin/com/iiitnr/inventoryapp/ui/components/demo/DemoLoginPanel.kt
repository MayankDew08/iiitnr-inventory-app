package com.iiitnr.inventoryapp.ui.components.demo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.demo.demoRoleHint
import com.iiitnr.inventoryapp.data.models.DemoRole
import com.iiitnr.inventoryapp.data.models.UserRole
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/**
 * Replaces the Google sign-in cards when the server advertises demo mode. Every
 * role is one tap away, with the same card language as the regular login.
 */
@Composable
fun DemoLoginPanel(
    roles: List<DemoRole>,
    isSwitching: Boolean,
    errorMessage: String?,
    onSelectRole: (UserRole) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DemoLoginHeader()
        roles.forEach { demoRole ->
            DemoRoleCard(
                demoRole = demoRole,
                subtitle = demoRoleHint(demoRole.role),
                isBusy = isSwitching,
                enabled = !isSwitching,
                onClick = { onSelectRole(demoRole.role) },
            )
        }
        errorMessage?.let { message ->
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun DemoLoginHeader() {
    val tint = MaterialTheme.inventoryColors.warning
    val panelColor =
        lerp(
            start = MaterialTheme.colorScheme.surfaceContainerLow,
            stop = tint,
            fraction = if (LocalIsDarkTheme.current) 0.14f else 0.07f,
        )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = panelColor,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Ephemeral demo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text =
                    "Shared sandbox data resets automatically. Pick a role to explore it — " +
                        "no Google account or password needed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
