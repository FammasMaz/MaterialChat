package com.materialchat.ui.screens.chat

import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole

/**
 * The answers of one chat that exist in more than one version, by the id of the question they
 * answer in that chat.
 *
 * "Redo with another model" copies a chat up to a question into a branch, and the branch keeps the
 * id of the original question ([Conversation.branchSourceMessageId]). So a chat can hold the
 * original question, or a copy of it with the same time. Either side may go on afterwards; the
 * versions stay with their own answer and do not move to the latest one.
 *
 * @param redoBranches All branches of this chat's family that have a source question, oldest first
 */
internal suspend fun findAnswerVersions(
    conversation: Conversation,
    messages: List<Message>,
    redoBranches: List<Conversation>,
    getMessage: suspend (String) -> Message?,
    getConversation: suspend (String) -> Conversation?
): Map<String, SiblingInfo> {
    val versions = mutableMapOf<String, SiblingInfo>()
    for ((sourceId, branches) in redoBranches.groupBy { it.branchSourceMessageId }) {
        if (sourceId == null) continue
        val question: Message
        val original: Conversation
        if (messages.any { it.id == sourceId }) {
            question = messages.first { it.id == sourceId }
            original = conversation
        } else if (conversation.branchSourceMessageId == sourceId) {
            val source = getMessage(sourceId) ?: continue
            question = messages.find { it.role == MessageRole.USER && it.createdAt == source.createdAt } ?: continue
            original = getConversation(source.conversationId) ?: continue
        } else {
            continue
        }
        val entries = (listOf(original) + branches).distinctBy { it.id }
            .map { SiblingEntry(conversationId = it.id, modelName = it.modelName) }
        val currentIndex = entries.indexOfFirst { it.conversationId == conversation.id }
        if (entries.size > 1 && currentIndex >= 0) {
            versions[question.id] = SiblingInfo(
                currentIndex = currentIndex,
                totalCount = entries.size,
                siblings = entries
            )
        }
    }
    return versions
}

/** The question the reply at [index] answers, or null if another reply to it follows. */
internal fun answeredQuestionId(messages: List<Message>, index: Int): String? {
    if (messages[index].role != MessageRole.ASSISTANT) return null
    if (messages.getOrNull(index + 1)?.role == MessageRole.ASSISTANT) return null
    return messages.subList(0, index).lastOrNull { it.role == MessageRole.USER }?.id
}
