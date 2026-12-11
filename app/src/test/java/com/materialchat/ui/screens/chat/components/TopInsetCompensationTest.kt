package com.materialchat.ui.screens.chat.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TopInsetCompensationTest {
    @Test
    fun `header unfolding mid-list scrolls forward by the same amount`() {
        assertEquals(40f, topInsetCompensation(40f, Float.POSITIVE_INFINITY, wasAtTop = false), 0f)
    }

    @Test
    fun `header unfolding at the list top lets the content follow it down`() {
        assertEquals(0f, topInsetCompensation(40f, Float.POSITIVE_INFINITY, wasAtTop = true), 0f)
    }

    @Test
    fun `header folding mid-list scrolls back by the same amount`() {
        assertEquals(-40f, topInsetCompensation(-40f, Float.POSITIVE_INFINITY, wasAtTop = false), 0f)
    }

    @Test
    fun `header folding at the list end does not double-compensate the list's own refill`() {
        assertEquals(0f, topInsetCompensation(-40f, 0f, wasAtTop = false), 0f)
    }

    @Test
    fun `header folding near the end compensates only what was left to scroll`() {
        assertEquals(-15f, topInsetCompensation(-40f, 15f, wasAtTop = false), 0f)
    }

    @Test
    fun `no inset change, no scroll`() {
        assertEquals(0f, topInsetCompensation(0f, 0f, wasAtTop = false), 0f)
    }
}
