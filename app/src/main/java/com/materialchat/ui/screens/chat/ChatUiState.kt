package com.materialchat.ui.screens.chat

import androidx.compose.runtime.Immutable
import com.materialchat.domain.model.AiModel
import com.materialchat.domain.model.ChatVs
import com.materialchat.domain.model.ChatVsResult
import com.materialchat.domain.model.Attachment
import com.materialchat.domain.model.Bookmark
import com.materialchat.domain.model.FusionConfig
import com.materialchat.domain.model.FusionResult
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.Persona
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.domain.model.StreamingState

/**
 * UI state for the Chat screen.
 *
 * This sealed interface represents all possible states of the chat interface.
 */
sealed interface ChatUiState {

    /**
     * Loading state while the conversation is being loaded.
     */
    data object Loading : ChatUiState

    /**
     * Success state with conversation data.
     *
     * @property conversationId The ID of the current conversation
     * @property conversationTitle The title of the conversation
     * @property conversationIcon The icon (emoji) of the conversation
     * @property providerName The name of the provider being used
     * @property modelName The name of the current model
     * @property messages The list of messages in the conversation
     * @property inputText The current text in the input field
     * @property pendingAttachments List of image attachments pending to be sent with the next message
     * @property streamingState The current state of streaming response
     * @property availableModels The list of available models from the provider
     * @property isLoadingModels Whether models are currently being loaded
 * @property showExportSheet Whether to show the export bottom sheet
 * @property isExporting Whether an export operation is in progress
 * @property hapticsEnabled Whether haptic feedback is enabled
 * @property reasoningEffort The reasoning effort setting for the next response
 */
    data class Success(
        val conversationId: String,
        val conversationTitle: String,
        val conversationIcon: String? = null,
        val isEphemeral: Boolean = false,
        val isMemoryOff: Boolean = false,
        val isArchived: Boolean = false,
        val providerName: String,
        val modelName: String,
        val messages: List<MessageUiItem>,
        val inputText: String = "",
        val pendingAttachments: List<Attachment> = emptyList(),
        val streamingState: StreamingState = StreamingState.Idle,
        val availableModels: List<AiModel> = emptyList(),
        /** Names of the models used last in any chat, newest first: the top of every model list. */
        val usedModels: List<String> = emptyList(),
        val isLoadingModels: Boolean = false,
        val showExportSheet: Boolean = false,
        val isExporting: Boolean = false,
        val hapticsEnabled: Boolean = true,
        val reasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
        val beautifulModelNamesEnabled: Boolean = true,
        val alwaysShowThinking: Boolean = false,
        val showRedoModelPicker: Boolean = false,
        val redoTargetMessageId: String? = null,
        val slideDirection: Int = 0,
        /**
         * After switching to another version of an answer that has more messages below it: the
         * message after that answer. The chat opens just above it instead of at its end.
         */
        val openAboveMessageId: String? = null,
        val persona: Persona? = null,
        val showAddBookmarkSheet: Boolean = false,
        val bookmarkTargetMessageId: String? = null,
        val savedBookmark: Bookmark? = null,
        val bookmarkedMessageIds: Set<String> = emptySet(),
        val fusionConfig: FusionConfig = FusionConfig(),
        val fusionResult: FusionResult? = null,
        val showFusionModelSelector: Boolean = false,
        val isFusionRunning: Boolean = false,
        val editingMessageId: String? = null,
        val editingText: String = "",
        val hasBranches: Boolean = false,
        val quotedMessage: Message? = null,
        val showTokenCounter: Boolean = false,
        val contextWindowUsage: ContextWindowUsage = ContextWindowUsage()
    ) : ChatUiState {
        /**
         * Whether a reply is arriving. The last message counts too: a reply goes on when the user
         * leaves the chat, and the screen that opens it again has no streaming state of its own.
         */
        val isStreaming: Boolean
            get() = streamingState is StreamingState.Starting ||
                    streamingState is StreamingState.Streaming ||
                    messages.lastOrNull()?.message?.isStreaming == true

        /**
         * Whether there are pending attachments to be sent.
         */
        val hasAttachments: Boolean
            get() = pendingAttachments.isNotEmpty()

        /**
         * Whether the send button should be enabled.
         * Can send if there's text OR attachments, and not currently streaming.
         */
        val canSend: Boolean
            get() = (inputText.isNotBlank() || hasAttachments) && !isStreaming
    }

    /**
     * Error state when something goes wrong loading the conversation.
     *
     * @property message The error message to display
     */
    data class Error(
        val message: String
    ) : ChatUiState
}

/**
 * UI representation of a message in the chat.
 *
 * @property message The domain message model
 * @property isLastAssistantMessage Whether this is the last message from the assistant
 * @property showActions Whether to show action buttons for this message
 * @property siblingInfo Sibling navigation info for redo-with-model branches
 */
