package com.iiitnr.inventoryapp.data.demo

import com.iiitnr.inventoryapp.data.models.UserRole

/** Human-readable role names used by the demo login cards and switch dialog. */
fun demoRoleTitle(role: UserRole): String =
    when (role) {
        UserRole.ADMIN -> "Admin"
        UserRole.FACULTY -> "Faculty"
        UserRole.STUDENT -> "Student"
        UserRole.LA -> "Lab assistant"
        UserRole.PENDING -> "Pending approval"
    }

/** One-line reminder of what each demo role can do. */
fun demoRoleHint(role: UserRole): String =
    when (role) {
        UserRole.ADMIN -> "Manage users, inventory and audit history"
        UserRole.FACULTY -> "Approve requests and handle renewals"
        UserRole.STUDENT -> "Browse components and request items"
        UserRole.LA -> "Issue, return and manage lab inventory"
        UserRole.PENDING -> "Unverified account; protected screens return 403"
    }

/**
 * The screen a role should land on after login. Pending accounts cannot use
 * protected routes, so demo mode gives them an explanatory screen instead of a
 * broken home page.
 */
fun demoHomeDestination(role: UserRole?): String = if (role == UserRole.PENDING) DEMO_PENDING_ROUTE else DEMO_HOME_ROUTE

/** Compact countdown shown in the global banner. Null means "not loaded yet". */
fun formatDemoCountdown(seconds: Long?): String {
    val hours = (seconds ?: 0) / 3600
    val minutes = ((seconds ?: 0) % 3600) / 60
    val remainingSeconds = (seconds ?: 0) % 60
    return when {
        seconds == null -> "reset time pending"
        seconds <= 0 -> "resetting soon"
        hours > 0 -> "resets in ${hours}h ${minutes}m"
        minutes > 0 -> "resets in ${minutes}m ${remainingSeconds}s"
        else -> "resets in ${remainingSeconds}s"
    }
}

const val DEMO_HOME_ROUTE = "components"
const val DEMO_PENDING_ROUTE = "demo_pending"
