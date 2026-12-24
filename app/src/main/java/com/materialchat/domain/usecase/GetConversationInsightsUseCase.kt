package com.materialchat.domain.usecase

import com.materialchat.data.local.database.dao.ConversationDao
import com.materialchat.data.local.database.dao.MessageDao
import com.materialchat.data.local.database.entity.HourlyMessageCount
import com.materialchat.data.local.database.entity.ReplyTiming
import com.materialchat.domain.model.ActivityPoint
import com.materialchat.domain.model.InsightsData
import com.materialchat.domain.model.InsightsTimeRange
import com.materialchat.domain.model.ModelSpeedItem
import com.materialchat.domain.model.ModelUsageItem
import com.materialchat.domain.model.SpeedPoint
import com.materialchat.domain.model.TimeStep
import com.materialchat.domain.util.ModelIdentity
import com.materialchat.domain.util.ReplySpeed
import com.materialchat.domain.util.median
import com.materialchat.domain.util.percentile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * Reads and works out everything on the Insights page for one time range.
 *
 * The database counts; medians, which SQLite has no function for, are worked out here.
 */
class GetConversationInsightsUseCase @Inject constructor(
    private val messageDao: MessageDao,
    private val conversationDao: ConversationDao
) {
    suspend operator fun invoke(timeRange: InsightsTimeRange): InsightsData {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        // Whole days: a range that starts at this time of day shows a first day that is cut off.
        val since = timeRange.days?.let { today.minusDays(it - 1L).atStartOfDay(zone).toInstant().toEpochMilli() } ?: 0L
        val hours = messageDao.getMessageCountsByHour(since)
        val replies = messageDao.getReplyTimings(since)
        val chats = conversationDao.getConversationCountSince(since)
        val images = messageDao.getGeneratedImageCount(since)
        return withContext(Dispatchers.Default) { buildInsights(timeRange, today, zone, hours, replies, chats, images) }
    }
}

/** With fewer replies a "typical" speed is only the last one or two. */
internal const val MIN_REPLIES_FOR_SPEED = 3

/** A graph of all time shows at least a week, also on the first day. */
private const val MIN_DAYS_SHOWN = 7L

private data class MeasuredReply(val day: LocalDate, val speed: ReplySpeed)

internal fun buildInsights(
    timeRange: InsightsTimeRange,
    today: LocalDate,
    zone: ZoneId,
    hours: List<HourlyMessageCount>,
    replies: List<ReplyTiming>,
    chats: Int,
    images: Int
): InsightsData {
    val perDay = hours.groupBy({ LocalDate.parse(it.day) }, { it.count }).mapValues { it.value.sum() }
    val firstDay = timeRange.days?.let { today.minusDays(it - 1L) }
        ?: (perDay.keys + today.minusDays(MIN_DAYS_SHOWN - 1)).minBy { it.toEpochDay() }
    // A chat brought over from another phone can be dated ahead of this one's clock.
    val lastDay = (perDay.keys + today).maxBy { it.toEpochDay() }
    val daysShown = ChronoUnit.DAYS.between(firstDay, lastDay) + 1

    val activityStep = when {
        daysShown <= 100 -> TimeStep.DAY
        daysShown <= 2 * 366 -> TimeStep.WEEK
        else -> TimeStep.MONTH
    }
    // A model answers far less often than you write, so its graph needs wider steps.
    val trendStep = when {
        daysShown <= 31 -> TimeStep.DAY
        daysShown <= 366 -> TimeStep.WEEK
        else -> TimeStep.MONTH
    }

    val byHour = IntArray(24)
    val byWeekday = IntArray(7)
    hours.forEach { if (it.hour in byHour.indices) byHour[it.hour] += it.count }
    perDay.forEach { (day, count) -> byWeekday[day.dayOfWeek.value - 1] += count }

    val byModel = replies.groupBy { ModelIdentity.canonicalKey(it.modelName) }
        .mapNotNull { (key, rows) -> key?.let { it to rows } }
        .sortedByDescending { it.second.size }
    // The same model under two providers' names: shown under the one used most.
    val names = byModel.associate { (key, rows) ->
        key to rows.groupingBy { it.modelName }.eachCount().maxBy { it.value }.key
    }
    val measured = byModel.associate { (key, rows) ->
        key to rows.filterNot { it.isFusion }.mapNotNull { row ->
            ReplySpeed.of(row.firstTokenMs, row.totalMs, row.tokens, row.thinkingMs)?.let { speed ->
                MeasuredReply(Instant.ofEpochMilli(row.createdAt).atZone(zone).toLocalDate(), speed)
            }
        }
    }

    return InsightsData(
        timeRange = timeRange,
        chats = chats,
        messages = perDay.values.sum(),
        imagesMade = images,
        firstTokenMs = measured.values.flatten().firstTokens().typical(),
        tokensPerSecond = measured.values.flatten().writingSpeeds().typical(),
        activity = activity(perDay, firstDay, lastDay, activityStep),
        activityStep = activityStep,
        byHour = byHour.toList(),
        byWeekday = byWeekday.toList(),
        modelUsage = byModel.map { (key, rows) -> ModelUsageItem(names.getValue(key), rows.size) },
        modelSpeeds = byModel.mapNotNull { (key, _) ->
            modelSpeed(key, names.getValue(key), measured.getValue(key), trendStep)
        },
        trendStep = trendStep
    )
}

private fun modelSpeed(key: String, name: String, replies: List<MeasuredReply>, step: TimeStep): ModelSpeedItem? {
    val firstTokens = replies.firstTokens()
    return ModelSpeedItem(
        key = key,
        modelName = name,
        replies = replies.size,
        firstTokenMs = firstTokens.typical() ?: return null,
        slowFirstTokenMs = firstTokens.percentile(0.9) ?: return null,
        tokensPerSecond = replies.writingSpeeds().typical(),
        trend = replies.groupBy { it.day.startOf(step) }.toList().sortedBy { it.first.toEpochDay() }.mapNotNull { (start, inStep) ->
            SpeedPoint(
                start = start,
                firstTokenMs = inStep.firstTokens().median() ?: return@mapNotNull null,
                tokensPerSecond = inStep.writingSpeeds().median()
            )
        }
    )
}

private fun List<MeasuredReply>.firstTokens(): List<Double> = map { it.speed.firstTokenMs.toDouble() }

private fun List<MeasuredReply>.writingSpeeds(): List<Double> = mapNotNull { it.speed.tokensPerSecond }

private fun List<Double>.typical(): Double? = takeIf { it.size >= MIN_REPLIES_FOR_SPEED }?.median()

/** One point per step, also for the steps without a message. */
private fun activity(perDay: Map<LocalDate, Int>, first: LocalDate, last: LocalDate, step: TimeStep): List<ActivityPoint> {
    val counts = HashMap<LocalDate, Int>()
    perDay.forEach { (day, count) -> counts.merge(day.startOf(step), count, Int::plus) }
    return generateSequence(first.startOf(step)) { it.next(step) }
        .takeWhile { it <= last }
        .map { ActivityPoint(it, counts[it] ?: 0) }
        .toList()
}

private fun LocalDate.startOf(step: TimeStep): LocalDate = when (step) {
    TimeStep.DAY -> this
    TimeStep.WEEK -> with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    TimeStep.MONTH -> withDayOfMonth(1)
}

private fun LocalDate.next(step: TimeStep): LocalDate = when (step) {
    TimeStep.DAY -> plusDays(1)
    TimeStep.WEEK -> plusWeeks(1)
    TimeStep.MONTH -> plusMonths(1)
}
