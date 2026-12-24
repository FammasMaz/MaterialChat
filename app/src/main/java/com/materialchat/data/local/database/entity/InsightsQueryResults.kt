package com.materialchat.data.local.database.entity

import androidx.room.ColumnInfo

/** Messages in one hour of one day, both in the phone's time zone. */
data class HourlyMessageCount(
    /** YYYY-MM-DD */
    @ColumnInfo(name = "day")
    val day: String,
    @ColumnInfo(name = "hour")
    val hour: Int,
    @ColumnInfo(name = "count")
    val count: Int
)

/** The numbers stored with one written reply, without its text. */
data class ReplyTiming(
    @ColumnInfo(name = "model_name")
    val modelName: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "first_token_latency_ms")
    val firstTokenMs: Long?,
    @ColumnInfo(name = "total_duration_ms")
    val totalMs: Long?,
    @ColumnInfo(name = "thinking_duration_ms")
    val thinkingMs: Long?,
    @ColumnInfo(name = "generated_token_count")
    val tokens: Int?,
    /** Several models wrote it. */
    @ColumnInfo(name = "is_fusion")
    val isFusion: Boolean
)
