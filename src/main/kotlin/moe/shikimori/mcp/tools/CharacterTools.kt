package moe.shikimori.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.*
import moe.shikimori.mcp.ShikimoriClient

fun registerCharacterTools(server: Server, client: ShikimoriClient) {

    server.addTool(
        name = "search_characters",
        description = "Search for anime/manga characters by name.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("search") { put("type", "string"); put("description", "Character name to search for") }
            },
            required = listOf("search"),
        ),
    ) { request ->
        try {
            val search = request.params.arguments?.get("search")?.jsonPrimitive?.content
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'search' is required")),
                    isError = true,
                )
            val json = client.get("/api/characters/search", mapOf("search" to search))
            CallToolResult(content = listOf(TextContent(text = json)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "get_character",
        description = "Get detailed information about a character by Shikimori ID, including anime appearances and voice actors.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("id") { put("type", "integer"); put("description", "Shikimori character ID") }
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
            val json = client.get("/api/characters/$id")
            CallToolResult(content = listOf(TextContent(text = json)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }
}
