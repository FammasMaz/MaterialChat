package com.materialchat.ui.screens.chat.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatEmptyStateTest {

    @Test
    fun `plain chat names the model`() {
        val copy = chatEmptyStateCopy(modelName = "gpt-5")
        assertEquals("Ask anything", copy.title)
        assertEquals("gpt-5 is ready. Replies stream in word by word.", copy.supporting)
    }

    @Test
    fun `blank model falls back to a generic line`() {
        val copy = chatEmptyStateCopy(modelName = "  ")
        assertEquals("Ask anything", copy.title)
        assertEquals("Replies stream in word by word.", copy.supporting)
    }
}
