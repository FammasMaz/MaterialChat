package com.materialchat.domain.usecase

import com.materialchat.domain.model.ChatDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryCitationTest {

    @Test
    fun `parse removes the marker and reads labels`() {
        val parsed = ChatHistoryCitation.parse("Sure — like your Lisbon plan.\n\n[[history: c2, c5, profile]]")
        assertEquals("Sure — like your Lisbon plan.", parsed.content)
        assertEquals(listOf(2, 5), parsed.chatNumbers)
        assertTrue(parsed.profileUsed)
    }

    @Test
    fun `parse tolerates spacing, brackets and case`() {
        val parsed = ChatHistoryCitation.parse("Answer\n[[ History : [c3] ; C1, Profile ]]")
        assertEquals("Answer", parsed.content)
        assertEquals(listOf(3, 1), parsed.chatNumbers)
        assertTrue(parsed.profileUsed)
    }

    @Test
    fun `no marker means nothing cited and text untouched`() {
        val text = "Plain answer with a [link](https://x.y) and arr[[0]] code.\n"
        val parsed = ChatHistoryCitation.parse(text)
        assertEquals(text, parsed.content)
        assertFalse(parsed.cited)
    }

    @Test
    fun `streaming hides a marker as it arrives and keeps trailing spaces otherwise`() {
        assertEquals("Hello ", ChatHistoryCitation.stripForDisplay("Hello "))
        assertEquals("Done.", ChatHistoryCitation.stripForDisplay("Done.\n["))
        assertEquals("Done.", ChatHistoryCitation.stripForDisplay("Done.\n[["))
        assertEquals("Done.", ChatHistoryCitation.stripForDisplay("Done.\n[[hist"))
        assertEquals("Done.", ChatHistoryCitation.stripForDisplay("Done.\n[[history: c1, pro"))
        assertEquals("Done.", ChatHistoryCitation.stripForDisplay("Done.\n[[history: c1]]"))
        assertEquals("See [[wiki]] page", ChatHistoryCitation.stripForDisplay("See [[wiki]] page"))
        assertEquals("x = a[[0]", ChatHistoryCitation.stripForDisplay("x = a[[0]"))
    }

    @Test
    fun `section maps labels to chats and ignores unknown ones`() {
        val chats = listOf(
            ChatDigest("a", "Lisbon trip", 1_764_547_200_000L, listOf("plan Lisbon")),
            ChatDigest("b", "Room bug", 1_764_547_200_000L, listOf("fix Room"))
        )
        val section = ChatHistorySection(profile = null, recentChats = "x", now = 0L, chats = chats)
        val (refs, profileUsed) = section.referencesFor(ChatHistoryCitation.parse("ok [[history: c2, c9, profile]]"))
        assertEquals(listOf("b"), refs.map { it.id })
        assertTrue(refs.single().label.startsWith("Room bug · "))
        assertFalse("no profile was sent, so it can't have been used", profileUsed)
    }

    @Test
    fun `numbered block labels chats in order`() {
        val numbered = ChatHistoryPrompt.numberedBlock(
            listOf(
                ChatDigest("a", "Trip", 1_764_547_200_000L, listOf("plan Lisbon in March")),
                ChatDigest("b", "Check", 1_764_547_200_000L, listOf("u up?")),
                ChatDigest("c", "Code", 1_764_547_200_000L, listOf("fix my Room query"))
            )
        )!!
        val lines = numbered.text.lines()
        assertTrue(lines[0].startsWith("- [c1] "))
        assertTrue(lines[1].startsWith("- [c2] ") && lines[1].contains("Code"))
        assertEquals(listOf("a", "c"), numbered.chats.map { it.conversationId })
    }
}
