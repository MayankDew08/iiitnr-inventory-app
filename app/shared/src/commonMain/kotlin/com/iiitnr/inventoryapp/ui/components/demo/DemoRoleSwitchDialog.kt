package com.iiitnr.inventoryapp.ui.components.demo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.demo.demoRoleHint
import com.iiitnr.inventoryapp.data.models.DemoRole
import com.iiitnr.inventoryapp.data.models.UserRole

/**
 * Role picker used both after login (banner) and from the pending-account
 * screen. Selecting a role replaces the token; the caller rebuilds navigation
 * so no stale per-role ViewModel survives the switch.
 */
@Composable
fun DemoRoleSwitchDialog(
    roles: List<DemoRole>,
    currentRole: UserRole?,
    isSwitching: Boolean,
    errorMessage: String?,
    onSelectRole: (UserRole) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isSwitching) onDismiss() },
        title = { Text("Switch demo role") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text =
                        "You are signed in as a demo account. Switching roles replaces the session " +
                            "and reloads permissions instantly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                roles.forEach { demoRole ->
                    DemoRoleCard(
                        demoRole = demoRole,
                        subtitle = demoRole.email.ifBlank { demoRoleHint(demoRole.role) },
                        isCurrent = demoRole.role == currentRole,
                        isBusy = isSwitching,
                        enabled = !isSwitching,
                        onClick = { onSelectRole(demoRole.role) },
                    )
                }
                errorMessage?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isSwitching) { Text("Close") }
        },
    )
}
