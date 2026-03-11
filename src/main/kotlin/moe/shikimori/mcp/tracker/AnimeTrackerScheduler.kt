package moe.shikimori.mcp.tracker

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import moe.shikimori.mcp.ShikimoriClient
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.abs

class AnimeTrackerScheduler(
    private val client: ShikimoriClient,
    private val store: TrackerStore = TrackerStore(),
) {
    private val logger = LoggerFactory.getLogger(AnimeTrackerScheduler::class.java)
    private val mutex = Mutex()
    private lateinit var data: TrackerData
    private lateinit var scope: CoroutineScope

    fun start() {
        runBlocking { data = store.load() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch { tickLoop() }
        logger.info("Anime tracker started. Tracking {} anime.", data.trackedAnime.size)
    }

    fun stop() {
        runBlocking { mutex.withLock { store.save(data) } }
        scope.cancel()
        logger.info("Anime tracker stopped.")
    }

    private suspend fun tickLoop() {
        while (currentCoroutineContext().isActive) {
            delay(60_000)
            try {
                checkAllAnime()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error("Tracker tick error: {}", e.message)
            }
        }
    }

    private suspend fun checkAllAnime() {
        val now = Instant.now()
        val toCheck = mutex.withLock {
            data.trackedAnime.values.filter { entry ->
                entry.active && shouldCheck(entry, now)
            }.map { it.animeId }
        }

        if (toCheck.isEmpty()) return

        for (animeId in toCheck) {
            try {
                val rawJson = client.get("/api/animes/$animeId")
                val newSnapshot = parseSnapshot(rawJson)
                mutex.withLock {
                    val entry = data.trackedAnime[animeId] ?: return@withLock
                    val changes = detectChanges(entry.currentSnapshot, newSnapshot)
                    entry.history.addAll(changes)
                    data.trackedAnime[animeId] = entry.copy(
                        currentSnapshot = newSnapshot,
                        lastCheckedAt = now.toString(),
                        history = entry.history,
                    )
                    if (changes.isNotEmpty()) {
                        logger.info("Anime {} ({}): {} change(s) detected", animeId, entry.name, changes.size)
                    }
                }
            } catch (e: Exception) {
                logger.warn("Failed to check anime {}: {}", animeId, e.message)
            }
        }

        mutex.withLock { store.save(data) }
    }

    private fun shouldCheck(entry: TrackedAnime, now: Instant): Boolean {
        val lastChecked = entry.lastCheckedAt?.let { Instant.parse(it) } ?: return true
        val intervalMinutes = entry.checkIntervalMinutes ?: data.settings.defaultIntervalMinutes
        return ChronoUnit.MINUTES.between(lastChecked, now) >= intervalMinutes
    }

    private fun parseSnapshot(rawJson: String): AnimeSnapshot {
        val obj = Json.parseToJsonElement(rawJson).jsonObject
        return AnimeSnapshot(
            status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "unknown",
            episodesAired = obj["episodes_aired"]?.jsonPrimitive?.intOrNull ?: 0,
            episodesTotal = obj["episodes"]?.jsonPrimitive?.intOrNull ?: 0,
            score = obj["score"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            nextEpisodeAt = obj["next_episode_at"]?.jsonPrimitive?.contentOrNull,
            updatedAt = obj["updated_at"]?.jsonPrimitive?.contentOrNull ?: "",
            capturedAt = Instant.now().toString(),
        )
    }

    private fun detectChanges(old: AnimeSnapshot, new: AnimeSnapshot): List<ChangeEvent> {
        val now = Instant.now().toString()
        val changes = mutableListOf<ChangeEvent>()

        if (old.episodesAired != new.episodesAired) {
            changes += ChangeEvent(now, "episodes_aired", old.episodesAired.toString(), new.episodesAired.toString())
        }
        if (abs(old.score - new.score) >= 0.01) {
            changes += ChangeEvent(now, "score", old.score.toString(), new.score.toString())
        }
        if (old.status != new.status) {
            changes += ChangeEvent(now, "status", old.status, new.status)
        }
        if (old.nextEpisodeAt != new.nextEpisodeAt) {
            changes += ChangeEvent(now, "next_episode_at", old.nextEpisodeAt ?: "null", new.nextEpisodeAt ?: "null")
        }

        return changes
    }

    // --- Public API for MCP tools ---

    suspend fun addAnime(animeId: Int, intervalOverride: Int?): TrackedAnime {
        val rawJson = client.get("/api/animes/$animeId")
        val obj = Json.parseToJsonElement(rawJson).jsonObject
        val name = obj["russian"]?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: "Unknown"
        val snapshot = parseSnapshot(rawJson)

        val entry = TrackedAnime(
            animeId = animeId,
            name = name,
            addedAt = Instant.now().toString(),
            active = true,
            checkIntervalMinutes = intervalOverride,
            lastCheckedAt = Instant.now().toString(),
            currentSnapshot = snapshot,
        )

        mutex.withLock {
            data.trackedAnime[animeId] = entry
            store.save(data)
        }

        return entry
    }

    suspend fun removeAnime(animeId: Int, keepHistory: Boolean): Boolean {
        return mutex.withLock {
            if (keepHistory) {
                val entry = data.trackedAnime[animeId] ?: return@withLock false
                data.trackedAnime[animeId] = entry.copy(active = false)
            } else {
                data.trackedAnime.remove(animeId) ?: return@withLock false
            }
            store.save(data)
            true
        }
    }

    suspend fun listTracked(): List<TrackedAnime> {
        return mutex.withLock {
            data.trackedAnime.values.toList()
        }
    }

    suspend fun getHistory(animeId: Int, limit: Int): List<ChangeEvent> {
        return mutex.withLock {
            val entry = data.trackedAnime[animeId]
                ?: throw IllegalArgumentException("Anime $animeId is not tracked")
            entry.history.takeLast(limit)
        }
    }

    suspend fun getSummary(sinceHours: Int): TrackerSummary {
        return mutex.withLock {
            val cutoff = Instant.now().minus(sinceHours.toLong(), ChronoUnit.HOURS)
            val allEntries = data.trackedAnime.values

            val recentChanges = allEntries.flatMap { entry ->
                entry.history
                    .filter { Instant.parse(it.detectedAt).isAfter(cutoff) }
                    .map { change ->
                        SummaryChange(
                            animeId = entry.animeId,
                            animeName = entry.name,
                            field = change.field,
                            oldValue = change.oldValue,
                            newValue = change.newValue,
                            detectedAt = change.detectedAt,
                        )
                    }
            }.sortedByDescending { it.detectedAt }

            val upcomingEpisodes = allEntries
                .filter { it.active && it.currentSnapshot.nextEpisodeAt != null }
                .map { entry ->
                    UpcomingEpisode(
                        animeId = entry.animeId,
                        animeName = entry.name,
                        nextEpisodeAt = entry.currentSnapshot.nextEpisodeAt!!,
                        currentEpisode = entry.currentSnapshot.episodesAired,
                        totalEpisodes = entry.currentSnapshot.episodesTotal,
                    )
                }
                .sortedBy { it.nextEpisodeAt }

            val scoreMovers = allEntries.mapNotNull { entry ->
                val scoreChanges = entry.history.filter {
                    it.field == "score" && Instant.parse(it.detectedAt).isAfter(cutoff)
                }
                if (scoreChanges.isEmpty()) return@mapNotNull null
                val firstOld = scoreChanges.first().oldValue.toDoubleOrNull() ?: return@mapNotNull null
                val lastNew = scoreChanges.last().newValue.toDoubleOrNull() ?: return@mapNotNull null
                val delta = lastNew - firstOld
                if (abs(delta) < 0.01) return@mapNotNull null
                ScoreMover(
                    animeId = entry.animeId,
                    animeName = entry.name,
                    scoreChange = delta,
                    currentScore = entry.currentSnapshot.score,
                )
            }.sortedByDescending { abs(it.scoreChange) }

            TrackerSummary(
                totalTracked = allEntries.size,
                activeTracked = allEntries.count { it.active },
                periodHours = sinceHours,
                recentChanges = recentChanges,
                upcomingEpisodes = upcomingEpisodes,
                scoreMovers = scoreMovers,
            )
        }
    }

    suspend fun setInterval(minutes: Int) {
        require(minutes in 5..1440) { "Interval must be between 5 and 1440 minutes" }
        mutex.withLock {
            data = data.copy(settings = data.settings.copy(defaultIntervalMinutes = minutes))
            store.save(data)
        }
    }
}
