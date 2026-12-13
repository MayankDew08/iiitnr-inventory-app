package com.iiitnr.inventoryapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.ui.components.common.ResponsiveContent
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors

/**
 * Landing screen for the seeded PENDING demo account. Protected APIs still
 * enforce 403 for it, so showing the normal home screen would only produce
 * errors; this explains the state and offers a role switch instead.
 */
@Composable
fun DemoPendingScreen(
    email: String?,
    onSwitchRole: () -> Unit,
    onSignOut: () -> Unit,
) {
    val tint = MaterialTheme.inventoryColors.pending
    val cardColor =
        lerp(
            start = MaterialTheme.colorScheme.surfaceContainerLow,
            stop = tint,
            fraction = if (LocalIsDarkTheme.current) 0.14f else 0.07f,
        )
    ResponsiveContent(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DemoPendingCard(
                    email = email,
                    tint = tint,
                    cardColor = cardColor,
                    onSwitchRole = onSwitchRole,
                    onSignOut = onSignOut,
                )
                Text(
                    text = "Demo data is wiped and reseeded on a schedule.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun DemoPendingCard(
    email: String?,
    tint: Color,
    cardColor: Color,
    onSwitchRole: () -> Unit,
    onSignOut: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = Modifier.widthIn(max = 520.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DemoPendingIcon(tint)
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                "Demo account pending",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text =
                    "This account mirrors a real student who has not been verified yet. " +
                        "Protected screens intentionally return 403, so demo mode shows this page instead.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
            email?.takeIf { it.isNotBlank() }?.let { address ->
                Text(
                    address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            Spacer(modifier = Modifier.height(28.dp))
            Button(onClick = onSwitchRole, modifier = Modifier.fillMaxWidth()) { Text("Choose another demo role") }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
        }
    }
}

@Composable
private fun DemoPendingIcon(tint: Color) {
    Box(
        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(30.dp),
        )
    }
}
