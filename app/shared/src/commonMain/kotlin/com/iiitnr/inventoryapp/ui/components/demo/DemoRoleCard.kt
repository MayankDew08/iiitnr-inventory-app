package com.iiitnr.inventoryapp.ui.components.demo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.demo.demoRoleTitle
import com.iiitnr.inventoryapp.data.models.DemoRole
import com.iiitnr.inventoryapp.ui.components.common.handCursor
import com.iiitnr.inventoryapp.ui.components.common.userRoleColor

/** One tappable demo-role row, shared by the login panel and the switch dialog. */
@Composable
fun DemoRoleCard(
    demoRole: DemoRole,
    subtitle: String,
    isCurrent: Boolean = false,
    isBusy: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = userRoleColor(demoRole.role)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) tint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border =
            BorderStroke(
                1.dp,
                if (isCurrent) tint.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        modifier = Modifier.fillMaxWidth().handCursor().clickable(enabled = enabled && !isCurrent) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DemoRoleIconBadge(demoRole, tint)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = demoRoleTitle(demoRole.role),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DemoRoleCardTrailing(isCurrent = isCurrent, isBusy = isBusy, tint = tint)
        }
    }
}

@Composable
private fun DemoRoleIconBadge(
    demoRole: DemoRole,
    tint: androidx.compose.ui.graphics.Color,
) {
    Box(
        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = roleIcon(demoRole.role),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun DemoRoleCardTrailing(
    isCurrent: Boolean,
    isBusy: Boolean,
    tint: androidx.compose.ui.graphics.Color,
) {
    when {
        isCurrent ->
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Current role",
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        isBusy -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
    }
}
