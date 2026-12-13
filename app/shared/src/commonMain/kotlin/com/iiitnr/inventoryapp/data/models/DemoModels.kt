package com.iiitnr.inventoryapp.data.models

import kotlinx.serialization.Serializable

@Serializable
data class DemoStatus(
    val enabled: Boolean = false,
    val seeded: Boolean = false,
    val resetIntervalHours: Int = 12,
    val nextResetAt: String? = null,
    val secondsUntilReset: Long? = null,
    val seedVersion: Int = 0,
    val roles: List<DemoRole> = emptyList(),
    val readyRequestId: String? = null,
)

@Serializable
data class DemoRole(
    val role: UserRole,
    val name: String = "",
    val email: String = "",
)

@Serializable
data class DemoLoginRequest(
    val role: UserRole,
)
