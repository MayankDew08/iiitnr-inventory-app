package com.iiitnr.inventoryapp.ui.components.requests

import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.Request
import com.iiitnr.inventoryapp.data.models.User
import com.iiitnr.inventoryapp.data.models.UserRole

/**
 * Lab filter options shown on the Requests screen. Returns empty while the user
 * is still loading or when an LA handles at most one lab (already scoped).
 */
fun visibleRequestLabsForUser(user: User?): List<ComponentLocation> {
    if (user == null) return emptyList()
    val labs =
        if (user.role == UserRole.LA) {
            ComponentLocation.entries.filter { location ->
                user.labs.any { ComponentLocation.fromRaw(it) == location }
            }
        } else {
            ComponentLocation.entries
        }
    return if (labs.size > 1) labs else emptyList()
}

fun toggleLab(
    selected: Set<ComponentLocation>,
    lab: ComponentLocation,
): Set<ComponentLocation> = if (lab in selected) selected - lab else selected + lab

/** Filters requests by status, lab, category, and free-text query across titles, users, and items. */
fun filterRequests(
    requests: List<Request>,
    searchQuery: String,
    statusFilter: Set<RequestFilterOption>,
    labFilter: Set<ComponentLocation>,
    categoryFilter: Set<ComponentCategory> = emptySet(),
): List<Request> {
    val query = searchQuery.trim()
    val categoryLabels = categoryFilter.map { it.label }
    return requests.filter { request ->
        val matchesStatus = matchesStatusFilter(statusFilter, request)
        val matchesLab = labFilter.isEmpty() || ComponentLocation.fromRaw(request.lab) in labFilter
        val matchesCategory =
            categoryFilter.isEmpty() || request.items.any { it.component?.category in categoryLabels }
        val textMatches =
            listOfNotNull(
                request.projectTitle,
                request.user?.name,
                request.user?.email,
                request.targetFaculty?.name,
                request.targetFaculty?.email,
            ).any { it.contains(query, ignoreCase = true) }
        val itemMatches = request.items.any { it.component?.name?.contains(query, ignoreCase = true) == true }

        matchesStatus && matchesLab && matchesCategory && (query.isBlank() || textMatches || itemMatches)
    }
}
