package com.iiitnr.inventoryapp.data.demo

import com.iiitnr.inventoryapp.data.models.DemoLoginRequest
import com.iiitnr.inventoryapp.data.models.DemoStatus
import com.iiitnr.inventoryapp.data.models.UserRole
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DemoModeRulesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun statusDecodesTheBackendPayload() {
        val status =
            json.decodeFromString<DemoStatus>(
                """
                {
                  "enabled": true,
                  "seeded": true,
                  "resetIntervalHours": 12,
                  "nextResetAt": "2026-12-14T05:02:16.931Z",
                  "secondsUntilReset": 43199,
                  "seedVersion": 1,
                  "roles": [
                    {"role": "STUDENT", "name": "Demo Student", "email": "student@demo.iiitnr.invalid"},
                    {"role": "LA", "name": "Demo Lab Assistant", "email": "la@demo.iiitnr.invalid"}
                  ],
                  "readyRequestId": "demo-request-approved-iot"
                }
                """.trimIndent(),
            )

        assertTrue(status.enabled)
        assertTrue(status.seeded)
        assertEquals(12, status.resetIntervalHours)
        assertEquals(43199L, status.secondsUntilReset)
        assertEquals(listOf(UserRole.STUDENT, UserRole.LA), status.roles.map { it.role })
        assertEquals("demo-request-approved-iot", status.readyRequestId)
    }

    @Test
    fun statusDefaultsKeepOlderServersUsable() {
        val status = json.decodeFromString<DemoStatus>("""{"enabled":true}""")

        assertEquals(false, status.seeded)
        assertEquals(12, status.resetIntervalHours)
        assertNull(status.secondsUntilReset)
        assertNull(status.readyRequestId)
        assertTrue(status.roles.isEmpty())
    }

    @Test
    fun countdownReadsNaturallyAtEveryScale() {
        assertEquals("reset time pending", formatDemoCountdown(null))
        assertEquals("resetting soon", formatDemoCountdown(0))
        assertEquals("resets in 42s", formatDemoCountdown(42))
        assertEquals("resets in 4m 5s", formatDemoCountdown(245))
        assertEquals("resets in 11h 59m", formatDemoCountdown(43_140))
    }

    @Test
    fun pendingAccountsLandOnTheExplanatoryScreen() {
        assertEquals(DEMO_PENDING_ROUTE, demoHomeDestination(UserRole.PENDING))
        assertEquals(DEMO_HOME_ROUTE, demoHomeDestination(UserRole.STUDENT))
        assertEquals(DEMO_HOME_ROUTE, demoHomeDestination(UserRole.LA))
        assertEquals(DEMO_HOME_ROUTE, demoHomeDestination(null))
    }

    @Test
    fun demoRoleCopyCoversEveryRole() {
        UserRole.ALL.forEach { role ->
            assertTrue(demoRoleTitle(role).isNotBlank())
            assertTrue(demoRoleHint(role).isNotBlank())
        }
        assertEquals("Lab assistant", demoRoleTitle(UserRole.LA))
    }

    @Test
    fun loginRequestEncodesOnlyTheRole() {
        val encoded = json.encodeToString(DemoLoginRequest(UserRole.FACULTY))

        assertEquals("""{"role":"FACULTY"}""", encoded)
    }
}
