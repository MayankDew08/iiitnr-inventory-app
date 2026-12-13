package com.iiitnr.inventoryapp.ui.components.demo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import com.iiitnr.inventoryapp.data.models.UserRole

/** Icon used by the demo login and role-switch cards. */
fun roleIcon(role: UserRole): ImageVector =
    when (role) {
        UserRole.ADMIN -> Icons.Default.Verified
        UserRole.FACULTY -> Icons.Default.Work
        UserRole.STUDENT -> Icons.Default.School
        UserRole.LA -> Icons.Default.Build
        UserRole.PENDING -> Icons.Outlined.Schedule
    }
