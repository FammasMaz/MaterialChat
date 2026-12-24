package com.materialchat.domain.usecase

import com.materialchat.data.local.database.entity.HourlyMessageCount
import com.materialchat.data.local.database.entity.ReplyTiming
import com.materialchat.domain.model.InsightsData
import com.materialchat.domain.model.InsightsTimeRange
import com.materialchat.domain.model.TimeStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BuildInsightsTest {
    private val today = LocalDate.of(2026, 3, 18) // a Wednesday

    private fun reply(model: String, firstMs: Long?, tokensPerSecond: Int = 50, daysAgo: Long = 0, fusion: Boolean = false) =
        ReplyTiming(
            modelName = model,
            createdAt = today.minusDays(daysAgo).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            firstTokenMs = firstMs,
            totalMs = firstMs?.plus(10_000),
            thinkingMs = null,
            tokens = firstMs?.let { tokensPerSecond * 10 },
            isFusion = fusion
        )

    private fun build(
        range: InsightsTimeRange,
        hours: List<HourlyMessageCount> = emptyList(),
        replies: List<ReplyTiming> = emptyList()
    ): InsightsData = buildInsights(range, today, ZoneOffset.UTC, hours, replies, chats = 1, images = 2)

    @Test
    fun `one very slow reply does not decide how fast a model is`() {
        val data = build(
            InsightsTimeRange.MONTH,
            replies = List(9) { reply("steady", 2_000) } + List(9) { reply("quick", 500) } + reply("quick", 120_000)
        )
        val speeds = data.modelSpeeds.associateBy { it.key }
        assertEquals(500.0, speeds.getValue("quick").firstTokenMs, 0.001)
        assertEquals(2_000.0, speeds.getValue("steady").firstTokenMs, 0.001)
        assertEquals(50.0, data.tokensPerSecond!!, 0.001)
    }

    @Test
    fun `the same model from two providers is one`() {
        val data = build(InsightsTimeRange.WEEK, replies = List(2) { reply("openai/gpt-5", 1_000) } + reply("gpt-5", 1_000))
        assertEquals(listOf("openai/gpt-5" to 3), data.modelUsage.map { it.modelName to it.count })
        assertEquals(3, data.modelSpeeds.single().replies)
    }

    @Test
    fun `old and fusion replies count as use but not as speed`() {
        val data = build(
            InsightsTimeRange.WEEK,
            replies = List(4) { reply("m", null) } + List(4) { reply("m", 300, fusion = true) } + List(2) { reply("m", 300) }
        )
        assertEquals(10, data.modelUsage.single().count)
        assertEquals("two replies are not enough", 0, data.modelSpeeds.size)
        assertNull(data.firstTokenMs)
    }

    @Test
    fun `a range shows all its days, also the empty ones`() {
        val hours = listOf(HourlyMessageCount("2026-03-12", 9, 4), HourlyMessageCount("2026-03-18", 9, 1), HourlyMessageCount("2026-03-18", 23, 2))
        val data = build(InsightsTimeRange.WEEK, hours)
        assertEquals(TimeStep.DAY, data.activityStep)
        assertEquals(listOf(4, 0, 0, 0, 0, 0, 3), data.activity.map { it.messages })
        assertEquals(7, data.messages)
        assertEquals(5, data.byHour[9])
        assertEquals(listOf(0, 0, 3, 4, 0, 0, 0), data.byWeekday)
        assertEquals(2, data.imagesMade)
    }

    @Test
    fun `long times are shown in weeks and months`() {
        val year = build(InsightsTimeRange.ALL_TIME, listOf(HourlyMessageCount("2025-03-20", 9, 1), HourlyMessageCount("2026-03-18", 9, 2)))
        assertEquals(TimeStep.WEEK, year.activityStep)
        assertEquals(3, year.activity.sumOf { it.messages })
        assertEquals(LocalDate.of(2025, 3, 17), year.activity.first().start)
        assertEquals(TimeStep.MONTH, build(InsightsTimeRange.ALL_TIME, listOf(HourlyMessageCount("2023-03-20", 9, 1))).activityStep)
        assertEquals("a new user still sees a week", 7, build(InsightsTimeRange.ALL_TIME).activity.size)
    }

    @Test
    fun `the trend has a typical value per step`() {
        val data = build(
            InsightsTimeRange.MONTH,
            replies = listOf(reply("m", 900, daysAgo = 5), reply("m", 1_100, daysAgo = 5), reply("m", 400))
        )
        assertEquals(listOf(1_000.0, 400.0), data.modelSpeeds.single().trend.map { it.firstTokenMs })
    }
}
