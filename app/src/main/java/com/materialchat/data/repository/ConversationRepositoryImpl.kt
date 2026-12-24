package com.materialchat.data.repository

import android.content.Context
import com.materialchat.data.local.database.dao.ConversationDao
import com.materialchat.data.local.database.dao.MessageDao
import com.materialchat.data.local.database.entity.MessageEntity
import com.materialchat.data.mapper.AttachmentData
import com.materialchat.data.mapper.toDomain
import com.materialchat.data.mapper.toEntity
import com.materialchat.data.mapper.toConversationDomainList
import com.materialchat.data.mapper.toMessageDomainList
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.GeneratedImage
import com.materialchat.domain.model.MatchType
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageMatch
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.SearchQuery
import com.materialchat.domain.model.SearchResult
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.usecase.ChatLabelLine
import com.materialchat.util.AttachmentFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation of [ConversationRepository] that uses Room for persistence.
 */
@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    @ApplicationContext private val context: Context
) : ConversationRepository {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    // ========== Conversation Operations ==========

    override fun observeConversations(): Flow<List<Conversation>> {
        // Every saved message re-runs this query; the list is nearly always the same as before.
        return conversationDao.getAllConversations().map { entities ->
            entities.toConversationDomainList()
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    override suspend fun getConversation(conversationId: String): Conversation? {
        return conversationDao.getConversationById(conversationId)?.toDomain()
    }

    override fun observeConversation(conversationId: String): Flow<Conversation?> {
        return conversationDao.getConversationByIdFlow(conversationId).map { entity ->
            entity?.toDomain()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun createConversation(conversation: Conversation): String {
        conversationDao.insert(conversation.toEntity())
        return conversation.id
    }

    override suspend fun updateConversation(conversation: Conversation) {
        conversationDao.update(conversation.toEntity())
    }

    override suspend fun deleteConversation(conversationId: String) {
        // Collect image files first: messages (and branch conversations) are cascade
        // deleted via Room foreign keys, so the rows are gone once deleteById returns.
        val ids = mutableListOf(conversationId)
        collectBranchIds(conversationId, ids)
        val entities = messageDao.getMessagesForConversations(ids)
        conversationDao.deleteById(conversationId)
        deleteAttachmentFiles(entities)
    }

    private suspend fun collectBranchIds(parentId: String, into: MutableList<String>) {
        conversationDao.getBranchesForConversationOnce(parentId).forEach { branch ->
            if (branch.id !in into) {
                into.add(branch.id)
                collectBranchIds(branch.id, into)
            }
        }
    }

    private suspend fun deleteAttachmentFiles(entities: List<MessageEntity>) {
        val candidates = entities.flatMap { entity ->
            parseAttachments(entity.imageAttachments).orEmpty()
        }.mapNotNull { attachment ->
            AttachmentFiles.ownedPath(context, attachment.uri)
        }.toMutableSet()
        if (candidates.isEmpty()) return

        // Branches share image files rather than copying them. Check exact, normalized
        // references in the remaining messages before removing any backing file.
        for (metadata in messageDao.getAttachmentMetadata()) {
            // Unknown/corrupt metadata must never turn a cleanup into data loss.
            val attachments = parseAttachments(metadata) ?: return
            attachments.forEach { attachment ->
                candidates.remove(AttachmentFiles.ownedPath(context, attachment.uri))
            }
            if (candidates.isEmpty()) return
        }
        withContext(Dispatchers.IO) {
            candidates.forEach { AttachmentFiles.deleteIfOwned(context, it) }
        }
    }

    private fun parseAttachments(metadata: String?): List<AttachmentData>? {
        if (metadata == null) return emptyList()
        return runCatching { json.decodeFromString<List<AttachmentData>>(metadata) }.getOrNull()
    }

    override suspend fun deleteEphemeralConversations() {
        val ids = mutableListOf<String>()
        for (id in conversationDao.getEphemeralConversationIds()) {
            if (id !in ids) {
                ids.add(id)
                collectBranchIds(id, ids)
            }
        }
        if (ids.isEmpty()) return
        val entities = messageDao.getMessagesForConversations(ids)
        // Only the chats found above: this runs behind the first screen, where a new temporary
        // chat may already have been opened.
        ids.forEach { conversationDao.deleteById(it) }
        deleteAttachmentFiles(entities)
    }

    override fun observeArchivedConversations(): Flow<List<Conversation>> {
        return conversationDao.getArchivedConversations().map { entities ->
            entities.toConversationDomainList()
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    override suspend fun archiveConversation(conversationId: String, archiveTime: Long?) {
        val rootConversationId = resolveThreadRootId(conversationId) ?: return
        conversationDao.updateArchivedStateForTree(
            rootConversationId = rootConversationId,
            archived = true,
            archiveTime = archiveTime ?: System.currentTimeMillis()
        )
    }

    override suspend fun unarchiveConversation(conversationId: String) {
        val rootConversationId = resolveThreadRootId(conversationId) ?: return
        conversationDao.updateArchivedStateForTree(
            rootConversationId = rootConversationId,
            archived = false,
            archiveTime = null
        )
    }

    override suspend fun setConversationPinned(conversationId: String, pinned: Boolean) {
        conversationDao.updatePinned(conversationId, pinned)
    }

    override suspend fun setConversationMemoryOff(conversationId: String, off: Boolean) {
        conversationDao.updateMemoryDisabled(conversationId, off)
    }

    override suspend fun setConversationSummary(conversationId: String, summary: String) {
        conversationDao.updateSummary(conversationId, summary)
    }

    override suspend fun setConversationUnread(conversationId: String, unread: Boolean) {
        conversationDao.updateUnread(conversationId, unread)
    }

    override suspend fun updateConversationTitle(conversationId: String, title: String) {
        conversationDao.updateTitle(conversationId = conversationId, title = title)
    }

    override suspend fun updateConversationTitleAndIcon(
        conversationId: String,
        title: String,
        icon: String?
    ) {
        conversationDao.updateTitleAndIcon(
            conversationId = conversationId,
            title = title,
            icon = icon
        )
    }

    override suspend fun nameUntitledConversation(
        conversationId: String,
        title: String,
        icon: String?
    ): Boolean = title.isNotBlank() && conversationDao.updateTitleIfDefault(
        conversationId = conversationId,
        title = title,
        icon = icon,
        defaultTitles = listOf(Conversation.generateDefaultTitle(), Conversation.generateDefaultBranchTitle())
    ) > 0

    override suspend fun updateConversationTitleGenerationMetadata(
        conversationId: String,
        providerId: String?,
        modelName: String?,
        generatedAt: Long?
    ) {
        conversationDao.updateTitleGenerationMetadata(
            conversationId = conversationId,
            providerId = providerId,
            modelName = modelName,
            generatedAt = generatedAt
        )
    }

    override suspend fun updateConversationModel(conversationId: String, modelName: String) {
        conversationDao.updateModel(
            conversationId = conversationId,
            modelName = modelName,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun updateConversationProviderAndModel(
        conversationId: String,
        providerId: String,
        modelName: String
    ) {
        conversationDao.updateProviderAndModel(
            conversationId = conversationId,
            providerId = providerId,
            modelName = modelName,
            updatedAt = System.currentTimeMillis()
        )
    }

    // ========== Message Operations ==========

    override fun observeMessages(conversationId: String): Flow<List<Message>> {
        return messageDao.getMessagesForConversation(conversationId).map { entities ->
            entities.toMessageDomainList()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getMessages(conversationId: String): List<Message> {
        return messageDao.getMessagesForConversationOnce(conversationId).toMessageDomainList()
    }

    override suspend fun getMessage(messageId: String): Message? =
        messageDao.getMessageById(messageId)?.let { listOf(it).toMessageDomainList().first() }

    override suspend fun getMessageCount(conversationId: String): Int =
        messageDao.getMessageCount(conversationId)

    override fun observeStreamingConversationIds(): Flow<Set<String>> {
        return messageDao.observeStreamingConversationIds().map { ids -> ids.toSet() }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    override fun observeGeneratedImages(): Flow<List<GeneratedImage>> {
        return messageDao.observeGeneratedImageMessages().map { rows ->
            rows.flatMap { row ->
                val attachments = runCatching {
                    json.decodeFromString<List<AttachmentData>>(row.imageAttachments.orEmpty())
                }.getOrDefault(emptyList())

                attachments.map { attachment ->
                    GeneratedImage(
                        id = "${row.messageId}:${attachment.id}",
                        uri = attachment.uri,
                        mimeType = attachment.mimeType,
                        conversationId = row.conversationId,
                        messageId = row.messageId,
                        conversationTitle = row.conversationTitle,
                        conversationIcon = row.conversationIcon,
                        prompt = row.prompt,
                        modelName = row.modelName,
                        createdAt = row.createdAt
                    )
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun addMessage(message: Message): String {
        messageDao.insertWithConversationTimestamp(message.toEntity(), System.currentTimeMillis())
        if (message.role == MessageRole.USER) {
            ChatLabelLine.summaryFromQuestion(message.content)?.let {
                conversationDao.setSummaryIfMissing(message.conversationId, it)
            }
        }
        return message.id
    }

    override suspend fun updateMessage(message: Message) {
        messageDao.update(message.toEntity())
    }

    override suspend fun updateMessageContent(messageId: String, content: String) {
        messageDao.updateContent(messageId, content)
    }

    override suspend fun updateMessageContentWithThinking(
        messageId: String,
        content: String,
        thinkingContent: String?
    ) {
        messageDao.updateContentWithThinking(messageId, content, thinkingContent)
    }

    override suspend fun setMessageStreaming(messageId: String, isStreaming: Boolean) {
        messageDao.updateStreamingStatus(messageId, isStreaming)
    }

    override suspend fun clearInterruptedStreamingFlags() {
        messageDao.completeAllStreamingMessages()
    }

    override suspend fun updateMessageDurations(messageId: String, thinkingDurationMs: Long?, totalDurationMs: Long?) {
        messageDao.updateDurations(messageId, thinkingDurationMs, totalDurationMs)
    }

    override suspend fun updateGenerationMetrics(messageId: String, firstTokenLatencyMs: Long?, generatedTokenCount: Int?) {
        messageDao.updateGenerationMetrics(messageId, firstTokenLatencyMs, generatedTokenCount)
    }

    override suspend fun deleteMessage(messageId: String) {
        val entity = messageDao.getMessageById(messageId)
        messageDao.deleteById(messageId)
        entity?.let { deleteAttachmentFiles(listOf(it)) }
    }

    override suspend fun deleteLastMessage(conversationId: String) {
        // Delete the exact row we inspected, not a second LIMIT 1 selection that
        // could choose another message with the same timestamp.
        val entity = messageDao.getLastMessage(conversationId) ?: return
        messageDao.deleteById(entity.id)
        deleteAttachmentFiles(listOf(entity))
    }

    // ========== Export Operations ==========

    override suspend fun exportToJson(conversationId: String): String {
        val conversation = conversationDao.getConversationById(conversationId)?.toDomain()
            ?: return "{}"

        val messages = messageDao.getMessagesForConversationOnce(conversationId)
            .toMessageDomainList()
            .filter { it.role != MessageRole.SYSTEM } // Exclude system messages from export

        val exportData = ConversationExportJson(
            id = conversation.id,
            title = conversation.title,
            modelName = conversation.modelName,
            createdAt = conversation.createdAt,
            updatedAt = conversation.updatedAt,
            messages = messages.map { message ->
                MessageExportJson(
                    id = message.id,
                    role = message.role.name.lowercase(),
                    content = message.content,
                    createdAt = message.createdAt
                )
            }
        )

        return json.encodeToString(exportData)
    }

    override suspend fun exportToMarkdown(conversationId: String): String {
        val conversation = conversationDao.getConversationById(conversationId)?.toDomain()
            ?: return ""

        val messages = messageDao.getMessagesForConversationOnce(conversationId)
            .toMessageDomainList()
            .filter { it.role != MessageRole.SYSTEM } // Exclude system messages from export

        return buildString {
            // Header
            appendLine("# ${conversation.title}")
            appendLine()
            appendLine("**Model:** ${conversation.modelName}")
            appendLine("**Created:** ${formatTimestamp(conversation.createdAt)}")
            appendLine()
            appendLine("---")
            appendLine()

            // Messages
            messages.forEach { message ->
                when (message.role) {
                    MessageRole.USER -> {
                        appendLine("## 🧑 User")
                        appendLine()
                        appendLine(message.content)
                        appendLine()
                    }
                    MessageRole.ASSISTANT -> {
                        appendLine("## 🤖 Assistant")
                        appendLine()
                        appendLine(message.content)
                        appendLine()
                    }
                    MessageRole.SYSTEM -> {
                        // System messages excluded from export
                    }
                }
            }
        }
    }

    /**
     * Formats a timestamp to a human-readable date string.
     */
    private fun formatTimestamp(timestamp: Long): String {
        val date = java.util.Date(timestamp)
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
        return format.format(date)
    }

    // ========== Search Operations ==========

    override suspend fun searchConversations(query: SearchQuery): List<SearchResult> = withContext(Dispatchers.IO) {
        // SQLite only folds the case of ASCII letters; "école" must still find "École".
        val asciiOnly = query.text.all { it.code < 128 }
        val results = mutableListOf<SearchResult>()
        val processedConversationIds = mutableSetOf<String>()

        // Step 1: Search by title first (title-first approach)
        if (query.searchInTitles) {
            val titleMatches = if (asciiOnly) {
                conversationDao.searchConversationsByTitle(query.text, query.limit)
            } else {
                conversationDao.searchConversationsByTitleUnicode(query.text, query.limit)
            }

            for (entity in titleMatches) {
                val conversation = entity.toDomain()
                processedConversationIds.add(conversation.id)

                // Get matching messages for this conversation (for context)
                val matchingMessages = if (query.searchInContent) {
                    getMatchingMessagesForConversation(conversation.id, query.text)
                } else {
                    emptyList()
                }

                val matchType = if (matchingMessages.isNotEmpty()) MatchType.BOTH else MatchType.TITLE

                results.add(
                    SearchResult(
                        conversation = conversation,
                        matchType = matchType,
                        matchingMessages = matchingMessages,
                        matchedText = conversation.title
                    )
                )
            }
        }

        // Step 2: Search in message content for conversations not already matched by title
        if (query.searchInContent && results.size < query.limit) {
            // The full limit leaves enough even when every title match shows up here again.
            val contentMatches = if (asciiOnly) {
                messageDao.searchConversationIdsByContent(query.text, query.limit)
            } else {
                messageDao.searchConversationIdsByContentUnicode(query.text, query.limit)
            }

            for (conversationId in contentMatches) {
                if (results.size >= query.limit) break
                if (conversationId in processedConversationIds) continue

                val conversationEntity = conversationDao.getConversationById(conversationId) ?: continue
                val conversation = conversationEntity.toDomain()
                if (conversation.isEphemeral) continue

                val matchingMessages = getMatchingMessagesForConversation(conversationId, query.text)

                results.add(
                    SearchResult(
                        conversation = conversation,
                        matchType = MatchType.CONTENT,
                        matchingMessages = matchingMessages,
                        matchedText = matchingMessages.firstOrNull()?.contextSnippet ?: ""
                    )
                )
            }
        }

        results.take(query.limit)
    }

    /**
     * Gets matching messages for a conversation, excluding system messages.
     */
    private suspend fun getMatchingMessagesForConversation(
        conversationId: String,
        query: String
    ): List<MessageMatch> {
        return messageDao.searchNonSystemMessagesForConversation(conversationId, query, limit = 3)
            .toMessageDomainList()
            .map { message ->
                MessageMatch(
                    message = message,
                    contextSnippet = extractContextSnippet(message.content, query)
                )
            }
    }

    /**
     * Extracts a context snippet around the matched text.
     */
    private fun extractContextSnippet(content: String, query: String, contextLength: Int = 50): String {
        val index = content.indexOf(query, ignoreCase = true)
        if (index == -1) return content.take(100)

        val start = maxOf(0, index - contextLength)
        val end = minOf(content.length, index + query.length + contextLength)

        return buildString {
            if (start > 0) append("\u2026")
            append(content.substring(start, end))
            if (end < content.length) append("\u2026")
        }
    }

    // ========== Branch Operations ==========

    override fun observeRootConversations(): Flow<List<Conversation>> {
        return conversationDao.getRootConversations().map { entities ->
            entities.toConversationDomainList()
        }.flowOn(Dispatchers.IO)
    }

    override fun observeBranches(parentId: String): Flow<List<Conversation>> {
        return conversationDao.getBranchesForConversation(parentId).map { entities ->
            entities.toConversationDomainList()
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getBranches(parentId: String): List<Conversation> {
        return conversationDao.getBranchesForConversationOnce(parentId).toConversationDomainList()
    }

    override suspend fun getBranchCount(parentId: String): Int {
        return conversationDao.getBranchCount(parentId)
    }

    override suspend fun getConnectionCheckCandidateIds(maxUserMessages: Int, maxUserMessageChars: Int): List<String> {
        return conversationDao.getConnectionCheckCandidateIds(maxUserMessages, maxUserMessageChars)
    }

    override fun observeSearchableChatCount(): kotlinx.coroutines.flow.Flow<Int> =
        conversationDao.observeSearchableChatCount()

    override suspend fun searchPastChats(
        words: List<String>,
        excludeConversationId: String?,
        limit: Int
    ): List<com.materialchat.domain.model.PastChatExcerpt> = withContext(Dispatchers.IO) {
        val terms = words.map { it.lowercase().filter(Char::isLetterOrDigit) }.filter { it.length >= 2 }.distinct()
        if (terms.isEmpty()) return@withContext emptyList()
        val match = terms.joinToString(" OR ") { "$it*" }
        messageDao.searchPastMessages(match, excludeConversationId ?: "", limit).map { hit ->
            com.materialchat.domain.model.PastChatExcerpt(
                conversationId = hit.conversationId,
                title = hit.title,
                providerId = hit.providerId,
                role = runCatching { com.materialchat.domain.model.MessageRole.valueOf(hit.role) }
                    .getOrDefault(com.materialchat.domain.model.MessageRole.USER),
                createdAt = hit.createdAt,
                excerpt = hit.excerpt
            )
        }
    }

    override suspend fun getRecentChatDigests(
        excludeConversationId: String?,
        limit: Int,
        updatedAfter: Long,
        oldestFirst: Boolean
    ): List<com.materialchat.domain.model.ChatDigest> = withContext(Dispatchers.IO) {
        val exclude = excludeConversationId ?: ""
        val rows = if (oldestFirst) {
            conversationDao.getOldestChangedConversationsForContext(exclude, updatedAfter, limit)
        } else {
            conversationDao.getRecentConversationsForContext(exclude, updatedAfter, limit)
        }
        if (rows.isEmpty()) return@withContext emptyList()
        val messagesByConversation = rows.map { it.id }
            .chunked(500)
            .flatMap { messageDao.getUserMessageTexts(it) }
            .groupBy({ it.conversationId }, { it.content })
        rows.map { row ->
            com.materialchat.domain.model.ChatDigest(
                conversationId = row.id,
                title = row.title,
                updatedAt = row.lastUserMessageAt,
                userMessages = messagesByConversation[row.id].orEmpty(),
                providerId = row.providerId
            )
        }
    }

    override suspend fun updateMessageModelName(messageId: String, modelName: String) {
        messageDao.updateModelName(messageId, modelName)
    }

    override suspend fun updateMessageFusionMetadata(messageId: String, fusionMetadata: String?) {
        messageDao.updateFusionMetadata(messageId, fusionMetadata)
    }

    override suspend fun updateMessageWebSearchMetadata(messageId: String, metadata: String?) {
        messageDao.updateWebSearchMetadata(messageId, metadata)
    }

    override suspend fun updateMessageMemoryMetadata(messageId: String, metadata: String?) {
        messageDao.updateMemoryMetadata(messageId, metadata)
    }

    override suspend fun getRecentModelNames(): List<String> = messageDao.getRecentModelNames()

    private suspend fun resolveThreadRootId(conversationId: String): String? {
        val conversation = conversationDao.getConversationById(conversationId) ?: return null
        return conversation.parentId ?: conversation.id
    }
}

/**
 * JSON export data structure for a conversation.
 */
@Serializable
private data class ConversationExportJson(
    val id: String,
    val title: String,
    val modelName: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<MessageExportJson>
)

/**
 * JSON export data structure for a message.
 */
@Serializable
private data class MessageExportJson(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long
)
