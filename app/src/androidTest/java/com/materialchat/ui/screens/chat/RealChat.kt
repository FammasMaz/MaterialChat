package com.materialchat.ui.screens.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.materialchat.data.local.database.MaterialChatDatabase
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.local.preferences.EncryptedPreferences
import com.materialchat.data.repository.ArenaRepositoryImpl
import com.materialchat.data.repository.BookmarkRepositoryImpl
import com.materialchat.data.repository.MemoryRepositoryImpl
import com.materialchat.data.repository.PersonaRepositoryImpl
import com.materialchat.domain.repository.ChatRepository
import com.materialchat.domain.repository.ConversationRepository
import com.materialchat.domain.repository.LocalModelRepository
import com.materialchat.domain.repository.ProviderRepository
import com.materialchat.domain.repository.WebSearchRepository
import com.materialchat.domain.usecase.AutoArchiveConnectionChecksUseCase
import com.materialchat.domain.usecase.BranchConversationUseCase
import com.materialchat.domain.usecase.ChatHistoryMemoryUseCase
import com.materialchat.domain.usecase.ChatVsManager
import com.materialchat.domain.usecase.ExportConversationUseCase
import com.materialchat.domain.usecase.ExtractMemoriesUseCase
import com.materialchat.domain.usecase.GenerateConversationTitleUseCase
import com.materialchat.domain.usecase.GetConversationsUseCase
import com.materialchat.domain.usecase.GetRecentModelsUseCase
import com.materialchat.domain.usecase.ManageBookmarksUseCase
import com.materialchat.domain.usecase.ManagePersonasUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import com.materialchat.domain.usecase.RecallMemoriesUseCase
import com.materialchat.domain.usecase.RedoWithModelUseCase
import com.materialchat.domain.usecase.RegenerateResponseUseCase
import com.materialchat.domain.usecase.RunArenaBattleUseCase
import com.materialchat.domain.usecase.RunFusionUseCase
import com.materialchat.domain.usecase.SendMessageUseCase
import com.materialchat.domain.usecase.VoteArenaBattleUseCase
import com.materialchat.notifications.AppNotificationManager
import com.materialchat.ui.navigation.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json

/**
 * The chat's real ViewModel and use cases on a test database; only what goes over the network is
 * handed in. One of these is one run of the app: another one on the same database is the next.
 */
internal class RealChat(
    private val context: Context,
    private val database: MaterialChatDatabase,
    private val conversations: ConversationRepository,
    private val providers: ProviderRepository,
    private val chat: ChatRepository,
    private val localModels: LocalModelRepository,
    private val search: WebSearchRepository,
    private val preferences: AppPreferences,
    private val encryptedPreferences: EncryptedPreferences,
    private val applicationScope: CoroutineScope
) {
    private val personas = PersonaRepositoryImpl(database.personaDao())
    private val memory = MemoryRepositoryImpl(database.memoryDao(), Dispatchers.IO)
    private val branches = BranchConversationUseCase(conversations)
    private val redo = RedoWithModelUseCase(conversations, branches)
    private val title = GenerateConversationTitleUseCase(chat, conversations, providers, localModels, preferences)
    private val recall = RecallMemoriesUseCase(memory)
    private val extract = ExtractMemoriesUseCase(chat, memory, localModels, providers, preferences, Json)
    private val autoArchive = AutoArchiveConnectionChecksUseCase(conversations, preferences)
    private val chatHistory = ChatHistoryMemoryUseCase(conversations, memory, chat, providers, preferences)
    val arena = ArenaRepositoryImpl(database.arenaDao())
    private val vs = ChatVsManager(
        conversationRepository = conversations,
        providerRepository = providers,
        personaRepository = personas,
        webSearchRepository = search,
        chatRepository = chat,
        localModelRepository = localModels,
        arenaRepository = arena,
        appPreferences = preferences,
        runBattle = RunArenaBattleUseCase(chat, providers, arena),
        voteBattle = VoteArenaBattleUseCase(arena),
        redoWithModel = redo,
        recallMemories = recall,
        extractMemories = extract,
        chatHistoryMemory = chatHistory,
        generateTitle = title,
        autoArchiveConnectionChecks = autoArchive,
        applicationScope = applicationScope,
        context = context
    )

    fun viewModel(conversationId: String) = ChatViewModel(
        savedStateHandle = SavedStateHandle(mapOf(Screen.Chat.ARG_CONVERSATION_ID to conversationId)),
        getConversationsUseCase = GetConversationsUseCase(conversations),
        sendMessageUseCase = SendMessageUseCase(
            chatRepository = chat,
            conversationRepository = conversations,
            providerRepository = providers,
            personaRepository = personas,
            webSearchRepository = search,
            localModelRepository = localModels,
            appPreferences = preferences,
            generateConversationTitleUseCase = title,
            recallMemoriesUseCase = recall,
            extractMemoriesUseCase = extract,
            autoArchiveConnectionChecks = autoArchive,
            chatHistoryMemory = chatHistory,
            applicationScope = applicationScope,
            context = context
        ),
        regenerateResponseUseCase = RegenerateResponseUseCase(
            chat, conversations, providers, personas, search, preferences, title, applicationScope, context
        ),
        exportConversationUseCase = ExportConversationUseCase(conversations),
        conversationRepository = conversations,
        branchConversationUseCase = branches,
        redoWithModelUseCase = redo,
        manageBookmarksUseCase = ManageBookmarksUseCase(BookmarkRepositoryImpl(database.bookmarkDao())),
        runFusionUseCase = RunFusionUseCase(chat, providers, conversations, preferences),
        chatVs = vs,
        getRecentModels = GetRecentModelsUseCase(conversations),
        manageProvidersUseCase = ManageProvidersUseCase(providers, chat),
        managePersonasUseCase = ManagePersonasUseCase(personas),
        appPreferences = preferences,
        encryptedPreferences = encryptedPreferences,
        appNotificationManager = AppNotificationManager(context, preferences),
        ioDispatcher = Dispatchers.IO,
        applicationScope = applicationScope,
        appContext = context
    )
}
