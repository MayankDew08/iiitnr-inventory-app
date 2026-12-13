package com.iiitnr.inventoryapp.data.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iiitnr.inventoryapp.data.api.AuthApiService
import com.iiitnr.inventoryapp.data.api.DemoApiService
import com.iiitnr.inventoryapp.data.models.AppHttpException
import com.iiitnr.inventoryapp.data.models.DemoLoginRequest
import com.iiitnr.inventoryapp.data.models.DemoStatus
import com.iiitnr.inventoryapp.data.models.User
import com.iiitnr.inventoryapp.data.models.UserRole
import com.iiitnr.inventoryapp.data.storage.TokenManager
import com.iiitnr.inventoryapp.utils.toAppError
import kotlinx.coroutines.CancellationException

/**
 * Single source of truth for the optional demo mode.
 *
 * The controller is a Koin singleton so the login screen, the global banner and
 * the role-switch dialog all read the same state. Switching a role replaces the
 * token and the current identity; the app then rebuilds its navigation graph so
 * every screen-level ViewModel re-reads `/auth/me` instead of showing the
 * previous role's tabs.
 */
class DemoModeController(
    private val demoApiService: DemoApiService,
    private val authApiService: AuthApiService,
    private val tokenManager: TokenManager,
) {
    var isDemoMode by mutableStateOf(false)
        private set
    var isDetecting by mutableStateOf(true)
        private set
    var status by mutableStateOf<DemoStatus?>(null)
        private set
    var currentUser by mutableStateOf<User?>(null)
        private set
    var isSwitchingRole by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var secondsUntilReset by mutableStateOf<Long?>(null)
        private set

    private var detectionComplete = false

    val currentRole: UserRole?
        get() = currentUser?.role

    val roles: List<UserRole>
        get() = status?.roles?.map { it.role }?.takeIf { it.isNotEmpty() } ?: UserRole.ALL

    /**
     * Runs once per app session. A missing `/demo/status` route (404) or an
     * unreachable server means normal, non-demo behaviour.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun detectDemoMode(): Boolean {
        if (detectionComplete) return isDemoMode
        detectionComplete = true
        isDetecting = true
        return try {
            val response = demoApiService.getStatus()
            status = response
            secondsUntilReset = response.secondsUntilReset
            isDemoMode = response.enabled
            isDemoMode
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            isDemoMode = false
            false
        } finally {
            isDetecting = false
        }
    }

    /** Re-reads `/auth/me` after a token restore or a role switch. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun restoreCurrentUser(token: String): User? =
        try {
            val user = authApiService.getMe(token).user
            currentUser = user
            user
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            currentUser = null
            if (e is AppHttpException && e.status == 401) {
                tokenManager.clearSession()
            }
            null
        }

    /**
     * Issues a demo token for [role] and makes it the active session. The
     * caller decides where to navigate; the returned identity is already stored
     * when this returns true.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun loginAs(role: UserRole): Boolean {
        isSwitchingRole = true
        errorMessage = null
        return try {
            val response = demoApiService.login(DemoLoginRequest(role))
            tokenManager.saveToken(response.token)
            currentUser = response.user
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            errorMessage = e.toAppError().message
            false
        } finally {
            isSwitchingRole = false
        }
    }

    suspend fun signOut() {
        currentUser = null
        errorMessage = null
        tokenManager.clearSession()
    }

    /** Called by the app when the token flow becomes null (logout/expiry). */
    fun onSessionCleared() {
        currentUser = null
        errorMessage = null
    }

    fun clearError() {
        errorMessage = null
    }

    /** Advances the local countdown; keeps ticking after the server resets. */
    fun tickCountdown() {
        val current = secondsUntilReset ?: return
        secondsUntilReset = (current - 1).coerceAtLeast(0)
    }

    /**
     * Re-syncs the countdown with the server. Used when the local countdown
     * reaches zero so the banner picks up the freshly scheduled window.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun refreshStatus() {
        if (!isDemoMode) return
        try {
            val response = demoApiService.getStatus()
            status = response
            secondsUntilReset = response.secondsUntilReset
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Keep the last known state; the banner will retry later.
        }
    }
}
