package com.materialchat.ui.components

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class FastScrollDateLabelsTest {
    private fun at(day: Int, hour: Int) =
        LocalDateTime.of(2026, 3, day, hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `days are calendar days, as on the rows`() {
        assertEquals("Today", fastScrollDateLabel(at(10, 1), now = at(10, 9)))
        assertEquals("ten hours ago, but last night", "Yesterday", fastScrollDateLabel(at(9, 23), now = at(10, 9)))
        assertEquals("33 hours ago", "Yesterday", fastScrollDateLabel(at(9, 0), now = at(10, 9)))
    }
}
