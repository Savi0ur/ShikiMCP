package moe.shikimori.mcp.tracker

import kotlinx.serialization.Serializable

@Serializable
data class TrackerData(
    val settings: TrackerSettings = TrackerSettings(),
    val trackedAnime: MutableMap<Int, TrackedAnime> = mutableMapOf(),
)

@Serializable
data class TrackerSettings(
    val defaultIntervalMinutes: Int = 30,
)

@Serializable
data class TrackedAnime(
    val animeId: Int,
    val name: String,
    val addedAt: String,
    val active: Boolean = true,
    val checkIntervalMinutes: Int? = null,
    val lastCheckedAt: String? = null,
    val currentSnapshot: AnimeSnapshot,
    val history: MutableList<ChangeEvent> = mutableListOf(),
)

@Serializable
data class AnimeSnapshot(
    val status: String,
    val episodesAired: Int,
    val episodesTotal: Int,
    val score: Double,
    val nextEpisodeAt: String? = null,
    val updatedAt: String,
    val capturedAt: String,
)

@Serializable
data class ChangeEvent(
    val detectedAt: String,
    val field: String,
    val oldValue: String,
    val newValue: String,
)

@Serializable
data class TrackerSummary(
    val totalTracked: Int,
    val activeTracked: Int,
    val periodHours: Int,
    val recentChanges: List<SummaryChange>,
    val upcomingEpisodes: List<UpcomingEpisode>,
    val scoreMovers: List<ScoreMover>,
)

@Serializable
data class SummaryChange(
    val animeId: Int,
    val animeName: String,
    val field: String,
    val oldValue: String,
    val newValue: String,
    val detectedAt: String,
)

@Serializable
data class UpcomingEpisode(
    val animeId: Int,
    val animeName: String,
    val nextEpisodeAt: String,
    val currentEpisode: Int,
    val totalEpisodes: Int,
)

@Serializable
data class ScoreMover(
    val animeId: Int,
    val animeName: String,
    val scoreChange: Double,
    val currentScore: Double,
)
