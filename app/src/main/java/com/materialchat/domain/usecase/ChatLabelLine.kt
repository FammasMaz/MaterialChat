package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.StreamingState
import com.materialchat.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.first

/** What a chat is called in the chat list, as the model wrote it. */
data class ChatLabel(
    val title: String,
    val icon: String?,
    val summary: String?
)

/**
 * How a reply names its own chat: a final line `[[chat: 🚗 | Car insurance options | Comparing …]]`.
 * The app hides the line (also while it is still streaming in), so the title, the emoji and the
 * summary cost one short line instead of a second request to another model.
 */
object ChatLabelLine {
    private const val OPEN = "[[chat"
    private const val MAX_SUMMARY_CHARS = 160

    /** The line, also when the model dressed it up as `code` or **bold**. */
    private val MARKER = Regex(
        """(?:^[ \t]*[*_`]{1,3})?\[\[\s*chat\s*:([^\n]*?)\]\](?:[*_`]{1,3}[ \t]*$)?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    /** The line with its closing brackets missing, at the very end of a finished reply. */
    private val UNCLOSED = Regex("""\[\[\s*chat\s*:([^\n]*?)\]?\s*$""", RegexOption.IGNORE_CASE)
    private val RULE_ABOVE = Regex("""\n\s*(-{3,}|\*{3,}|_{3,})\s*$""")
    private val PLACEHOLDERS = setOf("title", "emoji", "summary")
    private val QUOTE_LINE = Regex("""(?m)^\s*>.*$""")
    private val SPACES = Regex("\\s+")

    data class Parsed(val content: String, val label: ChatLabel?)

    /** [prompt], asking for the line as well. */
    fun appendTo(prompt: String, isBranch: Boolean): String =
        listOf(prompt, instruction(isBranch)).filter { it.isNotBlank() }.joinToString("\n\n")

    private fun instruction(isBranch: Boolean): String =
        "When your reply is complete, add one last line in exactly this form: [[chat: EMOJI | TITLE | SUMMARY]]\n" +
            "EMOJI is one emoji for the topic. TITLE names the chat in at most 6 words. " +
            "SUMMARY says in at most 9 words what the user wants from this chat, adding to the title instead of repeating it. " +
            "Write both in the user's language, without quotes, Markdown or line breaks." +
            (if (isBranch) " This chat branched off an earlier one: name what is different in it." else "") +
            " The app removes this line and uses it in the chat list, so never mention it."

    /** Removes the line, and a line still being streamed in at the very end. */
    fun stripForDisplay(content: String): String {
        if (!content.contains('[')) return content
        val withoutComplete = if (MARKER.containsMatchIn(content)) removeMarkers(content) else content
        return dropUnfinishedLine(withoutComplete, OPEN, hideSingleBracket = true)
    }

    /** The finished reply without the line, and what the line said. */
    fun parse(content: String): Parsed {
        val closed = MARKER.findAll(content).lastOrNull()
        val label = when {
            closed != null -> readLabel(closed.groupValues[1])
            // Cut off after the title: the title is still whole.
            else -> UNCLOSED.find(content)?.groupValues?.get(1)
                ?.takeIf { text -> text.count { it == '|' } >= 2 }
                ?.let(::readLabel)
        }
        val cleaned = if (closed != null) removeMarkers(content) else content
        return Parsed(dropUnfinishedLine(cleaned, OPEN, hideSingleBracket = false), label)
    }

    /** Stands in for the summary until a model writes one: what the user asked, on one line. */
    fun summaryFromQuestion(question: String): String? =
        question.replace(QUOTE_LINE, " ").replace(SPACES, " ").trim().take(MAX_SUMMARY_CHARS).ifBlank { null }

    /** The stored line as shown: one that was cut at the limit says so. */
    fun shownSummary(summary: String): String =
        // The cut can fall on a space, which is not stored.
        if (summary.length >= MAX_SUMMARY_CHARS - 1) summary.trimEnd() + "…" else summary

    private fun readLabel(text: String): ChatLabel? {
        val parts = text.split('|').map { it.trim() }
        val emoji = GenerateConversationTitleUseCase.EMOJI_PATTERN.find(parts[0])?.value
        // Without letters the whole part is the emoji: skin tones and such are not matched above.
        val icon = if (emoji != null && parts[0].none { it.isLetter() }) parts[0] else emoji
        val besideIcon = if (parts[0].any { it.isLetter() }) parts[0].drop(icon?.length ?: 0).trim() else ""
        // "🚗 | Title | Summary" as asked for, or "🚗 Title | Summary".
        val texts = if (besideIcon.isEmpty()) parts.drop(1) else listOf(besideIcon) + parts.drop(1)
        val title = GenerateConversationTitleUseCase.cleanTitle(texts.firstOrNull().orEmpty())
        if (title.isBlank() || title.lowercase() in PLACEHOLDERS) return null
        val summary = texts.drop(1).joinToString(" ").replace(SPACES, " ").trim().trim('"', '*', '`')
            .removeSuffix(".").take(MAX_SUMMARY_CHARS)
            .takeUnless { it.isBlank() || it.lowercase() in PLACEHOLDERS }
        return ChatLabel(title, icon, summary)
    }

    private fun removeMarkers(content: String): String =
        MARKER.replace(content, "").trimEnd().replace(RULE_ABOVE, "").trimEnd()
}

/**
 * Drops a hidden `[[…]]` line starting with [open] that has begun but not finished at the very
 * end of [content].
 */
internal fun dropUnfinishedLine(content: String, open: String, hideSingleBracket: Boolean): String {
    val start = content.lastIndexOf("[[")
    if (start < 0) {
        // While streaming, a single trailing "[" may be the start of a marker.
        return if (hideSingleBracket && content.endsWith("[")) content.dropLast(1).trimEnd() else content
    }
    val tail = content.substring(start).lowercase().replace(" ", "")
    val unfinished = if (tail.length <= open.length) open.startsWith(tail) else tail.startsWith(open) && !tail.contains("]]")
    return if (unfinished) content.substring(0, start).trimEnd() else content
}

/** Whether the first answer in [conversation] should also name it. Small on-device models are not asked to. */
internal suspend fun AppPreferences.namesChatInReply(conversation: Conversation, provider: Provider): Boolean =
    conversation.isUntitled && !provider.type.isOnDevice &&
        aiGeneratedTitlesEnabled.first() && titlesFromReply.first()

/** Takes the hidden line out of the reply. [onLabel] gets what it said once the reply is complete. */
internal fun StreamingState.withoutChatLabel(onLabel: (ChatLabel?) -> Unit): StreamingState = when (this) {
    is StreamingState.Streaming -> copy(content = ChatLabelLine.stripForDisplay(content))
    is StreamingState.Completed -> ChatLabelLine.parse(finalContent).let { parsed ->
        onLabel(parsed.label)
        copy(finalContent = parsed.content)
    }
    is StreamingState.Error -> copy(partialContent = partialContent?.let(ChatLabelLine::stripForDisplay))
    is StreamingState.Cancelled -> copy(partialContent = partialContent?.let(ChatLabelLine::stripForDisplay))
    else -> this
}

/** Names the chat as its own answer said to, unless it was named in the meantime. */
internal suspend fun ConversationRepository.applyChatLabel(
    conversation: Conversation,
    label: ChatLabel,
    modelName: String
) {
    label.summary?.let { setConversationSummary(conversation.id, it) }
    if (nameUntitledConversation(conversation.id, label.title, label.icon)) {
        updateConversationTitleGenerationMetadata(
            conversationId = conversation.id,
            providerId = conversation.providerId,
            modelName = modelName,
            generatedAt = System.currentTimeMillis()
        )
    }
}
