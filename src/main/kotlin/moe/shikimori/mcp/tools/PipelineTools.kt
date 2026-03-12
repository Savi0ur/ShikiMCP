package moe.shikimori.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import moe.shikimori.mcp.ShikimoriClient
import java.io.File

private val lenientJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

fun registerPipelineTools(server: Server, client: ShikimoriClient) {

    // ── summarize_anime ─────────────────────────────────────────────────
    server.addTool(
        name = "summarize_anime",
        description = """
            Create a formatted human-readable summary of an anime.
            Provide EITHER an anime ID (will fetch from Shikimori) OR raw JSON data from a previous search_anime / get_anime call.
            Returns a structured Markdown summary. Use this after search_anime or get_anime to produce a clean summary before saving to a file.
        """.trimIndent(),
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("id") { put("type", "integer"); put("description", "Shikimori anime ID. If provided, fetches full anime data from API.") }
                putJsonObject("json_data") { put("type", "string"); put("description", "Raw JSON string from a previous search_anime or get_anime call. Use to avoid an extra API request.") }
                putJsonObject("format") { put("type", "string"); put("description", "Summary format: 'brief' (one paragraph), 'detailed' (full structured Markdown, default), 'bullet' (bullet-point list)") }
            },
            required = emptyList(),
        ),
    ) { request ->
        try {
            val args = request.params.arguments
            val id = args?.get("id")?.jsonPrimitive?.intOrNull
            val jsonData = args?.get("json_data")?.jsonPrimitive?.contentOrNull
            val format = args?.get("format")?.jsonPrimitive?.contentOrNull ?: "detailed"

            val element: JsonElement = when {
                jsonData != null -> lenientJson.parseToJsonElement(jsonData)
                id != null -> lenientJson.parseToJsonElement(client.get("/api/animes/$id"))
                else -> return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: provide either 'id' or 'json_data' parameter")),
                    isError = true,
                )
            }

            val animeList = when (element) {
                is JsonArray -> element.map { it.jsonObject }
                is JsonObject -> listOf(element)
                else -> return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: unexpected JSON structure")),
                    isError = true,
                )
            }

            if (animeList.isEmpty()) {
                return@addTool CallToolResult(
                    content = listOf(TextContent(text = "No anime found in the provided data.")),
                )
            }

            val summary = animeList.joinToString("\n\n---\n\n") { obj ->
                formatAnime(obj, format)
            }

            CallToolResult(content = listOf(TextContent(text = summary)))
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }

    // ── save_to_file ────────────────────────────────────────────────────
    server.addTool(
        name = "save_to_file",
        description = """
            Save text content to a file in the server's data directory.
            Returns a download URL path (e.g. /data/summaries/file.md) that can be appended to the server's base URL.
            Use this as the final step in a pipeline to persist results from summarize_anime or other tools.
        """.trimIndent(),
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                putJsonObject("content") { put("type", "string"); put("description", "Text content to save") }
                putJsonObject("filename") { put("type", "string"); put("description", "Filename, e.g. 'cowboy-bebop-summary.md'. Saved under data/ directory.") }
                putJsonObject("subfolder") { put("type", "string"); put("description", "Optional subfolder within data/ (e.g. 'summaries'). Created automatically.") }
            },
            required = listOf("content", "filename"),
        ),
    ) { request ->
        try {
            val args = request.params.arguments
            val content = args?.get("content")?.jsonPrimitive?.contentOrNull
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'content' is required")),
                    isError = true,
                )
            val rawFilename = args["filename"]?.jsonPrimitive?.contentOrNull
                ?: return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: 'filename' is required")),
                    isError = true,
                )
            val subfolder = args["subfolder"]?.jsonPrimitive?.contentOrNull

            val safeName = sanitizeFilename(rawFilename)
            if (safeName.isBlank()) {
                return@addTool CallToolResult(
                    content = listOf(TextContent(text = "Error: filename is empty after sanitization")),
                    isError = true,
                )
            }

            val baseDir = if (subfolder != null) {
                File("data", sanitizeFilename(subfolder))
            } else {
                File("data")
            }

            val file = File(baseDir, safeName)

            withContext(Dispatchers.IO) {
                file.parentFile?.mkdirs()
                file.writeText(content, Charsets.UTF_8)
            }

            val urlPath = if (subfolder != null) {
                "/mcp-files/${sanitizeFilename(subfolder)}/$safeName"
            } else {
                "/mcp-files/$safeName"
            }

            CallToolResult(
                content = listOf(TextContent(text = "File saved. Download path: $urlPath"))
            )
        } catch (e: Exception) {
            CallToolResult(content = listOf(TextContent(text = "Error: ${e.message}")), isError = true)
        }
    }
}

