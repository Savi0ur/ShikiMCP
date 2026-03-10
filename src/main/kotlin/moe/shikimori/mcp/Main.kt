package moe.shikimori.mcp

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StreamableHttpServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import moe.shikimori.mcp.tools.registerAnimeTools
import moe.shikimori.mcp.tools.registerCharacterTools

fun main() {
    val client = ShikimoriClient()

    val mcpServer = Server(
        serverInfo = Implementation(
            name = "shikimori-mcp",
            version = "1.0.0",
        ),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = false),
            ),
        ),
    )

    registerAnimeTools(mcpServer, client)
    registerCharacterTools(mcpServer, client)

    embeddedServer(Netty, host = "0.0.0.0", port = 3000) {
        install(SSE)
        install(ContentNegotiation) {
            json(McpJson)
        }
        routing {
            post("/mcp") {
                val config = StreamableHttpServerTransport.Configuration(
                    enableJsonResponse = true,
                    enableDnsRebindingProtection = false,
                )
                val transport = StreamableHttpServerTransport(config)
                transport.setSessionIdGenerator(null)
                mcpServer.createSession(transport)
                transport.handleRequest(null, call)
            }
        }
    }.start(wait = true)
}
