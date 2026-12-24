package com.materialchat.domain.model

import java.time.LocalDate

/**
 * Everything the Insights page shows for one time range.
 *
 * Pictures are counted in [imagesMade] only: no model number here includes them.
 */
data class InsightsData(
    val timeRange: InsightsTimeRange,
    val chats: Int = 0,
    val messages: Int = 0,
    val imagesMade: Int = 0,
    val firstTokenMs: Double? = null,
    val tokensPerSecond: Double? = null,
    val activity: List<ActivityPoint> = emptyList(),
    val activityStep: TimeStep = TimeStep.DAY,
    /** Messages by hour of the day, 0 to 23. */
    val byHour: List<Int> = List(24) { 0 },
    /** Messages by weekday, Monday first. */
    val byWeekday: List<Int> = List(7) { 0 },
    /** Most used first. */
    val modelUsage: List<ModelUsageItem> = emptyList(),
    /** Most used first. Only models with enough measured replies. */
    val modelSpeeds: List<ModelSpeedItem> = emptyList(),
    val trendStep: TimeStep = TimeStep.DAY
)

/** How much time one point of a graph stands for. */
enum class TimeStep { DAY, WEEK, MONTH }

/** Messages in the day, week or month that starts on [start]. */
data class ActivityPoint(val start: LocalDate, val messages: Int)

/** How many replies a model wrote, under the name used most for it. */
data class ModelUsageItem(
    val modelName: String,
    val count: Int
)

/**
 * How fast a model is: the typical reply (median) and the slow end (9 in 10 replies are faster).
 *
 * @property key [com.materialchat.domain.util.ModelIdentity.canonicalKey] of the model
 * @property replies How many replies were measured
 * @property tokensPerSecond Null with too few long enough replies
 */
data class ModelSpeedItem(
    val key: String,
    val modelName: String,
    val replies: Int,
    val firstTokenMs: Double,
    val slowFirstTokenMs: Double,
    val tokensPerSecond: Double?,
    val trend: List<SpeedPoint>
)

/** A model's typical speed in the day, week or month that starts on [start]. */
data class SpeedPoint(
    val start: LocalDate,
    val firstTokenMs: Double,
    val tokensPerSecond: Double?
)

/**
 * Time range options for filtering insights data.
 *
 * @property label Human-readable label for display
 * @property days Number of days to look back, today included, or null for all time
 */
enum class InsightsTimeRange(val label: String, val days: Int?) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    QUARTER("90 days", 90),
    ALL_TIME("All time", null)
}
