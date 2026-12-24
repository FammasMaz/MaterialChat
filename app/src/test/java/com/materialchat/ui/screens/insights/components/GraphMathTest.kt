package com.materialchat.ui.screens.insights.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphMathTest {
    @Test
    fun `the line goes through its points and never past them`() {
        val ys = floatArrayOf(0f, 0f, 9f, 1f, 1f)
        val out = FloatArray(401)
        sampleCurve(floatArrayOf(0f, 1f, 2f, 3f, 4f), ys, out)
        for (i in ys.indices) assertEquals(ys[i], out[i * 100], 0.001f)
        assertTrue("no value below zero or above the peak", out.all { it >= -0.001f && it <= 9.001f })
        assertTrue("flat stays flat", (0..100).all { out[it] == 0f })
    }

    @Test
    fun `uneven gaps and single points work`() {
        val out = FloatArray(11)
        sampleCurve(floatArrayOf(0f, 1f, 10f), floatArrayOf(0f, 1f, 10f), out)
        assertEquals(5f, out[5], 0.01f)
        sampleCurve(floatArrayOf(3f), floatArrayOf(7f), out)
        assertTrue(out.all { it == 7f })
    }

    @Test
    fun `graph tops are round and at least the highest value`() {
        assertEquals(1.0, roundTop(0.0), 0.0)
        assertEquals(40.0, roundTop(37.0), 0.001)
        assertEquals(150.0, roundTop(101.0), 0.001)
        assertEquals(1000.0, roundTop(999.0), 0.001)
    }

    @Test
    fun `one hung reply does not flatten a speed graph`() {
        assertEquals("ends near the usual values", 1.5, speedTop(listOf(0.5, 0.5, 0.6, 0.4, 120.0)), 0.001)
        assertEquals("ordinary values all fit", 0.6, speedTop(listOf(0.4, 0.5, 0.6)), 0.001)
    }

    @Test
    fun `percents add up to a hundred`() {
        assertEquals(listOf(34, 33, 33), wholePercents(listOf(1, 1, 1)))
        assertEquals(100, wholePercents(listOf(997, 1, 1, 1)).sum())
        assertEquals(listOf(0), wholePercents(listOf(0)))
    }

    @Test
    fun `waits read naturally`() {
        assertEquals("12 s", formatWait(12_300.0))
        assertEquals("1 min", formatWait(59_800.0))
        assertEquals("1 min 5 s", formatWait(65_000.0))
        assertEquals("1 message", counted(1, "message", "messages"))
    }
}
