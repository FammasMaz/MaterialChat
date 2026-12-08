package com.materialchat.domain.usecase

import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.PastChatExcerpt

/**
 * Picks the past chats worth showing the model for the current message, from a full-text search
 * over every chat (not just recent ones). Pure, so the relevance rules are unit-testable.
 *
 * A chat qualifies when its matching messages share at least two of the message's topic words,
 * or the one distinctive topic word of a short message ("Lisbon?"). Everyday words never count.
 */
object PastChatSearch {

    const val MAX_CHATS = 5
    const val MAX_EXCERPTS_PER_CHAT = 2
    const val SEARCH_LIMIT = 200
    const val EXCERPT_CHARS = 280
    const val BLOCK_CHARS = 3_500

    data class Match(
        val conversationId: String,
        val title: String,
        val lastMatchAt: Long,
        val excerpts: List<PastChatExcerpt>,
        val matchedTerms: Int
    )

    /** Topic words of [message] to search for: lowercase, de-duplicated, no everyday words. */
    fun terms(message: String): List<String> = message.lowercase()
        .split(NON_WORD)
        .filter { it.length >= 3 && it !in STOP_WORDS && !it.all(Char::isDigit) }
        .distinct()
        .take(MAX_TERMS)

    fun rank(hits: List<PastChatExcerpt>, terms: List<String>): List<Match> {
        if (terms.isEmpty()) return emptyList()
        val minTerms = if (terms.size == 1) 1 else 2
        return hits
            .filter { !ChatHistoryPrompt.SECRET.containsMatchIn(it.excerpt) }
            .groupBy { it.conversationId }
            .mapNotNull { (conversationId, chatHits) ->
                val text = (chatHits.map { it.excerpt } + chatHits.first().title).joinToString(" ").lowercase()
                val matched = terms.count { term -> containsWordStartingWith(text, term) }
                if (matched < minTerms) return@mapNotNull null
                if (terms.size == 1 && terms.single().length < 5) return@mapNotNull null
                val best = chatHits
                    .sortedWith(
                        compareByDescending<PastChatExcerpt> { hit -> terms.count { containsWordStartingWith(hit.excerpt.lowercase(), it) } }
                            .thenByDescending { it.role == MessageRole.USER }
                            .thenByDescending { it.createdAt }
                    )
                    .take(MAX_EXCERPTS_PER_CHAT)
                Match(conversationId, chatHits.first().title, chatHits.maxOf { it.createdAt }, best, matched)
            }
            .sortedWith(compareByDescending<Match> { it.matchedTerms }.thenByDescending { it.lastMatchAt })
            .take(MAX_CHATS)
    }

    /** Lines for the prompt, one per chat: "- [cN] date · title: User: … | Assistant: …". */
    fun block(matches: List<Pair<Int, Match>>): String? {
        if (matches.isEmpty()) return null
        val lines = mutableListOf<String>()
        var used = 0
        for ((label, match) in matches) {
            val excerpts = match.excerpts.joinToString(" | ") { hit ->
                val who = if (hit.role == MessageRole.USER) "User" else "Assistant"
                "$who: " + hit.excerpt.replace(WHITESPACE, " ").trim().let {
                    if (it.length <= EXCERPT_CHARS) it else it.take(EXCERPT_CHARS - 1).trimEnd() + "…"
                }
            }
            val line = "- [c$label] ${ChatHistoryPrompt.formatDate(match.lastMatchAt)} · ${match.title.ifBlank { "Untitled" }}: $excerpts"
            if (used + line.length > BLOCK_CHARS) break
            lines += line
            used += line.length + 1
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun containsWordStartingWith(text: String, term: String): Boolean {
        var index = text.indexOf(term)
        while (index >= 0) {
            if (index == 0 || !text[index - 1].isLetterOrDigit()) return true
            index = text.indexOf(term, index + 1)
        }
        return false
    }

    private const val MAX_TERMS = 8
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val WHITESPACE = Regex("\\s+")

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "are", "was", "were", "have",
        "has", "had", "but", "not", "can", "could", "would", "should", "about", "from", "into",
        "over", "under", "then", "than", "them", "they", "our", "out", "all", "any", "just",
        "like", "what", "when", "where", "why", "how", "who", "which", "whom", "whose", "did",
        "does", "doing", "done", "make", "made", "using", "use", "need", "needs", "want", "wants",
        "thing", "things", "stuff", "some", "more", "much", "very", "really", "also", "only",
        "here", "there", "know", "think", "tell", "told", "said", "say", "says", "talk", "talked",
        "discuss", "discussed", "mention", "mentioned", "remember", "recall", "chat", "chats",
        "conversation", "conversations", "earlier", "before", "previously", "last", "time",
        "again", "please", "thanks", "thank", "help", "get", "got", "let", "lets", "its", "it's",
        "i'm", "im", "yes", "yeah", "okay", "now", "today", "one", "two", "will", "been", "being",
        "did", "didn", "don", "doesn", "isn", "aren", "wasn", "give", "show", "find", "write",
        "explain", "good", "great", "new", "old", "way", "ways", "work", "works", "into", "onto",
        "their", "there", "these", "those", "his", "her", "him", "she", "its", "may", "might",
        "must", "shall", "per", "via", "each", "every", "other", "another", "same", "different",
        "first", "next", "well", "still", "even", "back", "going", "gonna", "wanna"
    )
}
