package moe.shikimori.mcp

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json

class ShikimoriClient(
    private val baseUrl: String = "https://shikimori.one",
    private val userAgent: String = "ShikiMCP/1.0.0",
) {
    private val rateLimiter = RateLimiter()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(this@ShikimoriClient.json)
        }
        defaultRequest {
            header("User-Agent", userAgent)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 5_000
        }
    }

    suspend fun get(path: String, params: Map<String, String?> = emptyMap()): String {
        rateLimiter.acquire()
        val response: HttpResponse = client.get("$baseUrl$path") {
            params.forEach { (key, value) ->
                if (value != null) parameter(key, value)
            }
        }
        return response.bodyAsText()
    }

    fun close() {
        client.close()
    }
}
