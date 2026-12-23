package com.iiitnr.inventoryapp.di

import com.iiitnr.inventoryapp.data.ChangelogRepository
import com.iiitnr.inventoryapp.data.api.ApiClient
import com.iiitnr.inventoryapp.data.demo.DemoModeController
import com.iiitnr.inventoryapp.data.notifications.NotificationStreamService
import com.iiitnr.inventoryapp.data.storage.WhatsNewSettings
import com.iiitnr.inventoryapp.data.storage.createWebKeyValueStore
import com.iiitnr.inventoryapp.ui.platform.DefaultProofPicker
import com.iiitnr.inventoryapp.ui.platform.ProofPicker
import com.iiitnr.inventoryapp.ui.screens.AuditLogViewModel
import com.iiitnr.inventoryapp.ui.screens.AuthViewModel
import com.iiitnr.inventoryapp.ui.screens.ComponentsViewModel
import com.iiitnr.inventoryapp.ui.screens.FinesAdminStudentDetailViewModel
import com.iiitnr.inventoryapp.ui.screens.FinesAdminViewModel
import com.iiitnr.inventoryapp.ui.screens.FinesViewModel
import com.iiitnr.inventoryapp.ui.screens.NotificationsViewModel
import com.iiitnr.inventoryapp.ui.screens.ProfileViewModel
import com.iiitnr.inventoryapp.ui.screens.RequestsViewModel
import com.iiitnr.inventoryapp.ui.screens.UserManagementViewModel
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.AnalyticsDetailViewModel
import com.iiitnr.inventoryapp.ui.screens.admin.analytics.AnalyticsViewModel
import com.iiitnr.inventoryapp.ui.screens.admin.payment.PaymentVerificationDetailViewModel
import com.iiitnr.inventoryapp.ui.screens.admin.payment.PaymentVerificationsViewModel
import com.iiitnr.inventoryapp.ui.screens.payment.PaymentViewModel
import com.iiitnr.inventoryapp.utils.createIntentLauncher
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val apiModule =
    module {
        single { ApiClient.client }
        single { ApiClient.authApiService }
        single { ApiClient.demoApiService }
        single { DemoModeController(get(), get(), get()) }
        single { ApiClient.componentApiService }
        single { ApiClient.requestApiService }
        single { ApiClient.notificationApiService }
        single { NotificationStreamService(get(), get()) }
        single { ApiClient.auditLogApiService }
        single { ApiClient.userApiService }
        single { ApiClient.versionApiService }
        single { ApiClient.paymentApi }
        single { ApiClient.analyticsApi }
        single { createIntentLauncher() }
        single<ProofPicker> { DefaultProofPicker() }
    }

val storageModule =
    module {
        // Platform specific storage provided in platformModule
        single {
            WhatsNewSettings(
                database = getOrNull(),
                fallbackStore = createWebKeyValueStore(),
            )
        }
        single { ChangelogRepository() }
    }

val viewModelModule =
    module {
        viewModel { RequestsViewModel(get(), get(), get(), get(), getOrNull()) }
        viewModel { FinesViewModel(get(), get(), get()) }
        viewModel { FinesAdminViewModel(get(), get()) }
        viewModel { FinesAdminStudentDetailViewModel(get(), get()) }
        viewModel { PaymentViewModel(get(), get(), get(), get()) }
        viewModel { PaymentVerificationsViewModel(get(), get()) }
        viewModel { AnalyticsViewModel(get(), get()) }
        viewModel { AnalyticsDetailViewModel(get(), get()) }
        viewModel { (paymentId: String) ->
            PaymentVerificationDetailViewModel(paymentId, get(), get())
        }
        viewModel { ComponentsViewModel(get(), get(), get(), get(), getOrNull(), getOrNull()) }
        viewModel { AuthViewModel(get(), get()) }
        viewModel { ProfileViewModel(get(), get()) }
        viewModel { AuditLogViewModel(get(), get()) }
        viewModel { NotificationsViewModel(get(), get(), get()) }
        viewModel { UserManagementViewModel(get(), get()) }
    }

expect val platformModule: Module

val appModule =
    module {
        includes(apiModule, storageModule, viewModelModule, platformModule)
    }