/**
 * Compact generation-speed stats for the last assistant response.
 *
 * @param lastTps Tokens/second of the most recent completed response
 * @param lastTtftMs Time-to-first-token of that response, in ms
 * @param avgTps Session/conversation average tokens-per-second (null if <2 samples)
 * @param avgTtftMs Average TTFT in ms (null if <2 samples)
 */
@Immutable
data class GenerationStatLine(
    val lastTps: Double?,
    val lastTtftMs: Long?,
    val avgTps: Double?,
    val avgTtftMs: Long?
)

@Immutable
data class MessageUiItem(
    val message: Message,
    val isLastAssistantMessage: Boolean = false,
    val generationStats: GenerationStatLine? = null,
    val showActions: Boolean = false,
    val groupPosition: MessageGroupPosition = MessageGroupPosition.Single,
    val siblingInfo: SiblingInfo? = null,
    val showModelLabel: Boolean = false,
    val isErrored: Boolean = false,
    /** Two answers to choose from in place of this reply, which has no text of its own yet. */
    val vs: ChatVs? = null,
    /** How the vs ended that left this reply. */
    val vsResult: ChatVsResult? = null
)

/**
 * Whether an assistant reply is drawn as a failed one: the "Request failed" / class-line notice
 * inside the bubble, `Try again` below it, and no action row (W8 chat part 4).
 *
 * A reply with no content and no attachments once its stream has stopped is errored when it also
 * has no thinking (nothing arrived at all). A reply that holds only thinking is errored only
 * when it is the last assistant reply and the stream of this conversation has actually failed
 * ([StreamingState.Error] for that message, or an error that carries no message id): the same
 * shape is what a user Stop leaves behind after the first thinking token
 * (`ChatViewModel.cancelStreaming` keeps a placeholder whose thinking is not blank), and that
 * reply is cancelled, not failed, so it gets the action row with Regenerate instead of a
 * failure notice. Re-derived both when the message list arrives and when an Error lands, so
 * the order of the Room write and the error emission does not decide what the bubble shows.
 */
internal fun isErroredReply(
    message: Message,
    isLastAssistantMessage: Boolean,
    streamingState: StreamingState
): Boolean {
    if (message.role != MessageRole.ASSISTANT) return false
    if (message.isStreaming || message.content.isNotEmpty() || message.hasAttachments) return false
    if (message.thinkingContent.isNullOrBlank()) return true
    if (!isLastAssistantMessage) return false
    val error = streamingState as? StreamingState.Error ?: return false
    return error.messageId == null || error.messageId == message.id
}

/**
 * Indicates where a message sits within a consecutive group from the same sender.
 */
enum class MessageGroupPosition {
    Single,
    First,
    Middle,
    Last
}

/**
 * Events that can occur on the Chat screen.
 * These are one-time events that should be handled and consumed.
 */
sealed interface ChatEvent {
    /**
     * Navigate back to the conversations list.
     */
    data object NavigateBack : ChatEvent

    /**
     * Show a snackbar message.
     *
     * @property message The message to display
     * @property actionLabel Optional action button label
     * @property onAction Optional action to perform when button is clicked
     */
    data class ShowSnackbar(
        val message: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null
    ) : ChatEvent

    /**
     * Message copied to clipboard.
     */
    data object MessageCopied : ChatEvent

    /**
     * Model successfully changed.
     *
     * @property modelName The new model name
     */
    data class ModelChanged(val modelName: String) : ChatEvent

    /**
     * Show export options for the conversation.
     */
    data object ShowExportOptions : ChatEvent

    /**
     * Hide export options bottom sheet.
     */
    data object HideExportOptions : ChatEvent

    /**
     * Share exported content via system share sheet.
     *
     * @property content The exported content string
     * @property filename The suggested filename for the export
     * @property mimeType The MIME type of the content
     */
    data class ShareContent(
        val content: String,
        val filename: String,
        val mimeType: String
    ) : ChatEvent

    /**
     * Scroll to the bottom of the message list.
     */
    data object ScrollToBottom : ChatEvent

    /**
     * Navigate to a branched conversation.
     *
     * @property conversationId The ID of the new branched conversation
     * @property autoSend Whether to auto-send/regenerate in the new conversation
     */
    data class NavigateToBranch(
        val conversationId: String,
        val autoSend: Boolean = false,
        val overrideModel: String? = null
    ) : ChatEvent
}

/**
 * Sibling navigation info for redo-with-model branches.
 *
 * @property currentIndex The 0-based index of the current conversation among siblings
 * @property totalCount The total number of siblings (including the original)
 * @property siblings The list of sibling entries with conversation IDs and model names
 */
data class SiblingInfo(
    val currentIndex: Int,
    val totalCount: Int,
    val siblings: List<SiblingEntry>
)

/**
 * A single entry in the sibling list.
 *
 * @property conversationId The conversation ID of this sibling
 * @property modelName The model name used for this sibling
 */
data class SiblingEntry(
    val conversationId: String,
    val modelName: String
)
