package moe.shikimori.mcp

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StreamableHttpServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.McpJson
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.ktor.server.application.ApplicationStopped
import moe.shikimori.mcp.tools.registerAnimeTools
import moe.shikimori.mcp.tools.registerCharacterTools
import moe.shikimori.mcp.tools.registerTrackerTools
import moe.shikimori.mcp.tools.registerPipelineTools
import moe.shikimori.mcp.tracker.AnimeTrackerScheduler

fun main() {
    val client = ShikimoriClient()
    val scheduler = AnimeTrackerScheduler(client)

    val mcpServer = Server(
        serverInfo = Implementation(
            name = "shikimori-mcp",
            version = "1.1.0",
        ),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = false),
            ),
        ),
    )

    registerAnimeTools(mcpServer, client)
    registerCharacterTools(mcpServer, client)
    registerTrackerTools(mcpServer, scheduler)
    registerPipelineTools(mcpServer, client)

    scheduler.start()

    embeddedServer(Netty, host = "0.0.0.0", port = 3000) {
        @Suppress("DEPRECATION")
        environment.monitor.subscribe(ApplicationStopped) {
            scheduler.stop()
            client.close()
        }

        install(SSE)
        install(ContentNegotiation) {
            json(McpJson)
        }
        routing {
            get("/mcp-files/{path...}") {
                val path = call.parameters.getAll("path")?.joinToString("/") ?: ""
                val safePath = path.replace("..", "").replace("\\", "/")
                val file = java.io.File("data", safePath)
                if (file.exists() && file.isFile && file.canonicalPath.startsWith(java.io.File("data").canonicalPath)) {
                    call.respondFile(file)
                } else {
                    call.respondText("Not found", status = HttpStatusCode.NotFound)
                }
            }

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
