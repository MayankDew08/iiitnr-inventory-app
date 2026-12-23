package com.iiitnr.inventoryapp.ui.screens.admin.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.LoanHolder
import com.iiitnr.inventoryapp.data.models.LoanRow
import com.iiitnr.inventoryapp.ui.theme.LocalIsDarkTheme
import com.iiitnr.inventoryapp.ui.theme.inventoryColors
import kotlin.time.Instant

/** One person and everything they still hold. Overdue cards take the danger tint. */
@Composable
internal fun HolderCard(
    group: HolderLoans,
    isOverdue: Boolean,
    now: Instant,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val danger = MaterialTheme.inventoryColors.danger
    val container = if (isOverdue) lerp(surface, danger, if (LocalIsDarkTheme.current) 0.14f else 0.07f) else surface
    val border = if (isOverdue) danger.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HolderHeader(group, isOverdue)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            group.loans.forEach { LoanLine(it, isOverdue, now) }
        }
    }
}

@Composable
private fun HolderHeader(
    group: HolderLoans,
    isOverdue: Boolean,
) {
    val holder = group.holder
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Initials(holder)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = holder.name ?: holder.email,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${holder.email} · ${roleLabel(holder.role)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusPill(
            text = holderItemsLabel(group, isOverdue),
            color = if (isOverdue) MaterialTheme.inventoryColors.danger else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun Initials(holder: LoanHolder) {
    val letters =
        (holder.name ?: holder.email)
            .split(' ', '.', '@')
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
    Box(
        modifier = Modifier.size(36.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letters,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun LoanLine(
    loan: LoanRow,
    isOverdue: Boolean,
    now: Instant,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${loan.componentName}  ×${loan.quantity}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(ComponentLocation.labelOf(loan.lab), loan.category).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StatusPill(
            text = loanTimingLabel(loan, now),
            color = if (isOverdue) MaterialTheme.inventoryColors.danger else MaterialTheme.inventoryColors.neutral,
        )
    }
}

/** "Student", "Faculty", "Lab assistant" for the backend's role names. */
private fun roleLabel(role: String) =
    when (role) {
        "LA" -> "Lab assistant"
        else -> role.lowercase().replaceFirstChar { it.uppercase() }
    }
