package com.iiitnr.inventoryapp.data.api

import com.iiitnr.inventoryapp.data.models.AuthResponse
import com.iiitnr.inventoryapp.data.models.DemoLoginRequest
import com.iiitnr.inventoryapp.data.models.DemoStatus
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * Talks to the optional `/demo` routes. The backend only registers them when
 * DEMO_MODE is enabled, so a 404 here simply means "not a demo server".
 */
class DemoApiService(
    private val client: HttpClient,
    private val baseUrl: String,
) {
    suspend fun getStatus(): DemoStatus = client.get("$baseUrl/demo/status").body()

    suspend fun login(role: DemoLoginRequest): AuthResponse =
        client
            .post("$baseUrl/demo/login") {
                contentType(ContentType.Application.Json)
                setBody(role)
            }.body()
}
