package com.materialchat.ui.components

import android.content.Context
import android.os.Vibrator
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class HapticFeedbackManagerTest {
    @Suppress("DEPRECATION")
    @Test
    fun `live mute and local gates silence every pattern without recreating the manager`() {
        val context = mockk<Context>()
        val view = mockk<View>()
        val vibrator = mockk<Vibrator>()
        val feedback = mockk<HapticFeedback>(relaxUnitFun = true)
        every { context.getSystemService(Context.VIBRATOR_SERVICE) } returns vibrator
        every { vibrator.hasVibrator() } returns true
        every { view.isHapticFeedbackEnabled } returns true
        var enabled = true
        val manager = HapticFeedbackManager(context, feedback, view) { enabled }
        manager.perform(HapticPattern.LONG_PRESS)
        enabled = false
        HapticPattern.entries.forEach { manager.perform(it) }
        enabled = true
        HapticPattern.entries.forEach { manager.perform(it, enabled = false) }
        every { view.isHapticFeedbackEnabled } returns false
        HapticPattern.entries.forEach { manager.perform(it) }
        verify(exactly = 1) { feedback.performHapticFeedback(any()) }
        verify(exactly = 0) { view.performHapticFeedback(any()) }
        every { view.isHapticFeedbackEnabled } returns true
        manager.perform(HapticPattern.LONG_PRESS)
        verify(exactly = 2) { feedback.performHapticFeedback(any()) }
    }
}
