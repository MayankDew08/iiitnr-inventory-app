package com.iiitnr.inventoryapp.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import com.iiitnr.inventoryapp.data.ChangelogEntry
import com.iiitnr.inventoryapp.data.ChangelogRepository
import com.iiitnr.inventoryapp.data.Version
import com.iiitnr.inventoryapp.data.api.AuthEvent
import com.iiitnr.inventoryapp.data.api.AuthEventManager
import com.iiitnr.inventoryapp.data.checkForUpdate
import com.iiitnr.inventoryapp.data.demo.DemoModeController
import com.iiitnr.inventoryapp.data.demo.demoHomeDestination
import com.iiitnr.inventoryapp.data.models.ComponentCategory
import com.iiitnr.inventoryapp.data.models.ComponentLocation
import com.iiitnr.inventoryapp.data.models.DemoRole
import com.iiitnr.inventoryapp.data.notifications.NotificationStreamService
import com.iiitnr.inventoryapp.data.storage.TokenManager
import com.iiitnr.inventoryapp.data.storage.WhatsNewSettings
import com.iiitnr.inventoryapp.data.storage.whatsNewEntriesToShow
import com.iiitnr.inventoryapp.ui.components.common.WhatsNewDialog
import com.iiitnr.inventoryapp.ui.components.demo.DemoBanner
import com.iiitnr.inventoryapp.ui.components.demo.DemoRoleSwitchDialog
import com.iiitnr.inventoryapp.ui.components.requests.RequestFilterOption
import com.iiitnr.inventoryapp.ui.screens.AboutScreen
import com.iiitnr.inventoryapp.ui.screens.AuditLogScreen
import com.iiitnr.inventoryapp.ui.screens.ComponentsScreen
import com.iiitnr.inventoryapp.ui.screens.DemoPendingScreen
import com.iiitnr.inventoryapp.ui.screens.FinesAdminScreen
import com.iiitnr.inventoryapp.ui.screens.FinesAdminStudentDetailScreen
import com.iiitnr.inventoryapp.ui.screens.FinesScreen
import com.iiitnr.inventoryapp.ui.screens.LoginScreen
import com.iiitnr.inventoryapp.ui.screens.NotificationsScreen
import com.iiitnr.inventoryapp.ui.screens.ProfileScreen
import com.iiitnr.inventoryapp.ui.screens.RegisterScreen
import com.iiitnr.inventoryapp.ui.screens.RequestsScreen
import com.iiitnr.inventoryapp.ui.screens.UserManagementScreen
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.ANALYTICS_DETAIL_ROUTE
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.AnalyticsDetailScreen
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.AnalyticsScreen
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.analyticsDetailFrom
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.analyticsDetailRoute
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.dashboardFiltersFrom
import com.iiitnr.inventoryapp.ui.screens.admin.payment.PaymentVerificationDetailScreen
import com.iiitnr.inventoryapp.ui.screens.admin.payment.PaymentVerificationsScreen
import com.iiitnr.inventoryapp.ui.screens.payment.PaymentScreen
import com.iiitnr.inventoryapp.utils.SystemNotification
import com.iiitnr.inventoryapp.utils.SystemNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject

private const val RESTORE_TIMEOUT_MS = 10_000L
private const val DEMO_DETECT_TIMEOUT_MS = 4_000L
private const val DEMO_RESET_REFRESH_DELAY_MS = 8_000L
private const val UPDATE_DOWNLOAD_URL = "https://inventory.iiitnr.ac.in/download"

