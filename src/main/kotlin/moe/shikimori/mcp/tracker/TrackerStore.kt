package moe.shikimori.mcp.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

class TrackerStore(dataDir: String = "data") {

    private val file = File(dataDir, "tracker.json")
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun load(): TrackerData = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext TrackerData()
        try {
            json.decodeFromString<TrackerData>(file.readText())
        } catch (_: Exception) {
            TrackerData()
        }
    }

    suspend fun save(data: TrackerData) = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parent, "tracker.json.tmp")
        tmp.writeText(json.encodeToString(TrackerData.serializer(), data))
        tmp.renameTo(file)
    }
}
