package com.materialchat.domain.usecase

/**
 * How a reply says which "Reference chat history" context it relied on: a final line
 * `[[history: c2, c5, profile]]`. The app hides the line (also while it is still streaming in)
 * and turns it into the "Chat history used" pill, so the pill reflects what the model says it
 * actually used rather than everything that was available.
 */
object ChatHistoryCitation {

    const val PROFILE_LABEL = "profile"

    const val INSTRUCTION =
        "If, and only if, your reply actually relied on something inside <chat_history>, end the reply with one final line " +
            "in exactly this form: [[history: c2, c5, profile]] listing just the labels you relied on " +
            "(cN for a past chat, \"profile\" for the About-the-user section). If you did not rely on it, add no such line. " +
            "The app hides this line and shows it to the user as a \"Chat history used\" indicator."

    private const val OPEN = "[[history"

    private val MARKER = Regex("""\[\[\s*history\s*:([^\n]*?)]]""", RegexOption.IGNORE_CASE)
    private val CHAT_LABEL = Regex("""^c\s*(\d{1,3})$""", RegexOption.IGNORE_CASE)

    data class Parsed(
        val content: String,
        /** 1-based chat labels cited, in citation order, deduplicated. */
        val chatNumbers: List<Int>,
        val profileUsed: Boolean
    ) {
        val cited: Boolean get() = chatNumbers.isNotEmpty() || profileUsed
    }

    /** Removes complete markers and a marker still being streamed in at the very end. */
    fun stripForDisplay(content: String): String {
        // Untouched unless a marker is present, so streaming text keeps its trailing spaces
        // (word-boundary haptics depend on them).
        if (!content.contains('[')) return content
        val withoutComplete = if (MARKER.containsMatchIn(content)) removeMarkers(content) else content
        return stripPartial(withoutComplete, hideSingleBracket = true)
    }

    /** Drops a marker that has started but not finished at the very end of [content]. */
    private fun stripPartial(content: String, hideSingleBracket: Boolean): String {
        val start = content.lastIndexOf("[[")
        if (start < 0) {
            // While streaming, a single trailing "[" may be the start of a marker.
            return if (hideSingleBracket && content.endsWith("[")) content.dropLast(1).trimEnd() else content
        }
        val tail = content.substring(start).lowercase().replace(" ", "")
        val partialMarker = if (tail.length <= OPEN.length) OPEN.startsWith(tail) else tail.startsWith(OPEN) && !tail.contains("]]")
        return if (partialMarker) content.substring(0, start).trimEnd() else content
    }

    /** Final content without markers, plus what they cited. */
    fun parse(content: String): Parsed {
        val numbers = LinkedHashSet<Int>()
        var profile = false
        MARKER.findAll(content).forEach { match ->
            match.groupValues[1].split(',', ';', ' ')
                .map { it.trim().trim('[', ']', '"', '\'', '.') }
                .filter { it.isNotEmpty() }
                .forEach { label ->
                    when {
                        label.equals(PROFILE_LABEL, ignoreCase = true) ||
                            label.equals("about", ignoreCase = true) -> profile = true
                        else -> CHAT_LABEL.find(label)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it > 0) numbers += it }
                    }
                }
        }
        val cleaned = if (MARKER.containsMatchIn(content)) removeMarkers(content) else content
        return Parsed(stripPartial(cleaned, hideSingleBracket = false), numbers.toList(), profile)
    }

    private fun removeMarkers(content: String): String = MARKER.replace(content, "").trimEnd()
}
