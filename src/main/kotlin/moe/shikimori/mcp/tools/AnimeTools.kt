package moe.shikimori.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.*
import moe.shikimori.mcp.ShikimoriClient

fun registerAnimeTools(server: Server, client: ShikimoriClient) {

    server.addTool(
        name = "search_anime",
        description = "Search and filter anime from Shikimori. Returns a JSON array of anime.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("search") { put("type", "string"); put("description", "Search by anime title") }
                putJsonObject("limit") { put("type", "integer"); put("description", "Results per page, max 50, default 10") }
                putJsonObject("page") { put("type", "integer"); put("description", "Page number, default 1") }
                putJsonObject("order") { put("type", "string"); put("description", "Sort: id, ranked, kind, popularity, name, aired_on, episodes, status, random, ranked_shiki") }
                putJsonObject("kind") { put("type", "string"); put("description", "Type: tv, movie, ova, ona, special, tv_special, music, pv, cm") }
                putJsonObject("status") { put("type", "string"); put("description", "Status: anons, ongoing, released") }
                putJsonObject("season") { put("type", "string"); put("description", "Season, e.g. summer_2017, 2016, 2014_2016, 199x") }
                putJsonObject("score") { put("type", "integer"); put("description", "Minimum score") }
                putJsonObject("rating") { put("type", "string"); put("description", "Age rating: none, g, pg, pg_13, r, r_plus, rx") }
                putJsonObject("genre") { put("type", "string"); put("description", "Comma-separated genre IDs") }
                putJsonObject("studio") { put("type", "string"); put("description", "Comma-separated studio IDs") }
                putJsonObject("franchise") { put("type", "string"); put("description", "Comma-separated franchise names") }
                putJsonObject("ids") { put("type", "string"); put("description", "Comma-separated anime IDs to include") }
                putJsonObject("exclude_ids") { put("type", "string"); put("description", "Comma-separated anime IDs to exclude") }
            },
            required = emptyList(),
        ),
    ) { request ->
        try {
            val args = request.params.arguments
            val paramKeys = listOf(
                "search", "limit", "page", "order", "kind", "status",
                "season", "score", "rating", "genre", "studio",
                "franchise", "ids", "exclude_ids",
            )
            val params = paramKeys.associateWith { key ->
                args?.get(key)?.jsonPrimitive?.contentOrNull
            }
            val json = client.get("/api/animes", params)
            CallToolResult(content = listOf(TextContent(text = json)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "get_anime",
        description = "Get detailed information about a specific anime by its Shikimori ID.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("id") { put("type", "integer"); put("description", "Shikimori anime ID") }
            },
            required = listOf("id"),
        ),
    ) { request ->
        try {
            val id = request.params.arguments?.get("id")?.jsonPrimitive?.content
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'id' is required")),
                    isError = true,
                )
            val json = client.get("/api/animes/$id")
            CallToolResult(content = listOf(TextContent(text = json)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }
}