@Composable
fun App(
    isWeb: Boolean = false,
    onUpdateAction: (() -> Unit)? = null,
    onGoogleSignInClick: ((String?) -> Unit) -> Unit = {},
    onExportComponentsCsv: ((String) -> Boolean)? = null,
    onExportRequestsCsv: ((String) -> Boolean)? = null,
    onExportRestockCsv: ((String) -> Boolean)? = null,
    onImportComponentsCsv: (((String?) -> Unit) -> Unit)? = null,
    tokenManager: TokenManager = koinInject(),
    whatsNewSettings: WhatsNewSettings = koinInject(),
    changelogRepository: ChangelogRepository = koinInject(),
    notificationStreamService: NotificationStreamService = koinInject(),
    systemNotifier: SystemNotifier = koinInject(),
    demoController: DemoModeController = koinInject(),
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        val navController = rememberNavController()
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }
        val uriHandler = LocalUriHandler.current
        var startDestination by remember { mutableStateOf<String?>(null) }
        var whatsNewEntries by remember { mutableStateOf<List<ChangelogEntry>?>(null) }
        var showDemoRoleSwitch by remember { mutableStateOf(false) }

        fun navigateToSessionHome() {
            navController.navigate(demoHomeDestination(demoController.currentRole)) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }

        LaunchedEffect(startDestination) {
            if (startDestination == null) return@LaunchedEffect
            val entries = whatsNewEntriesToShow(whatsNewSettings, changelogRepository.entries())
            if (!entries.isNullOrEmpty()) {
                whatsNewEntries = entries
            } else {
                whatsNewSettings.setLastSeenVersion(Version.CURRENT_VERSION)
            }
        }

        LaunchedEffect(Unit) {
            systemNotifier.requestPermission()
            notificationStreamService.start(scope)
            scope.launch {
                notificationStreamService.events.collect { notification ->
                    systemNotifier.show(SystemNotification.from(notification))
                }
            }
            scope.launch {
                startDestination = resolveStartDestination(tokenManager, demoController)
            }
            scope.launch {
                tokenManager.token.collect { token ->
                    if (token == null) demoController.onSessionCleared()
                }
            }
            scope.launch {
                checkForUpdateAndNotify(isWeb, systemNotifier, snackbarHostState, onUpdateAction, uriHandler)
            }
            scope.launch {
                AuthEventManager.events.collect { event ->
                    if (event is AuthEvent.Unauthorized) {
                        tokenManager.clearSession()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                message = "Session expired. Please login again.",
                                duration = androidx.compose.material3.SnackbarDuration.Short,
                            )
                        }
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            }
        }

        DemoCountdownEffect(demoController)

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            modifier = Modifier.fillMaxSize(),
        ) { paddingValues ->
            whatsNewEntries?.let { entries ->
                WhatsNewDialog(
                    entries = entries,
                    onDismiss = {
                        whatsNewEntries = null
                        scope.launch { whatsNewSettings.setLastSeenVersion(Version.CURRENT_VERSION) }
                    },
                )
            }
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                if (demoController.isDemoMode && demoController.currentUser != null) {
                    DemoBanner(
                        secondsUntilReset = demoController.secondsUntilReset,
                        currentRole = demoController.currentRole,
                        onSwitchRole = { showDemoRoleSwitch = true },
                    )
                }
                Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                    startDestination?.let { destination ->
                        NavHost(
                            navController = navController,
                            startDestination = destination,
                        ) {
                            composable("login") {
                                LoginScreen(
                                    onLoginSuccess = { navigateToSessionHome() },
                                    onNavigateToRegister = {
                                        navController.navigate("register")
                                    },
                                    onGoogleSignInClick = onGoogleSignInClick,
                                )
                            }
                            composable("register") {
                                RegisterScreen(onRegisterSuccess = {
                                    navController.navigate("components") {
                                        popUpTo("register") { inclusive = true }
                                    }
                                }, onNavigateToLogin = {
                                    navController.navigate("login") {
                                        popUpTo("register") { inclusive = true }
                                    }
                                })
                            }
                            composable("demo_pending") {
                                DemoPendingScreen(
                                    email = demoController.currentUser?.email,
                                    onSwitchRole = { showDemoRoleSwitch = true },
                                    onSignOut = {
                                        scope.launch {
                                            demoController.signOut()
                                            navController.navigate("login") {
                                                popUpTo(0) { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                )
                            }
                            composable("components") {
                                ComponentsScreen(
                                    onNavigateToRequests = {
                                        navController.navigate("requests")
                                    },
                                    onNavigateToProfile = {
                                        navController.navigate("profile")
                                    },
                                    onNavigateToNotifications = {
                                        navController.navigate("notifications")
                                    },
                                    onNavigateToFines = {
                                        navController.navigate("fines")
                                    },
                                    onNavigateToFinesAdmin = {
                                        navController.navigate("fines_admin")
                                    },
                                    onExportCsv = onExportComponentsCsv,
                                    onImportCsv = onImportComponentsCsv,
                                )
                            }
                            composable("fines") {
                                FinesScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onStartPayment = { navController.navigate("payment/new") },
                                    onResumePayment = { navController.navigate("payment/resume") },
                                )
                            }
                            composable("payment/new") {
                                PaymentScreen(
                                    start = "new",
                                    onNavigateBack = { navController.popBackStack() },
                                    onDone = {
                                        navController.navigate("fines") {
                                            popUpTo("fines") { inclusive = true }
                                        }
                                    },
                                )
                            }
                            composable("payment/resume") {
                                PaymentScreen(
                                    start = "resume",
                                    onNavigateBack = { navController.popBackStack() },
                                    onDone = {
                                        navController.navigate("fines") {
                                            popUpTo("fines") { inclusive = true }
                                        }
                                    },
                                )
                            }
                            composable("analytics") {
                                AnalyticsScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onExportCsv = onExportRestockCsv,
                                    onOpenPending = { filters ->
                                        navController.navigate(
                                            "requests?status=PENDING" +
                                                "&lab=${filters.lab?.name.orEmpty()}" +
                                                "&category=${filters.category?.name.orEmpty()}",
                                        )
                                    },
                                    onOpenDetail = { detail, filters ->
                                        navController.navigate(analyticsDetailRoute(detail, filters))
                                    },
                                )
                            }
                            composable(
                                route = ANALYTICS_DETAIL_ROUTE,
                                arguments =
                                    listOf(
                                        navArgument("detail") { type = NavType.StringType },
                                        optionalStringArgument("range"),
                                        optionalStringArgument("lab"),
                                        optionalStringArgument("category"),
                                    ),
                            ) { backStackEntry ->
                                val args = backStackEntry.arguments
                                val detail = analyticsDetailFrom(args?.read { getStringOrNull("detail") })
                                if (detail != null) {
                                    AnalyticsDetailScreen(
                                        detail = detail,
                                        filters =
                                            dashboardFiltersFrom(
                                                range = args?.read { getStringOrNull("range") },
                                                lab = args?.read { getStringOrNull("lab") },
                                                category = args?.read { getStringOrNull("category") },
                                            ),
                                        onNavigateBack = { navController.popBackStack() },
                                        onExportCsv = onExportRestockCsv,
                                    )
                                }
                            }
                            composable("fines_admin") {
                                FinesAdminScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onStudentClick = { userId -> navController.navigate("fines_admin/$userId") },
                                    onNavigateToPaymentVerifications = {
                                        navController.navigate("payment_verifications")
                                    },
                                )
                            }
                            composable(
                                route = "fines_admin/{userId}",
                                arguments = listOf(navArgument("userId") { type = NavType.StringType }),
                            ) { backStackEntry ->
                                val userId = backStackEntry.arguments?.read { getString("userId") }.orEmpty()
                                FinesAdminStudentDetailScreen(
                                    userId = userId,
                                    onNavigateBack = { navController.popBackStack() },
                                )
                            }
                            composable("profile") {
                                ProfileScreen(onLogout = {
                                    navController.navigate("login") {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }, onNavigateBack = {
                                    navController.popBackStack()
                                }, onNavigateToRequests = {
                                    navController.navigate("requests")
                                }, onNavigateToAuditLog = {
                                    navController.navigate("audit_log")
                                }, onNavigateToUserManagement = {
                                    navController.navigate("user_management")
                                }, onNavigateToNotifications = {
                                    navController.navigate("notifications")
                                }, onNavigateToFines = {
                                    navController.navigate("fines")
                                }, onNavigateToFinesAdmin = {
                                    navController.navigate("fines_admin")
                                }, onNavigateToAnalytics = {
                                    navController.navigate("analytics")
                                }, onNavigateToAbout = {
                                    navController.navigate("about")
                                })
                            }
                            composable("about") {
                                AboutScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onUpdateAction = onUpdateAction,
                                )
                            }
                            composable("notifications") {
                                NotificationsScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onOpenRequest = {
                                        navController.navigate("requests")
                                    },
                                )
                            }
                            composable(
                                route = "requests?status={status}&lab={lab}&category={category}",
                                arguments =
                                    listOf(
                                        optionalStringArgument("status"),
                                        optionalStringArgument("lab"),
                                        optionalStringArgument("category"),
                                    ),
                            ) { backStackEntry ->
                                val requestArgs = backStackEntry.arguments
                                val status = requestArgs?.read { getStringOrNull("status") }
                                val lab = requestArgs?.read { getStringOrNull("lab") }
                                val category = requestArgs?.read { getStringOrNull("category") }
                                RequestsScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onNavigateToNotifications = { navController.navigate("notifications") },
                                    onExportCsv = onExportRequestsCsv,
                                    demoRequestId = demoController.status?.readyRequestId,
                                    initialStatusFilter = RequestFilterOption.entries.firstOrNull { it.name == status },
                                    initialLabFilter = ComponentLocation.entries.firstOrNull { it.name == lab },
                                    initialCategoryFilter =
                                        ComponentCategory.entries.firstOrNull { it.name == category },
                                )
                            }
                            composable("audit_log") {
                                AuditLogScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                )
                            }
                            composable("user_management") {
                                UserManagementScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                )
                            }
                            composable("payment_verifications") {
                                PaymentVerificationsScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onOpenPayment = { paymentId ->
                                        navController.navigate("payment_verification/$paymentId")
                                    },
                                )
                            }
                            composable("payment_verification/{paymentId}") { backStackEntry ->
                                val paymentId =
                                    backStackEntry.arguments
                                        ?.read { getStringOrNull("paymentId") }
                                        .orEmpty()
                                PaymentVerificationDetailScreen(
                                    paymentId = paymentId,
                                    onNavigateBack = { navController.popBackStack() },
                                    onResolved = {
                                        navController.navigate("payment_verifications") {
                                            popUpTo("payment_verifications") { inclusive = true }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        DemoRoleSwitchHost(
            demoController = demoController,
            visible = showDemoRoleSwitch,
            onDismiss = {
                showDemoRoleSwitch = false
                demoController.clearError()
            },
            onSwitched = {
                showDemoRoleSwitch = false
                navigateToSessionHome()
            },
        )
    }
}

private suspend fun checkForUpdateAndNotify(
    isWeb: Boolean,
    systemNotifier: SystemNotifier,
    snackbarHostState: SnackbarHostState,
    onUpdateAction: (() -> Unit)?,
    uriHandler: UriHandler,
) {
    try {
        checkForUpdate()?.let { serverVersion ->
            systemNotifier.show(
                SystemNotification(
                    id = "app-update-$serverVersion",
                    title = "Update available",
                    body = "Version $serverVersion is available.",
                    openUrl = UPDATE_DOWNLOAD_URL,
                ),
            )
            val result =
                snackbarHostState.showSnackbar(
                    message = "Update available: $serverVersion",
                    actionLabel = if (isWeb) "Reload" else "Download",
                    duration = androidx.compose.material3.SnackbarDuration.Short,
                )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                onUpdateAction?.invoke() ?: uriHandler.openUri(UPDATE_DOWNLOAD_URL)
            }
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        // Silently fail on version check
    }
}

private suspend fun resolveStartDestination(
    tokenManager: TokenManager,
    demoController: DemoModeController,
): String {
    val token =
        tokenManager.token.first()
            ?: withTimeoutOrNull(RESTORE_TIMEOUT_MS) { tokenManager.restoreSession() }
    val destination: String
    if (token == null) {
        // Detection only controls whether the demo login cards are shown;
        // never hold the normal login screen behind it.
        withTimeoutOrNull(DEMO_DETECT_TIMEOUT_MS) { demoController.detectDemoMode() }
        destination = "login"
    } else {
        val demoEnabled =
            withTimeoutOrNull(DEMO_DETECT_TIMEOUT_MS) { demoController.detectDemoMode() } ?: false
        destination =
            if (!demoEnabled) {
                "components"
            } else {
                val user =
                    withTimeoutOrNull(RESTORE_TIMEOUT_MS) { demoController.restoreCurrentUser(token) }
                if (user == null && tokenManager.token.first() == null) {
                    "login"
                } else {
                    demoHomeDestination(user?.role)
                }
            }
    }
    return destination
}

@Composable
private fun DemoCountdownEffect(demoController: DemoModeController) {
    LaunchedEffect(demoController.isDemoMode) {
        if (!demoController.isDemoMode) return@LaunchedEffect
        while (true) {
            delay(1_000)
            demoController.tickCountdown()
            if (demoController.secondsUntilReset == 0L) {
                // The backend scheduler resets around the same moment;
                // re-read the new window a little later.
                delay(DEMO_RESET_REFRESH_DELAY_MS)
                demoController.refreshStatus()
            }
        }
    }
}

@Composable
private fun DemoRoleSwitchHost(
    demoController: DemoModeController,
    visible: Boolean,
    onDismiss: () -> Unit,
    onSwitched: () -> Unit,
) {
    if (!visible || !demoController.isDemoMode) return
    val scope = rememberCoroutineScope()
    val roleOptions =
        demoController.status?.roles?.takeIf { it.isNotEmpty() }
            ?: demoController.roles.map { DemoRole(it) }
    DemoRoleSwitchDialog(
        roles = roleOptions,
        currentRole = demoController.currentRole,
        isSwitching = demoController.isSwitchingRole,
        errorMessage = demoController.errorMessage,
        onSelectRole = { role ->
            scope.launch {
                if (demoController.loginAs(role)) onSwitched()
            }
        },
        onDismiss = onDismiss,
    )
}

/** A query argument that may be left out of the route. */
private fun optionalStringArgument(name: String) =
    navArgument(name) {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    }
