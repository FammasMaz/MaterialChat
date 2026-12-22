package com.materialchat.domain.usecase

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.repository.ConversationRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps "u up?" / "test" / "hello?" model-check chats out of the conversation list by archiving
 * them (never deleting), so they stay recoverable from the Archived filter.
 *
 * - After a reply completes, a qualifying chat is archived.
 * - If the user then continues that chat with a real message, it is unarchived again.
 * - Chats that already exist are swept once (and again whenever the setting is re-enabled).
 *
 * Branched conversations are left alone: archiving acts on the whole thread tree.
 */
@Singleton
class AutoArchiveConnectionChecksUseCase @Inject constructor(
    private val conversationRepository: ConversationRepository,
    private val appPreferences: AppPreferences
) {

    /** Call once the assistant reply for [conversationId] has completed successfully. */
    suspend fun onReplyCompleted(conversationId: String): Boolean {
        if (!appPreferences.autoArchiveConnectionChecks.first()) return false
        val conversation = conversationRepository.getConversation(conversationId) ?: return false
        if (!isEligibleThread(conversation) || conversation.isArchived || conversation.isPinned) return false
        val messages = conversationRepository.getMessages(conversationId)
        val replied = messages.any { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
        if (!replied || !ConnectionCheckDetector.isConnectionCheckConversation(messages)) return false
        conversationRepository.archiveConversation(conversationId)
        return true
    }

    /**
     * Call after a new user message is saved. A chat we archived as a check that the user now
     * continues with a real message comes back to the main list.
     */
    suspend fun onUserMessageSaved(conversationId: String): Boolean {
        if (!appPreferences.autoArchiveConnectionChecks.first()) return false
        val conversation = conversationRepository.getConversation(conversationId) ?: return false
        if (!conversation.isArchived || !isEligibleThread(conversation)) return false
        val messages = conversationRepository.getMessages(conversationId)
        val lastUserIndex = messages.indexOfLast { it.role == MessageRole.USER }
        if (lastUserIndex <= 0) return false
        val before = messages.subList(0, lastUserIndex)
        val wasCheck = ConnectionCheckDetector.isConnectionCheckConversation(before)
        val stillCheck = ConnectionCheckDetector.isConnectionCheckConversation(messages)
        if (!wasCheck || stillCheck) return false
        conversationRepository.unarchiveConversation(conversationId)
        return true
    }

    /**
     * Archives existing check chats once. Returns how many were archived (0 when disabled or
     * already swept).
     */
    suspend fun sweepExisting(): Int {
        if (!appPreferences.autoArchiveConnectionChecks.first()) return 0
        if (appPreferences.connectionCheckSweepDone.first()) return 0
        var archived = 0
        for (id in conversationRepository.getConnectionCheckCandidateIds(
            maxUserMessages = ConnectionCheckDetector.MAX_USER_MESSAGES,
            maxUserMessageChars = ConnectionCheckDetector.MAX_MESSAGE_CHARS
        )) {
            val messages = conversationRepository.getMessages(id)
            if (messages.any { it.isStreaming }) continue
            if (ConnectionCheckDetector.isConnectionCheckConversation(messages)) {
                conversationRepository.archiveConversation(id)
                archived++
            }
        }
        appPreferences.setConnectionCheckSweepDone(true)
        return archived
    }

    private suspend fun isEligibleThread(conversation: Conversation): Boolean =
        !conversation.isEphemeral &&
            !conversation.isBranch &&
            conversationRepository.getBranchCount(conversation.id) == 0
}
