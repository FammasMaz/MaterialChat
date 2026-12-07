package com.materialchat.domain.usecase

import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole

/**
 * Recognises throwaway "is the model working?" chats — "up", "u up?", "are you up", "hello?",
 * "test", "ping" — so they can be archived instead of cluttering the history.
 *
 * Classification is purely lexical and deliberately conservative: a message only counts when
 * every word belongs to a small check/greeting vocabulary and at least one word is a real check
 * signal. A conversation qualifies only when all of its (few) user messages are checks or short
 * acknowledgements ("ok", "thanks") and at least one is a check.
 */
object ConnectionCheckDetector {

    enum class Kind { CHECK, ACK, OTHER }

    /** Maximum user turns a connection-check chat can have. */
    const val MAX_USER_MESSAGES = 4

    /** Longest raw message (trimmed) that can still be a check. */
    const val MAX_MESSAGE_CHARS = 48

    private const val MAX_TOKENS = 6

    /** Words that on their own make a message a connectivity/greeting check. */
    private val SIGNAL_WORDS = setOf(
        "up", "there", "alive", "awake", "working", "work", "works", "online", "ping", "pong",
        "test", "testing", "tests", "tst", "hi", "hii", "hey", "hello", "helo", "yo", "sup",
        "wassup", "wasup", "whatsup", "hola", "howdy", "here", "respond", "responding", "wake",
        "hru", "wyd", "wbu"
    ).mapTo(HashSet(), ::collapse)

    /** Glue words allowed around a signal ("are you up", "is this working", "you there?"). */
    private val FILLER_WORDS = setOf(
        "u", "you", "ya", "yu", "yall", "r", "are", "is", "it", "this", "thing", "does", "do",
        "can", "still", "anyone", "anybody", "somebody", "model", "bot", "ai", "chat", "how",
        "hows", "what", "whats", "s", "doing", "going", "again", "now", "please", "pls", "plz",
        "the", "a", "an", "and", "1", "2", "3", "12", "123", "1234", "one", "two", "three",
        "there", "rn", "today", "buddy", "bro", "man", "dude", "mate", "gpt", "claude",
        "gemini", "fren", "friend", "im", "back", "me"
    ).mapTo(HashSet(), ::collapse)

    /** Short replies a user sends after the check succeeded. */
    private val ACK_WORDS = setOf(
        "ok", "okay", "k", "kk", "okk", "cool", "nice", "good", "great", "thanks", "thank",
        "thx", "ty", "tysm", "cheers", "perfect", "awesome", "fine", "alright", "yes", "yep",
        "yeah", "ya", "lol", "haha", "bye", "gn", "nvm", "never", "mind", "works", "worked",
        "it", "you", "u", "that", "great", "nice", "one"
    ).mapTo(HashSet(), ::collapse)

    fun classify(text: String): Kind {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_MESSAGE_CHARS) return Kind.OTHER
        val tokens = tokenize(trimmed)
        if (tokens.isEmpty()) {
            // "?", "...", "👋" — a bare poke with no words.
            return if (trimmed.length <= 4) Kind.CHECK else Kind.OTHER
        }
        if (tokens.size > MAX_TOKENS) return Kind.OTHER
        if (tokens.all { it in SIGNAL_WORDS || it in FILLER_WORDS } && tokens.any { it in SIGNAL_WORDS }) {
            return Kind.CHECK
        }
        if (tokens.all { it in ACK_WORDS }) return Kind.ACK
        return Kind.OTHER
    }

    fun isConnectionCheck(text: String): Boolean = classify(text) == Kind.CHECK

    /**
     * True when [messages] form a throwaway check chat: 1..[MAX_USER_MESSAGES] text-only user
     * messages, each a check or an acknowledgement, at least one of them a check.
     */
    fun isConnectionCheckConversation(messages: List<Message>): Boolean {
        val userMessages = messages.filter { it.role == MessageRole.USER }
        if (userMessages.isEmpty() || userMessages.size > MAX_USER_MESSAGES) return false
        if (userMessages.any { it.attachments.isNotEmpty() }) return false
        val kinds = userMessages.map { classify(it.content) }
        return Kind.OTHER !in kinds && Kind.CHECK in kinds
    }

    private fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace("'", "")
            .replace("\u2019", "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
            .map(::collapse)

    /** Collapses repeated letters so "upppp", "heyyy" and "hellooo" match "up", "hey", "helo". */
    private fun collapse(word: String): String {
        if (word.length < 2) return word
        val out = StringBuilder(word.length)
        for (c in word) if (out.isEmpty() || out.last() != c) out.append(c)
        return out.toString()
    }
}
