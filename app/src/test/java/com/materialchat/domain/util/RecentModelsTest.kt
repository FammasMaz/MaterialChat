package com.materialchat.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentModelsTest {
    private fun List<String>.ranked(vararg used: String) = recentlyUsedFirst(used.toList()) { it }

    @Test
    fun `used models come first, last used on top, and the rest keep their order`() {
        assertEquals(
            listOf("c", "a", "z", "b", "y"),
            listOf("z", "a", "b", "c", "y").ranked("c", "a")
        )
    }

    @Test
    fun `without any use the list stays as it was`() {
        val models = listOf("z", "a", "b")
        assertEquals(models, models.ranked())
        assertEquals(models, models.ranked("gone from this provider"))
    }

    @Test
    fun `the same model is found under another provider's name`() {
        assertEquals(
            listOf("openai/gpt-5", "x-ai/grok-4", "gemini-3"),
            listOf("gemini-3", "x-ai/grok-4", "openai/gpt-5").ranked("gpt-5", "opencode/Grok-4", "openrouter/openai/gpt-5")
        )
    }

    @Test
    fun `of two names for one model the one that was used comes first`() {
        assertEquals(
            listOf("google/gemini-3", "gemini-3", "other"),
            listOf("other", "gemini-3", "google/gemini-3").ranked("google/gemini-3")
        )
    }

    @Test
    fun `the used part is told apart from the rest`() {
        val split = listOf("a", "b", "c").splitByRecentUse(listOf("b")) { it }
        assertEquals(listOf("b"), split.recent)
        assertEquals(listOf("a", "c"), split.others)
    }
}
