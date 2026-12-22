package com.materialchat.ui.components

import android.text.format.DateUtils
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar

/**
 * Relative date label for conversation list fast scroll. Counts calendar days, as the rows do:
 * 11 PM last night is yesterday, not "less than 24 hours ago".
 */
fun fastScrollDateLabel(updatedAtMillis: Long, now: Long = System.currentTimeMillis()): String {
    fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val diffDays = ChronoUnit.DAYS.between(day(updatedAtMillis), day(now))
    return when {
        diffDays <= 0 -> "Today"
        diffDays == 1L -> "Yesterday"
        diffDays < 7 -> DateUtils.getRelativeTimeSpanString(
            updatedAtMillis,
            now,
            DateUtils.DAY_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
        else -> {
            // Reuse a single Calendar instance for both the target date and the
            // current year (previously two Calendar.getInstance() allocations).
            val cal = Calendar.getInstance()
            val currentYear = cal.get(Calendar.YEAR)
            cal.timeInMillis = updatedAtMillis
            val month = cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, java.util.Locale.getDefault())
            val year = cal.get(Calendar.YEAR)
            if (year == currentYear) {
                "${cal.get(Calendar.DAY_OF_MONTH)} $month"
            } else {
                "${cal.get(Calendar.DAY_OF_MONTH)} $month $year"
            }
        }
    }
}

/**
 * Date label for chat message fast scroll (by [createdAt]).
 */
fun fastScrollMessageDateLabel(createdAtMillis: Long): String = fastScrollDateLabel(createdAtMillis)