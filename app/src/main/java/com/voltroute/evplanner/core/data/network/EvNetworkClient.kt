package com.voltroute.evplanner.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object EvNetworkClient {
    fun create(engine: HttpClientEngine? = null): HttpClient {
        val jsonConfig = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }
        return if (engine != null) {
            HttpClient(engine) {
                install(ContentNegotiation) { json(jsonConfig) }
                install(HttpTimeout) {
                    requestTimeoutMillis = 12_000
                    connectTimeoutMillis = 8_000
                    socketTimeoutMillis = 12_000
                }
            }
        } else {
            HttpClient(OkHttp) {
                install(ContentNegotiation) { json(jsonConfig) }
                install(HttpTimeout) {
                    requestTimeoutMillis = 12_000
                    connectTimeoutMillis = 8_000
                    socketTimeoutMillis = 12_000
                }
            }
        }
    }
}
