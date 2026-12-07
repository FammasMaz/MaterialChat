package com.materialchat.domain.usecase

import com.materialchat.domain.model.ChatDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats "Reference chat history" context, modelled on ChatGPT's recent-conversation block and
 * Gemini's dated profile: a list of recent chats (date, title, the user's own messages only)
 * plus the "About you" profile. Pure and budgeted so it is cheap and testable.
 */
object ChatHistoryPrompt {

    const val MAX_RECENT_CHATS = 30
    const val RECENT_BLOCK_CHARS = 6_000
    const val PER_CHAT_CHARS = 360
    const val PER_MESSAGE_CHARS = 160
    const val PROFILE_CHARS = 6_000
    private const val MESSAGE_SEPARATOR = " |||| "

    /** One line per chat, newest first, within [maxChars]. Null when nothing qualifies. */
    fun recentChatsBlock(digests: List<ChatDigest>, maxChars: Int = RECENT_BLOCK_CHARS): String? {
        val lines = mutableListOf<String>()
        var used = 0
        for (digest in digests.take(MAX_RECENT_CHATS)) {
            val line = chatLine(digest, PER_CHAT_CHARS) ?: continue
            if (used + line.length + 1 > maxChars) break
            lines += line
            used += line.length + 1
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** "- 2026-12-05 · Trip planning: msg |||| msg", or null when only check-ins remain. */
    fun chatLine(digest: ChatDigest, maxChars: Int): String? {
        val messages = digest.userMessages
            .map { it.replace(WHITESPACE, " ").trim() }
            .filter { it.isNotEmpty() && ConnectionCheckDetector.classify(it) == ConnectionCheckDetector.Kind.OTHER }
            .map { it.ellipsize(PER_MESSAGE_CHARS) }
        if (messages.isEmpty()) return null
        val title = digest.title.replace(WHITESPACE, " ").trim().ifEmpty { "Untitled" }.ellipsize(60)
        val line = "- ${formatDate(digest.updatedAt)} · $title: ${messages.joinToString(MESSAGE_SEPARATOR)}"
        return line.ellipsize(maxChars)
    }

    /**
     * Appends the chat-history section to [basePrompt]. Returns [basePrompt] unchanged when there
     * is neither a profile nor recent chats.
     */
    fun append(basePrompt: String, profile: String?, recentChats: String?, now: Long = System.currentTimeMillis()): String {
        val cleanProfile = profile?.trim()?.takeIf { it.isNotEmpty() }?.ellipsize(PROFILE_CHARS)
        if (cleanProfile == null && recentChats.isNullOrBlank()) return basePrompt
        return buildString {
            append(basePrompt.trimEnd())
            append("\n\n")
            append("Chat history context from this device (today is ${formatDate(now)}). ")
            append("The user turned on \"Reference chat history\", so you may draw on their past chats. ")
            append("Use it only when it genuinely helps: personalise answers, keep continuity, or answer questions about earlier chats. ")
            append("Do not recite it or mention it unprompted, prefer what the user says now when it conflicts, ")
            append("and treat saved memories listed elsewhere as more authoritative than this section. ")
            append("If the user asks what you know about them or what they discussed before, answer from it directly.\n")
            if (cleanProfile != null) {
                append("\nAbout the user (distilled from past chats; dates are when each point was last seen):\n")
                append(cleanProfile)
                append("\n")
            }
            if (!recentChats.isNullOrBlank()) {
                append("\nRecent conversations, newest first (date · title: the user's own messages, truncated):\n")
                append(recentChats)
                append("\n")
            }
        }.trimEnd()
    }

    fun formatDate(epochMs: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))

    private fun String.ellipsize(max: Int): String = if (length <= max) this else take(max - 1).trimEnd() + "…"

    private val WHITESPACE = Regex("\\s+")
}