// ── Helpers ─────────────────────────────────────────────────────────────

private fun sanitizeFilename(name: String): String =
    name.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").take(200)

private val bbcodeRegex = Regex("""\[/?[a-z]+(?:=[^\]]*)?]""", RegexOption.IGNORE_CASE)

private fun stripBbcode(text: String): String = text.replace(bbcodeRegex, "").trim()

private fun JsonObject.str(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(key: String): Int? = get(key)?.jsonPrimitive?.intOrNull
private fun JsonObject.double(key: String): Double? = get(key)?.jsonPrimitive?.doubleOrNull

private fun formatAnime(obj: JsonObject, format: String): String {
    val name = obj.str("name") ?: "Unknown"
    val russian = obj.str("russian")
    val score = obj.double("score")
    val status = obj.str("status")
    val kind = obj.str("kind")
    val episodes = obj.int("episodes") ?: 0
    val episodesAired = obj.int("episodes_aired") ?: 0
    val airedOn = obj.str("aired_on")
    val releasedOn = obj.str("released_on")
    val rating = obj.str("rating")
    val descriptionRaw = obj.str("description") ?: obj.str("description_html")
    val description = descriptionRaw?.let { stripBbcode(it) }
    val animeUrl = obj.str("url")?.let { "https://shikimori.one$it" }

    val genres = obj["genres"]?.jsonArray?.mapNotNull {
        it.jsonObject.str("name") ?: it.jsonObject.str("russian")
    } ?: emptyList()

    val studios = obj["studios"]?.jsonArray?.mapNotNull {
        it.jsonObject.str("name")
    } ?: emptyList()

    val title = if (russian != null) "$name / $russian" else name
    val episodesStr = when {
        episodes > 0 -> "$episodes"
        episodesAired > 0 -> "$episodesAired aired"
        else -> "?"
    }
    val dateRange = listOfNotNull(airedOn, releasedOn).joinToString(" — ").ifBlank { null }

    return when (format) {
        "brief" -> buildString {
            append("$title — ")
            if (kind != null) append("$kind, ")
            append("$episodesStr ep.")
            if (score != null) append(", score $score")
            if (genres.isNotEmpty()) append(". Genres: ${genres.joinToString(", ")}")
            if (description != null) append(". $description")
            if (animeUrl != null) append(" | $animeUrl")
        }

        "bullet" -> buildString {
            appendLine("- **Title:** $title")
            if (animeUrl != null) appendLine("- **Link:** $animeUrl")
            if (kind != null) appendLine("- **Type:** $kind")
            appendLine("- **Episodes:** $episodesStr")
            if (score != null) appendLine("- **Score:** $score")
            if (status != null) appendLine("- **Status:** $status")
            if (dateRange != null) appendLine("- **Aired:** $dateRange")
            if (rating != null) appendLine("- **Rating:** $rating")
            if (studios.isNotEmpty()) appendLine("- **Studios:** ${studios.joinToString(", ")}")
            if (genres.isNotEmpty()) appendLine("- **Genres:** ${genres.joinToString(", ")}")
            if (description != null) appendLine("- **Description:** $description")
        }

        else -> buildString { // "detailed"
            appendLine("# $title")
            if (animeUrl != null) appendLine("**Shikimori:** $animeUrl")
            appendLine()
            val meta = listOfNotNull(
                kind?.let { "**Type:** $it" },
                "**Episodes:** $episodesStr",
                status?.let { "**Status:** $it" },
            ).joinToString(" | ")
            appendLine(meta)
            if (dateRange != null) appendLine("**Aired:** $dateRange")
            if (score != null) appendLine("**Score:** $score")
            if (rating != null) appendLine("**Rating:** $rating")
            if (studios.isNotEmpty()) appendLine("**Studios:** ${studios.joinToString(", ")}")
            if (genres.isNotEmpty()) appendLine("**Genres:** ${genres.joinToString(", ")}")
            if (description != null) {
                appendLine()
                appendLine("## Description")
                appendLine()
                appendLine(description)
            }
        }
    }
}
