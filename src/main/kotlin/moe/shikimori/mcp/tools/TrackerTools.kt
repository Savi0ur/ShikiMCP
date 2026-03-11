package moe.shikimori.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*
import moe.shikimori.mcp.tracker.*

fun registerTrackerTools(server: Server, scheduler: AnimeTrackerScheduler) {

    val json = Json { prettyPrint = true; encodeDefaults = true }

    server.addTool(
        name = "tracker_add",
        description = "Add an anime to the background tracker by Shikimori ID. " +
            "The system will periodically check for new episodes, score changes, and status updates. " +
            "Returns the initial snapshot of the anime.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("anime_id") { put("type", "integer"); put("description", "Shikimori anime ID to track") }
                putJsonObject("check_interval_minutes") { put("type", "integer"); put("description", "Custom check interval in minutes (default: 30, min: 5)") }
            },
            required = listOf("anime_id"),
        ),
    ) { request ->
        try {
            val animeId = request.params.arguments?.get("anime_id")?.jsonPrimitive?.int
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'anime_id' is required")),
                    isError = true,
                )
            val interval = request.params.arguments?.get("check_interval_minutes")?.jsonPrimitive?.intOrNull
            val tracked = scheduler.addAnime(animeId, interval)
            val result = json.encodeToString(TrackedAnime.serializer(), tracked)
            CallToolResult(content = listOf(TextContent(text = result)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "tracker_remove",
        description = "Stop tracking an anime. By default keeps collected history. " +
            "Set keep_history=false to delete all data for this anime.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("anime_id") { put("type", "integer"); put("description", "Shikimori anime ID to stop tracking") }
                putJsonObject("keep_history") { put("type", "boolean"); put("description", "Keep collected history data (default: true)") }
            },
            required = listOf("anime_id"),
        ),
    ) { request ->
        try {
            val animeId = request.params.arguments?.get("anime_id")?.jsonPrimitive?.int
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'anime_id' is required")),
                    isError = true,
                )
            val keepHistory = request.params.arguments?.get("keep_history")?.jsonPrimitive?.booleanOrNull ?: true
            val removed = scheduler.removeAnime(animeId, keepHistory)
            val msg = if (removed) {
                if (keepHistory) "Anime $animeId deactivated (history kept)"
                else "Anime $animeId removed completely"
            } else {
                "Anime $animeId was not being tracked"
            }
            CallToolResult(content = listOf(TextContent(text = msg)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "tracker_list",
        description = "List all tracked anime with their current state, last check time, and tracking status.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {},
            required = emptyList(),
        ),
    ) { _ ->
        try {
            val list = scheduler.listTracked()
            val result = json.encodeToString(ListSerializer(TrackedAnime.serializer()), list)
            CallToolResult(content = listOf(TextContent(text = result)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "tracker_history",
        description = "Get the change history for a tracked anime — all detected changes " +
            "(new episodes, score shifts, status transitions) over time.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("anime_id") { put("type", "integer"); put("description", "Shikimori anime ID") }
                putJsonObject("limit") { put("type", "integer"); put("description", "Max events to return (default: 50)") }
            },
            required = listOf("anime_id"),
        ),
    ) { request ->
        try {
            val animeId = request.params.arguments?.get("anime_id")?.jsonPrimitive?.int
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'anime_id' is required")),
                    isError = true,
                )
            val limit = request.params.arguments?.get("limit")?.jsonPrimitive?.intOrNull ?: 50
            val history = scheduler.getHistory(animeId, limit)
            val result = json.encodeToString(ListSerializer(ChangeEvent.serializer()), history)
            CallToolResult(content = listOf(TextContent(text = result)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "tracker_summary",
        description = "Get an aggregated summary of all tracking activity: " +
            "total tracked anime, recent changes, upcoming episodes, and score movements.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("since_hours") { put("type", "integer"); put("description", "Include changes from the last N hours (default: 24)") }
            },
            required = emptyList(),
        ),
    ) { request ->
        try {
            val sinceHours = request.params.arguments?.get("since_hours")?.jsonPrimitive?.intOrNull ?: 24
            val summary = scheduler.getSummary(sinceHours)
            val result = json.encodeToString(TrackerSummary.serializer(), summary)
            CallToolResult(content = listOf(TextContent(text = result)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    server.addTool(
        name = "tracker_set_interval",
        description = "Change the default polling interval for the background tracker. " +
            "Affects all tracked anime that don't have a custom interval.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("interval_minutes") { put("type", "integer"); put("description", "New polling interval in minutes (5-1440)") }
            },
            required = listOf("interval_minutes"),
        ),
    ) { request ->
        try {
            val minutes = request.params.arguments?.get("interval_minutes")?.jsonPrimitive?.int
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'interval_minutes' is required")),
                    isError = true,
                )
            scheduler.setInterval(minutes)
            CallToolResult(content = listOf(TextContent(text = "Polling interval set to $minutes minutes")))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }
}
