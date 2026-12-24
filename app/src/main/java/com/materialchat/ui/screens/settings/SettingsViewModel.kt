package com.materialchat.ui.screens.settings

import android.app.Activity
import com.materialchat.ui.theme.CopyRules
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialchat.assistant.service.AssistantBindingDetector
import com.materialchat.assistant.service.AssistantRebinder
import com.materialchat.assistant.service.RebindResult
import com.materialchat.assistant.service.AssistantBindingStatus
import com.materialchat.data.auth.NativeAuthCredential
import com.materialchat.data.auth.NativeAuthManager
import com.materialchat.data.backup.BackupExport
import com.materialchat.data.backup.BackupPreview
import com.materialchat.data.backup.BackupRepository
import com.materialchat.data.backup.BackupRestoreResult
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.local.preferences.EncryptedPreferences
import com.materialchat.data.monetization.MonetizationManager
import com.materialchat.data.monetization.PremiumState
import com.materialchat.data.repository.UpdateManager
import com.materialchat.domain.model.AppUpdate
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import com.materialchat.domain.usecase.GetRecentModelsUseCase
import com.materialchat.domain.usecase.ManageProvidersUseCase
import com.materialchat.domain.util.recentlyUsedFirst
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * ViewModel for the Settings screen.
 *
 * Manages provider configuration, theme settings, and system prompt.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val manageProvidersUseCase: ManageProvidersUseCase,
    private val getRecentModels: GetRecentModelsUseCase,
    private val appPreferences: AppPreferences,
    private val encryptedPreferences: EncryptedPreferences,
    private val updateManager: UpdateManager,
    private val nativeAuthManager: NativeAuthManager,
    private val monetizationManager: MonetizationManager,
    private val backupRepository: BackupRepository,
    private val assistantBindingDetector: AssistantBindingDetector,
    private val assistantRebinder: AssistantRebinder,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow<SettingsUiState>(SettingsUiState.Loading)
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SettingsEvent>()
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    private val _formState = MutableStateFlow(ProviderFormState())
    val formState: StateFlow<ProviderFormState> = _formState.asStateFlow()

    private val _titleModelPickerState = MutableStateFlow(TitleModelPickerState())
    val titleModelPickerState: StateFlow<TitleModelPickerState> = _titleModelPickerState.asStateFlow()

    /**
     * Whether Android is actually routing assistant invocations to MaterialChat.
     * Kept out of [SettingsUiState] because it is device state, not a stored
     * preference, and it changes when the user leaves and returns to the app.
     */
    private val _assistantBinding = MutableStateFlow(AssistantBindingStatus.NotSelected)
    val assistantBinding: StateFlow<AssistantBindingStatus> = _assistantBinding.asStateFlow()
    private var bindingRefreshJob: Job? = null

    init {
        observeSettings()
        observeMonetizationEvents()
        refreshAssistantBinding()
    }

    /**
     * Re-reads the assistant binding. An app update can silently drop Android's
     * binding to the assistant service, so this is re-checked whenever the user
     * returns to Settings rather than only once per process.
     *
     * The platform binds the assistant service when the user unlocks, so the very
     * first sample after boot can legitimately be inactive. Requiring two
     * consecutive failures keeps that transient state from showing a false
     * "reconnect" prompt.
     */
    fun refreshAssistantBinding() {
        bindingRefreshJob?.cancel()
        bindingRefreshJob = viewModelScope.launch {
            val first = runCatching { assistantBindingDetector.currentStatus() }
                .getOrDefault(AssistantBindingStatus.NotSelected)
            if (first != AssistantBindingStatus.NeedsReconnect) {
                _assistantBinding.value = first
                return@launch
            }
            delay(BINDING_RECONFIRM_DELAY_MS)
            val second = runCatching { assistantBindingDetector.currentStatus() }
                .getOrDefault(AssistantBindingStatus.NotSelected)
            _assistantBinding.value = if (second == AssistantBindingStatus.NeedsReconnect) {
                AssistantBindingStatus.NeedsReconnect
            } else {
                second
            }
        }
    }

    /** Repairs the binding silently; only falls back to the system picker if that fails. */
    fun reconnectAssistant() {
        viewModelScope.launch {
            val repaired = runCatching { assistantRebinder.rebindIfNeeded(graceMillis = 0L) }
                .getOrDefault(RebindResult.StillDisconnected)
            if (repaired == RebindResult.Reconnected || repaired == RebindResult.AlreadyConnected) {
                refreshAssistantBinding()
                _events.emit(
                    SettingsEvent.ShowSnackbar(message = "Assistant reconnected")
                )
                return@launch
            }
            runCatching {
                val intent = assistantBindingDetector.reconnectIntent()
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }.onFailure {
                _events.emit(
                    SettingsEvent.ShowSnackbar(
                        message = CopyRules.failureLine("open assistant settings")
                    )
                )
            }
        }
    }

    /**
     * Loads available models across all configured providers for the title-gen
     * model picker in Settings. Fetches each provider in parallel and merges
     * the results. On error, the picker UI can fall back to a free-text entry.
     */
    fun loadTitleGenerationModels(force: Boolean = false) {
        val current = _titleModelPickerState.value
        if (current.isLoading) return
        if (!force && current.hasLoaded && current.modelsByProvider.isNotEmpty()) return

        val state = _uiState.value
        if (state !is SettingsUiState.Success) return
        val providers = state.providers.map { it.provider }

        _titleModelPickerState.value = current.copy(
            isLoading = true,
            error = null
        )

        viewModelScope.launch {
            val usedModels = getRecentModels()
            val results = mutableMapOf<String, List<com.materialchat.domain.model.AiModel>>()
            val failures = mutableListOf<String>()
            for (provider in providers) {
                val res = try {
                    manageProvidersUseCase.fetchModels(provider.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                res.onSuccess { models ->
                    if (models.isNotEmpty()) {
                        results[provider.id] = models.sortedBy { it.name }.recentlyUsedFirst(usedModels) { it.id }
                    }
                }.onFailure { err ->
                    failures += provider.name
                }
            }

            _titleModelPickerState.value = _titleModelPickerState.value.copy(
                isLoading = false,
                hasLoaded = true,
                modelsByProvider = results,
                error = if (results.isEmpty() && failures.isNotEmpty()) {
                    CopyRules.failureLine("fetch models from ${failures.joinToString(", ")}")
                } else null
            )
        }
    }

    /**
     * Observes settings data and updates the UI state.
     */
    private fun observeSettings() {
        viewModelScope.launch {
            combine(
            combine(
                combine(
                    manageProvidersUseCase.observeProviders(),
                    appPreferences.systemPrompt,
                    appPreferences.themeMode,
                    combine(
                        appPreferences.dynamicColorEnabled,
                        appPreferences.themePalette,
                        appPreferences.chatBubbleStyle,
                        appPreferences.controlShapeStyle,
                        combine(
                            appPreferences.pitchBlackDark,
                            appPreferences.neuralExpressive,
                            appPreferences.plainReplies,
                            appPreferences.chatSummaries,
                            appPreferences.glassControls
                        ) { pitchBlackDark, neuralExpressive, plainReplies, chatSummaries, glassControls ->
                            SurfaceFlags(pitchBlackDark, neuralExpressive, plainReplies, chatSummaries, glassControls)
                        }
                    ) { dynamicColorEnabled, themePalette, chatBubbleStyle, controlShapeStyle, surfaceFlags ->
                        AppearancePrefs(
                            dynamicColorEnabled,
                            themePalette,
                            chatBubbleStyle,
                            controlShapeStyle,
                            surfaceFlags.pitchBlackDark,
                            surfaceFlags.neuralExpressive,
                            surfaceFlags.plainReplies,
                            surfaceFlags.chatSummaries,
                            surfaceFlags.glassControls
                        )
                    },
                    combine(
                        combine(
                            appPreferences.hapticsEnabled,
                            appPreferences.notificationsEnabled
                        ) { haptics, notifications ->
                            haptics to notifications
                        },
                        appPreferences.aiGeneratedTitlesEnabled,
                        appPreferences.titleGenerationModel,
                        appPreferences.autoCheckUpdates,
                        combine(
                            combine(
                                updateManager.updateState,
                                appPreferences.rememberLastModel,
                                appPreferences.assistantEnabled,
                                appPreferences.showTokenCounter
                            ) { updateState, rememberLastModel, assistantEnabled, showTokenCounter ->
                                AssistantCore(updateState, rememberLastModel, assistantEnabled, showTokenCounter)
                            },
                            appPreferences.assistantVoiceEnabled,
                            appPreferences.assistantTtsEnabled,
                            appPreferences.beautifulModelNamesEnabled,
                            appPreferences.alwaysShowThinking
                        ) { assistantCore, assistantVoice, assistantTts, beautifulModelNames, alwaysShowThinking ->
                            AssistantSettings(
                                updateState = assistantCore.updateState,
                                rememberLastModel = assistantCore.rememberLastModel,
                                assistantEnabled = assistantCore.assistantEnabled,
                                assistantVoiceEnabled = assistantVoice,
                                assistantTtsEnabled = assistantTts,
                                beautifulModelNamesEnabled = beautifulModelNames,
                                alwaysShowThinking = alwaysShowThinking,
                                showTokenCounter = assistantCore.showTokenCounter
                            )
                        }
                    ) { hapticsWithNotifications, aiTitles, titleModel, autoCheck, assistantSettings ->
                        SettingsToggles(
                            haptics = hapticsWithNotifications.first,
                            notifications = hapticsWithNotifications.second,
                            aiTitles = aiTitles,
                            titleModel = titleModel,
                            autoCheck = autoCheck,
                            assistantSettings = assistantSettings
                        )
                    }
                ) { providers, systemPrompt, themeMode, appearancePrefs, toggles ->
                    SettingsData(
                        providers = providers,
                        systemPrompt = systemPrompt,
                        themeMode = themeMode,
                        dynamicColorEnabled = appearancePrefs.dynamicColorEnabled,
                        themePalette = appearancePrefs.themePalette,
                        chatBubbleStyle = appearancePrefs.chatBubbleStyle,
                        controlShapeStyle = appearancePrefs.controlShapeStyle,
                        pitchBlackDark = appearancePrefs.pitchBlackDark,
                        neuralExpressive = appearancePrefs.neuralExpressive,
                        plainReplies = appearancePrefs.plainReplies,
                        chatSummaries = appearancePrefs.chatSummaries,
                        glassControls = appearancePrefs.glassControls,
                        hapticsEnabled = toggles.haptics,
                        notificationsEnabled = toggles.notifications,
                        aiGeneratedTitlesEnabled = toggles.aiTitles,
                        titleGenerationModel = toggles.titleModel,
                        autoCheckUpdates = toggles.autoCheck,
                        updateState = toggles.assistantSettings.updateState,
                        rememberLastModel = toggles.assistantSettings.rememberLastModel,
                        assistantEnabled = toggles.assistantSettings.assistantEnabled,
                        assistantVoiceEnabled = toggles.assistantSettings.assistantVoiceEnabled,
                        assistantTtsEnabled = toggles.assistantSettings.assistantTtsEnabled,
                        beautifulModelNamesEnabled = toggles.assistantSettings.beautifulModelNamesEnabled,
                        alwaysShowThinking = toggles.assistantSettings.alwaysShowThinking,
                        showTokenCounter = toggles.assistantSettings.showTokenCounter,
                        fontSizeScale = AppPreferences.DEFAULT_FONT_SIZE_SCALE_VALUE
                    )
                },
                appPreferences.fontSizeScale,
                appPreferences.defaultImageGenerationModel,
                appPreferences.defaultImageOutputFormat,
                combine(
                    appPreferences.preferOnDeviceTitleModel,
                    appPreferences.autoArchiveConnectionChecks,
                    appPreferences.referenceSavedMemories,
                    appPreferences.referenceChatHistory
                ) { preferOnDevice, autoArchive, savedMemories, chatHistory ->
                    MemoryToggles(preferOnDevice, autoArchive, savedMemories, chatHistory)
                }
            ) { data, fontSizeScale, imageModel, imageFormat, onDeviceAndArchive ->
                data.copy(
                    fontSizeScale = fontSizeScale,
                    defaultImageGenerationModel = imageModel,
                    defaultImageOutputFormat = imageFormat,
                    preferOnDeviceTitleModel = onDeviceAndArchive.preferOnDevice,
                    autoArchiveConnectionChecks = onDeviceAndArchive.autoArchive,
                    referenceSavedMemories = onDeviceAndArchive.referenceSavedMemories,
                    referenceChatHistory = onDeviceAndArchive.referenceChatHistory
                )
            },
                combine(
                    combine(
                        appPreferences.webSearchEnabled,
                        appPreferences.webSearchProvider,
                        appPreferences.searxngBaseUrl,
                        appPreferences.webSearchMaxResults
                    ) { enabled, provider, url, maxResults ->
                        WebSearchPrefs(enabled, provider, url, maxResults)
                    },
                    monetizationManager.premiumState
                ) { webSearch, premiumState ->
                    MonetizationPrefs(webSearch, premiumState)
                }
            ) { data, monetization ->
                data.copy(
                    webSearchEnabled = monetization.webSearch.enabled,
                    webSearchProvider = monetization.webSearch.provider,
                    searxngBaseUrl = monetization.webSearch.url,
                    webSearchMaxResults = monetization.webSearch.maxResults,
                    premiumState = monetization.premiumState
                )
            }
                .distinctUntilChanged()
                .catch { e ->
                    _uiState.value = SettingsUiState.Error(
                        message = CopyRules.failureLine("load settings")
                    )
                }
                .collect { data ->
                    // Fresh API key status / encrypted key check / package version
                    // touch encrypted storage and PackageManager; run them off the
                    // main thread so preference emissions don't block the UI.
                    val (apiKeyStatusMap, exaApiKeyConfigured, appVersion) = withContext(Dispatchers.IO) {
                        Triple(
                            data.providers.associate { provider ->
                                provider.id to manageProvidersUseCase.hasApiKey(provider.id)
                            },
                            encryptedPreferences.getApiKey("web_search_exa") != null,
                            updateManager.getCurrentVersion()
                        )
                    }

                    val currentState = _uiState.value
                    val providerUiItems = data.providers.map { provider ->
                        ProviderUiItem(
                            provider = provider,
                            hasApiKey = apiKeyStatusMap[provider.id] ?: false
                        )
                    }

                    _uiState.value = SettingsUiState.Success(
                        providers = providerUiItems,
                        systemPrompt = data.systemPrompt,
                        themeMode = data.themeMode,
                        themePalette = data.themePalette,
                        chatBubbleStyle = data.chatBubbleStyle,
                        controlShapeStyle = data.controlShapeStyle,
                        pitchBlackDark = data.pitchBlackDark,
                        neuralExpressive = data.neuralExpressive,
                        plainReplies = data.plainReplies,
                        chatSummaries = data.chatSummaries,
                        glassControls = data.glassControls,
                        dynamicColorEnabled = data.dynamicColorEnabled,
                        isDynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                        hapticsEnabled = data.hapticsEnabled,
                        notificationsEnabled = data.notificationsEnabled,
                        aiGeneratedTitlesEnabled = data.aiGeneratedTitlesEnabled,
                        preferOnDeviceTitleModel = data.preferOnDeviceTitleModel,
                        titleGenerationModel = data.titleGenerationModel,
                        defaultImageGenerationModel = data.defaultImageGenerationModel,
                        defaultImageOutputFormat = data.defaultImageOutputFormat,
                        rememberLastModelEnabled = data.rememberLastModel,
                        assistantEnabled = data.assistantEnabled,
                        assistantVoiceEnabled = data.assistantVoiceEnabled,
                        assistantTtsEnabled = data.assistantTtsEnabled,
                        beautifulModelNamesEnabled = data.beautifulModelNamesEnabled,
                        alwaysShowThinking = data.alwaysShowThinking,
                        fontSizeScale = data.fontSizeScale,
                        showTokenCounter = data.showTokenCounter,
                        autoArchiveConnectionChecks = data.autoArchiveConnectionChecks,
                        referenceSavedMemories = data.referenceSavedMemories,
                        referenceChatHistory = data.referenceChatHistory,
                        appVersion = appVersion,
                        autoCheckUpdates = data.autoCheckUpdates,
                        updateState = data.updateState,
                        webSearchEnabled = data.webSearchEnabled,
                        webSearchProvider = data.webSearchProvider,
                        exaApiKeyConfigured = exaApiKeyConfigured,
                        searxngBaseUrl = data.searxngBaseUrl,
                        webSearchMaxResults = data.webSearchMaxResults,
                        premiumState = data.premiumState,
                        showAddProviderSheet = if (currentState is SettingsUiState.Success) {
                            currentState.showAddProviderSheet
                        } else false,
                        editingProvider = if (currentState is SettingsUiState.Success) {
                            currentState.editingProvider
                        } else null,
                        showDeleteConfirmation = if (currentState is SettingsUiState.Success) {
                            currentState.showDeleteConfirmation
                        } else null,
                        isSaving = if (currentState is SettingsUiState.Success) {
                            currentState.isSaving
                        } else false
                    )
                }
        }
    }

    private fun observeMonetizationEvents() {
        viewModelScope.launch {
            monetizationManager.events.collect { message ->
                _events.emit(SettingsEvent.ShowSnackbar(message))
            }
        }
    }

    /**
     * Navigates back to the previous screen.
     */
    fun navigateBack() {
        viewModelScope.launch {
            _events.emit(SettingsEvent.NavigateBack)
        }
    }

    // ========== Monetization ==========

    fun purchaseRemoveAds(activity: Activity) {
        monetizationManager.launchRemoveAdsPurchase(activity)
    }

    fun watchRewardedAd(activity: Activity) {
        monetizationManager.showRewardedAd(activity)
    }

    fun restorePurchases() {
        monetizationManager.refreshPurchases()
        viewModelScope.launch {
            _events.emit(SettingsEvent.ShowSnackbar("Checking purchases…"))
        }
    }

    // ========== Encrypted Backup ==========

    suspend fun createEncryptedBackup(passphrase: String): Result<BackupExport> {
        return runCatching { backupRepository.createEncryptedBackup(passphrase) }
    }

    suspend fun previewEncryptedBackup(
        backupBytes: ByteArray,
        passphrase: String
    ): Result<BackupPreview> {
        return runCatching { backupRepository.previewEncryptedBackup(backupBytes, passphrase) }
    }

    suspend fun restoreEncryptedBackup(
        backupBytes: ByteArray,
        passphrase: String
    ): Result<BackupRestoreResult> {
        return runCatching { backupRepository.restoreEncryptedBackup(backupBytes, passphrase) }
    }

    // ========== Provider Management ==========

    /**
     * Shows the add provider bottom sheet.
     */
    fun showAddProviderSheet() {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _formState.value = ProviderFormState()
            _uiState.value = currentState.copy(
                showAddProviderSheet = true,
                editingProvider = null
            )
        }
    }

    /**
     * Hides the add/edit provider bottom sheet.
     */
    fun hideProviderSheet() {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(
                showAddProviderSheet = false,
                editingProvider = null
            )
            _formState.value = ProviderFormState()
        }
    }

    /**
     * Shows the edit provider bottom sheet for an existing provider.
     */
    fun editProvider(provider: Provider) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            // Get fresh API key status from the provider list
            val hasExistingKey = currentState.providers
                .find { it.provider.id == provider.id }?.hasApiKey ?: false
            _formState.value = ProviderFormState(
                name = provider.name,
                type = provider.type,
                baseUrl = provider.baseUrl,
                defaultModel = provider.defaultModel,
                apiKey = "", // Don't show existing API key
                hasExistingKey = hasExistingKey
            )
            _uiState.value = currentState.copy(
                showAddProviderSheet = true,
                editingProvider = provider
            )
        }
    }

    /**
     * Updates a form field value.
     */
    fun updateFormField(
        name: String? = null,
        type: ProviderType? = null,
        baseUrl: String? = null,
        defaultModel: String? = null,
        apiKey: String? = null
    ) {
        val current = _formState.value
        val selectedType = type ?: current.type
        val shouldResetModels = type != null || baseUrl != null || apiKey != null
        val availableModels = if (shouldResetModels) emptyList() else current.availableModels
        val isFetchingModels = if (shouldResetModels) false else current.isFetchingModels
        val modelsError = if (shouldResetModels) null else current.modelsError
        val defaultConfig = defaultConfigFor(selectedType)
        val previousDefaultName = defaultNameFor(current.type)
        val selectedDefaultName = defaultNameFor(selectedType)
        val resolvedName = name ?: if (type != null &&
            (current.name.isBlank() || current.name == previousDefaultName)
        ) {
            selectedDefaultName
        } else {
            current.name
        }

        _formState.value = current.copy(
            name = resolvedName,
            type = selectedType,
            baseUrl = baseUrl ?: if (type != null) defaultConfig.first else current.baseUrl,
            defaultModel = defaultModel ?: if (type != null) defaultConfig.second else current.defaultModel,
            apiKey = apiKey ?: if (type != null) "" else current.apiKey,
            // Clear errors when user edits fields
            nameError = if (name != null || type != null) null else current.nameError,
            baseUrlError = if (baseUrl != null) null else current.baseUrlError,
            defaultModelError = if (defaultModel != null) null else current.defaultModelError,
            apiKeyError = if (apiKey != null) null else current.apiKeyError,
            availableModels = availableModels,
            isFetchingModels = isFetchingModels,
            modelsError = modelsError,
            authStatus = if (type != null || apiKey != null) null else current.authStatus
        )
    }

    fun authenticateNativeProvider() {
        val current = _formState.value
        if (!current.type.isNativeAuth || current.isAuthenticating) return

        _formState.value = current.copy(
            isAuthenticating = true,
            authStatus = "Starting ${current.type.displayName} sign-in…",
            apiKeyError = null
        )

        viewModelScope.launch {
            try {
                val credential = nativeAuthManager.authenticate(current.type) { status ->
                    _formState.value = _formState.value.copy(authStatus = status)
                }
                val encodedCredential = NativeAuthCredential.encode(credential)
                val autoSaved = saveAuthenticatedNativeProvider(
                    form = current,
                    credentialJson = encodedCredential
                )
                if (!autoSaved) {
                    _formState.value = _formState.value.copy(
                        name = _formState.value.name.ifBlank { defaultNameFor(current.type) },
                        apiKey = encodedCredential,
                        hasExistingKey = true,
                        isAuthenticating = false,
                        authStatus = "Signed in${credential.email?.let { " as $it" } ?: ""}. Tap Save to finish."
                    )
                }
                _events.emit(SettingsEvent.ShowSnackbar("${current.type.displayName} sign-in complete"))
            } catch (e: Exception) {
                _formState.value = _formState.value.copy(
                    isAuthenticating = false,
                    authStatus = CopyRules.failureLine("sign in"),
                    apiKeyError = CopyRules.failureLine("sign in")
                )
                _events.emit(SettingsEvent.ShowSnackbar(CopyRules.failureLine("sign in")))
            }
        }
    }

    private suspend fun saveAuthenticatedNativeProvider(
        form: ProviderFormState,
        credentialJson: String
    ): Boolean {
        val currentState = _uiState.value as? SettingsUiState.Success ?: return false
        val defaults = defaultConfigFor(form.type)
        val providerName = form.name.ifBlank { defaultNameFor(form.type) }
        val baseUrl = form.baseUrl.ifBlank { defaults.first }
        val defaultModel = form.defaultModel.ifBlank { defaults.second }

        return try {
            val editingProvider = currentState.editingProvider
            if (editingProvider != null) {
                manageProvidersUseCase.updateProvider(
                    providerId = editingProvider.id,
                    name = providerName,
                    baseUrl = baseUrl,
                    defaultModel = defaultModel,
                    apiKey = credentialJson
                )
                manageProvidersUseCase.setActiveProvider(editingProvider.id)
            } else {
                manageProvidersUseCase.addOrUpdateNativeProvider(
                    type = form.type,
                    name = providerName,
                    baseUrl = baseUrl,
                    defaultModel = defaultModel,
                    credentialJson = credentialJson,
                    setAsActive = true
                )
            }
            hideProviderSheet()
            _events.emit(SettingsEvent.ProviderSaved(providerName, editingProvider == null))
            true
        } catch (e: Exception) {
            _formState.value = _formState.value.copy(
                name = providerName,
                baseUrl = baseUrl,
                defaultModel = defaultModel,
                apiKey = credentialJson,
                hasExistingKey = true,
                isAuthenticating = false,
                authStatus = "Signed in, but could not save the provider. Tap Save to try again."
            )
            false
        }
    }

    fun fetchProviderModels() {
        val currentState = _uiState.value
        if (currentState !is SettingsUiState.Success) return

        val currentFormState = _formState.value
        if (currentFormState.baseUrl.isBlank()) {
            viewModelScope.launch {
                _events.emit(SettingsEvent.ShowSnackbar("Base URL is required to fetch models"))
            }
            return
        }

        if (currentFormState.type.requiresStoredCredential) {
            val hasExistingKey = currentState.editingProvider?.let { provider ->
                currentState.providers.find { it.provider.id == provider.id }?.hasApiKey
            } ?: false
            val hasCredential = currentFormState.apiKey.isNotBlank() ||
                hasExistingKey ||
                currentFormState.type == ProviderType.CODEX_NATIVE ||
                currentFormState.type == ProviderType.ANTIGRAVITY_NATIVE
            if (!hasCredential) {
                viewModelScope.launch {
                    _events.emit(SettingsEvent.ShowSnackbar("API key or sign-in is required to fetch models"))
                }
                return
            }
        }

        if (currentFormState.isFetchingModels) return

        _formState.value = currentFormState.copy(
            isFetchingModels = true,
            modelsError = null
        )

        viewModelScope.launch {
            val result = manageProvidersUseCase.fetchModelsForConfig(
                providerId = currentState.editingProvider?.id,
                type = currentFormState.type,
                baseUrl = currentFormState.baseUrl,
                apiKey = currentFormState.apiKey.takeIf { it.isNotBlank() }
            )

            result.onSuccess { models ->
                val usedModels = getRecentModels()
                _formState.value = _formState.value.copy(
                    availableModels = models.sortedBy { it.name }.recentlyUsedFirst(usedModels) { it.id },
                    isFetchingModels = false,
                    modelsError = null
                )
                if (models.isEmpty()) {
                    _events.emit(SettingsEvent.ShowSnackbar("No models were returned by the provider"))
                }
            }.onFailure { error ->
                _formState.value = _formState.value.copy(
                    isFetchingModels = false,
                    modelsError = CopyRules.failureLine("fetch models")
                )
                // Neither the inline field error nor the snackbar shows exception text
                // (cross-surface audit W6 #2).
                _events.emit(SettingsEvent.ShowSnackbar(CopyRules.failureLine("fetch models")))
            }
        }
    }

    /**
     * Validates and saves the provider form.
     */
    fun saveProvider() {
        val form = _formState.value
        val currentState = _uiState.value

        if (currentState !is SettingsUiState.Success) return

        // Validate form
        var hasErrors = false
        var nameError: String? = null
        var baseUrlError: String? = null
        var defaultModelError: String? = null
        var apiKeyError: String? = null

        if (form.name.isBlank()) {
            nameError = "Name is required"
            hasErrors = true
        } else if (form.name.length > 50) {
            nameError = "Name must be 50 characters or less"
            hasErrors = true
        }

        if (form.baseUrl.isBlank()) {
            baseUrlError = "Base URL is required"
            hasErrors = true
        } else if (!isValidUrl(form.baseUrl)) {
            baseUrlError = "Invalid URL format"
            hasErrors = true
        }

        if (form.defaultModel.isBlank()) {
            defaultModelError = "Default model is required"
            hasErrors = true
        }

        if (form.type.requiresStoredCredential) {
            val editingProvider = currentState.editingProvider
            val hasExistingKey = editingProvider?.let { provider ->
                currentState.providers.find { it.provider.id == provider.id }?.hasApiKey
            } ?: false

            if (form.apiKey.isBlank() && !hasExistingKey) {
                apiKeyError = if (form.type.isNativeAuth) {
                    "Sign in is required for ${form.type.displayName}"
                } else {
                    "API key is required for OpenAI-compatible providers"
                }
                hasErrors = true
            }
        }

        if (hasErrors) {
            _formState.value = form.copy(
                nameError = nameError,
                baseUrlError = baseUrlError,
                defaultModelError = defaultModelError,
                apiKeyError = apiKeyError
            )
            return
        }

        // Save provider
        _uiState.value = currentState.copy(isSaving = true)

        viewModelScope.launch {
            try {
                val editingProvider = currentState.editingProvider
                val isNew = editingProvider == null

                if (isNew) {
                    // Create new provider
                    manageProvidersUseCase.addProvider(
                        name = form.name,
                        type = form.type,
                        baseUrl = form.baseUrl,
                        defaultModel = form.defaultModel,
                        apiKey = if (form.apiKey.isNotBlank()) form.apiKey else null,
                        setAsActive = form.type.isNativeAuth
                    )
                } else {
                    // Update existing provider
                    manageProvidersUseCase.updateProvider(
                        providerId = editingProvider.id,
                        name = form.name,
                        baseUrl = form.baseUrl,
                        defaultModel = form.defaultModel,
                        apiKey = if (form.apiKey.isNotBlank()) form.apiKey else null
                    )
                }

                hideProviderSheet()
                _events.emit(SettingsEvent.ProviderSaved(form.name, isNew))
            } catch (e: Exception) {
                val updatedState = _uiState.value
                if (updatedState is SettingsUiState.Success) {
                    _uiState.value = updatedState.copy(isSaving = false)
                }
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save the provider")
                ))
            }
        }
    }

    /**
     * Sets a provider as the active provider.
     */
    fun setActiveProvider(providerId: String) {
        viewModelScope.launch {
            try {
                val provider = manageProvidersUseCase.getProvider(providerId)
                manageProvidersUseCase.setActiveProvider(providerId)
                _events.emit(SettingsEvent.ProviderActivated(provider?.name ?: "Provider"))
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("activate the provider")
                ))
            }
        }
    }

    /**
     * Shows the delete confirmation dialog for a provider.
     */
    fun showDeleteConfirmation(provider: Provider) {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(showDeleteConfirmation = provider)
        }
    }

    /**
     * Hides the delete confirmation dialog.
     */
    fun hideDeleteConfirmation() {
        val currentState = _uiState.value
        if (currentState is SettingsUiState.Success) {
            _uiState.value = currentState.copy(showDeleteConfirmation = null)
        }
    }

    /**
     * Deletes a provider after confirmation.
     */
    fun deleteProvider(provider: Provider) {
        viewModelScope.launch {
            try {
                manageProvidersUseCase.deleteProvider(provider.id)
                hideDeleteConfirmation()
                _events.emit(SettingsEvent.ProviderDeleted(provider.name))
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("delete the provider")
                ))
            }
        }
    }

    /**
     * Tests the connection to a provider.
     */
    fun testConnection(providerId: String) {
        viewModelScope.launch {
            try {
                val provider = manageProvidersUseCase.getProvider(providerId) ?: return@launch
                val result = manageProvidersUseCase.testConnection(providerId)

                result.fold(
                    onSuccess = {
                        _events.emit(SettingsEvent.ConnectionTestResult(
                            providerName = provider.name,
                            success = true
                        ))
                    },
                    onFailure = { e ->
                        _events.emit(SettingsEvent.ConnectionTestResult(
                            providerName = provider.name,
                            success = false
                        ))
                    }
                )
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("test the connection")
                ))
            }
        }
    }

    // ========== Preferences ==========

    /**
     * Updates the system prompt.
     */
    fun updateSystemPrompt(prompt: String) {
        viewModelScope.launch {
            try {
                appPreferences.setSystemPrompt(prompt)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save system prompt")
                ))
            }
        }
    }

    /**
     * Updates the theme mode.
     */
    fun updateThemeMode(mode: AppPreferences.ThemeMode) {
        viewModelScope.launch {
            try {
                appPreferences.setThemeMode(mode)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save theme setting")
                ))
            }
        }
    }

    /**
     * Updates the static Material 3 palette.
     */
    fun updateThemePalette(palette: AppPreferences.ThemePalette) {
        viewModelScope.launch {
            try {
                appPreferences.setThemePalette(palette)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save color palette")
                ))
            }
        }
    }

    /**
     * Updates the chat bubble shape family.
     */
    fun updateChatBubbleStyle(style: AppPreferences.ChatBubbleStyle) {
        viewModelScope.launch {
            try {
                appPreferences.setChatBubbleStyle(style)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save chat bubble style")
                ))
            }
        }
    }

    /**
     * Shows replies without a bubble, or puts the bubble back.
     */
    fun updatePlainReplies(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setPlainReplies(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save the reply style")
                ))
            }
        }
    }

    /** Makes the floating controls glass, or solid again. */
    fun updateGlassControls(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setGlassControls(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save the glass setting")
                ))
            }
        }
    }

    /**
     * Shows or hides the line about each chat in the chat list.
     */
    fun updateChatSummaries(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setChatSummaries(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save the chat list style")
                ))
            }
        }
    }

    /**
     * Updates Material Expressive control shape intensity.
     */
    fun updateControlShapeStyle(style: AppPreferences.ControlShapeStyle) {
        viewModelScope.launch {
            try {
                appPreferences.setControlShapeStyle(style)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save control shape style")
                ))
            }
        }
    }

    /**
     * Updates the dynamic color setting.
     */
    fun updateDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setDynamicColorEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save dynamic color setting")
                ))
            }
        }
    }

    /** Enables the particle field around the assistant window. */
    fun updateNeuralExpressive(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setNeuralExpressive(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save theme setting")
                ))
            }
        }
    }

    /** Enables true-black surfaces in dark mode. */
    fun updatePitchBlackDark(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setPitchBlackDark(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save theme setting")
                ))
            }
        }
    }

    /**
     * Updates the haptic feedback setting.
     */
    fun updateHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setHapticsEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save haptics setting")
                ))
            }
        }
    }

    /**
     * Updates the notifications setting.
     */
    fun updateNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setNotificationsEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save notifications setting")
                ))
            }
        }
    }

    /**
     * Updates the AI-generated titles setting.
     */
    fun updateAiGeneratedTitlesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAiGeneratedTitlesEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save AI titles setting")
                ))
            }
        }
    }

    /**
     * Updates whether small on-device models should be preferred for title generation.
     */
    fun updatePreferOnDeviceTitleModel(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setPreferOnDeviceTitleModel(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save native title setting")
                ))
            }
        }
    }

    /**
     * Updates the custom title generation model.
     */
    fun updateTitleGenerationModel(model: String) {
        viewModelScope.launch {
            try {
                appPreferences.setTitleGenerationModel(model)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save title model setting")
                ))
            }
        }
    }

    /**
     * Updates the default image generation model.
     */
    fun updateDefaultImageGenerationModel(model: String) {
        viewModelScope.launch {
            try {
                appPreferences.setDefaultImageGenerationModel(model)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save image model setting")
                ))
            }
        }
    }

    /**
     * Updates the default image output format.
     */
    fun updateDefaultImageOutputFormat(format: String) {
        viewModelScope.launch {
            try {
                appPreferences.setDefaultImageOutputFormat(format)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save image format setting")
                ))
            }
        }
    }

    /**
     * Updates the remember last model setting.
     */
    fun updateRememberLastModelEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setRememberLastModel(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save remember model setting")
                ))
            }
        }
    }

    /**
     * Updates the beautiful model names setting.
     */
    fun updateBeautifulModelNamesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setBeautifulModelNamesEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save model names setting")
                ))
            }
        }
    }

    /**
     * Updates the always show thinking setting.
     */
    fun updateAlwaysShowThinking(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAlwaysShowThinking(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save thinking setting")
                ))
            }
        }
    }

    fun updateReferenceSavedMemories(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { appPreferences.setReferenceSavedMemories(enabled) }.onFailure {
                _events.emit(SettingsEvent.ShowSnackbar(message = CopyRules.failureLine("save memory setting")))
            }
        }
    }

    fun updateReferenceChatHistory(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { appPreferences.setReferenceChatHistory(enabled) }.onFailure {
                _events.emit(SettingsEvent.ShowSnackbar(message = CopyRules.failureLine("save chat history setting")))
            }
        }
    }

    /**
     * Updates whether "u up?" / "test" chats are archived automatically.
     */
    fun updateAutoArchiveConnectionChecks(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAutoArchiveConnectionChecks(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save auto-archive setting")
                ))
            }
        }
    }

    /**
     * Updates the show token counter setting.
     */
    fun updateShowTokenCounter(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setShowTokenCounter(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save token counter setting")
                ))
            }
        }
    }

    // ========== Assistant Settings ==========

    /**
     * Updates the assistant enabled setting.
     */
    fun updateAssistantEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAssistantEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save assistant setting")
                ))
            }
        }
    }

    /**
     * Updates the assistant voice input setting.
     */
    fun updateAssistantVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAssistantVoiceEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save voice input setting")
                ))
            }
        }
    }

    /**
     * Updates the assistant text-to-speech setting.
     */
    fun updateAssistantTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAssistantTtsEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save text-to-speech setting")
                ))
            }
        }
    }

    // ========== Font Settings ==========

    /**
     * Updates the font size scale.
     */
    fun updateFontSizeScale(scale: Float) {
        viewModelScope.launch {
            try {
                appPreferences.setFontSizeScale(scale)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save font size setting")
                ))
            }
        }
    }

    // ========== Web Search Settings ==========

    /**
     * Updates the web search enabled setting.
     */
    fun updateWebSearchEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setWebSearchEnabled(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save web search setting")
                ))
            }
        }
    }

    /**
     * Updates the web search provider (EXA, SEARXNG, or NATIVE).
     */
    fun updateWebSearchProvider(provider: String) {
        viewModelScope.launch {
            try {
                appPreferences.setWebSearchProvider(provider)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save search provider setting")
                ))
            }
        }
    }

    /**
     * Saves the Exa API key to encrypted storage.
     */
    fun updateExaApiKey(key: String) {
        viewModelScope.launch {
            try {
                encryptedPreferences.setApiKey("web_search_exa", key)
                _events.emit(SettingsEvent.ShowSnackbar(message = "Exa API key saved"))
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save Exa API key")
                ))
            }
        }
    }

    /**
     * Updates the SearXNG base URL.
     */
    fun updateSearxngBaseUrl(url: String) {
        viewModelScope.launch {
            try {
                appPreferences.setSearxngBaseUrl(url)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save SearXNG URL")
                ))
            }
        }
    }

    /**
     * Updates the web search max results.
     */
    fun updateWebSearchMaxResults(maxResults: Int) {
        viewModelScope.launch {
            try {
                appPreferences.setWebSearchMaxResults(maxResults)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save max results setting")
                ))
            }
        }
    }

    // ========== App Updates ==========

    /**
     * Updates the auto-check for updates setting.
     */
    fun updateAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appPreferences.setAutoCheckUpdates(enabled)
            } catch (e: Exception) {
                _events.emit(SettingsEvent.ShowSnackbar(
                    message = CopyRules.failureLine("save auto-update setting")
                ))
            }
        }
    }

    /**
     * Manually checks for updates.
     */
    fun checkForUpdates() {
        viewModelScope.launch {
            updateManager.checkForUpdates(force = true)
        }
    }

    /**
     * Downloads the specified update.
     */
    fun downloadUpdate(update: AppUpdate) {
        viewModelScope.launch {
            updateManager.downloadUpdate(update)
        }
    }

    /**
     * Installs the downloaded update.
     */
    fun installUpdate() {
        viewModelScope.launch {
            updateManager.installUpdate()
        }
    }

    /**
     * Cancels the current download.
     */
    fun cancelDownload() {
        updateManager.cancelDownload()
    }

    /**
     * Skips the currently available version.
     */
    fun skipVersion() {
        viewModelScope.launch {
            updateManager.skipVersion()
        }
    }

    /**
     * Dismisses the update banner.
     */
    fun dismissUpdateBanner() {
        updateManager.dismissBanner()
    }

    /**
     * Retries loading settings after an error.
     */
    fun retry() {
        _uiState.value = SettingsUiState.Loading
        observeSettings()
    }

    // ========== Utilities ==========

    private fun defaultConfigFor(type: ProviderType): Pair<String, String> = when (type) {
        ProviderType.OPENAI_COMPATIBLE -> "https://api.openai.com" to "gpt-4o"
        ProviderType.OLLAMA_NATIVE -> "http://localhost:11434" to "llama3.2"
        ProviderType.CODEX_NATIVE -> "https://chatgpt.com/backend-api/codex" to "gpt-5.4"
        ProviderType.GITHUB_COPILOT_NATIVE -> "https://api.githubcopilot.com" to "gpt-4.1"
        ProviderType.ANTIGRAVITY_NATIVE -> "https://daily-cloudcode-pa.sandbox.googleapis.com/v1internal" to "gemini-3-flash"
        ProviderType.LITERT_LM_LOCAL -> "local://litert-lm" to com.materialchat.domain.model.LocalModelIds.GEMMA3_1B_IT_INT4
        ProviderType.AICORE_GEMINI_NANO -> "local://aicore" to com.materialchat.domain.model.LocalModelIds.GEMINI_NANO
    }

    private fun defaultNameFor(type: ProviderType): String = when (type) {
        ProviderType.OPENAI_COMPATIBLE -> "OpenAI"
        ProviderType.OLLAMA_NATIVE -> "Local Ollama"
        ProviderType.CODEX_NATIVE -> "Codex"
        ProviderType.GITHUB_COPILOT_NATIVE -> "GitHub Copilot"
        ProviderType.ANTIGRAVITY_NATIVE -> "Antigravity"
        ProviderType.LITERT_LM_LOCAL -> "On-device LiteRT-LM"
        ProviderType.AICORE_GEMINI_NANO -> "Gemini Nano"
    }

    /**
     * Validates a URL format.
     */
    private fun isValidUrl(url: String): Boolean {
        return try {
            val trimmed = url.trim()
            (trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
                trimmed.length > 10
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Internal data class for combining settings flows.
     */
    private data class SettingsData(
        val providers: List<Provider>,
        val systemPrompt: String,
        val themeMode: AppPreferences.ThemeMode,
        val dynamicColorEnabled: Boolean,
        val themePalette: AppPreferences.ThemePalette,
        val chatBubbleStyle: AppPreferences.ChatBubbleStyle,
        val controlShapeStyle: AppPreferences.ControlShapeStyle,
        val pitchBlackDark: Boolean = false,
        val neuralExpressive: Boolean = AppPreferences.DEFAULT_NEURAL_EXPRESSIVE,
        val plainReplies: Boolean = AppPreferences.DEFAULT_PLAIN_REPLIES,
        val chatSummaries: Boolean = AppPreferences.DEFAULT_CHAT_SUMMARIES,
        val glassControls: Boolean = AppPreferences.DEFAULT_GLASS_CONTROLS,
        val hapticsEnabled: Boolean,
        val notificationsEnabled: Boolean,
        val aiGeneratedTitlesEnabled: Boolean,
        val preferOnDeviceTitleModel: Boolean = AppPreferences.DEFAULT_PREFER_ON_DEVICE_TITLE_MODEL,
        val titleGenerationModel: String,
        val defaultImageGenerationModel: String = AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL,
        val defaultImageOutputFormat: String = AppPreferences.DEFAULT_IMAGE_OUTPUT_FORMAT,
        val autoCheckUpdates: Boolean,
        val updateState: com.materialchat.domain.model.UpdateState,
        val rememberLastModel: Boolean,
        val assistantEnabled: Boolean,
        val assistantVoiceEnabled: Boolean,
        val assistantTtsEnabled: Boolean,
        val beautifulModelNamesEnabled: Boolean,
        val alwaysShowThinking: Boolean,
        val fontSizeScale: Float,
        val showTokenCounter: Boolean,
        val autoArchiveConnectionChecks: Boolean = true,
        val referenceSavedMemories: Boolean = true,
        val referenceChatHistory: Boolean = true,
        val webSearchEnabled: Boolean = false,
        val webSearchProvider: String = "EXA",
        val searxngBaseUrl: String = "",
        val webSearchMaxResults: Int = 5,
        val premiumState: PremiumState = PremiumState()
    )

    private data class MemoryToggles(
        val preferOnDevice: Boolean,
        val autoArchive: Boolean,
        val referenceSavedMemories: Boolean,
        val referenceChatHistory: Boolean
    )

    /**
     * Internal data class for appearance-related settings.
     */
    private data class AppearancePrefs(
        val dynamicColorEnabled: Boolean,
        val themePalette: AppPreferences.ThemePalette,
        val chatBubbleStyle: AppPreferences.ChatBubbleStyle,
        val controlShapeStyle: AppPreferences.ControlShapeStyle,
        val pitchBlackDark: Boolean,
        val neuralExpressive: Boolean,
        val plainReplies: Boolean,
        val chatSummaries: Boolean,
        val glassControls: Boolean
    )

    private data class SurfaceFlags(
        val pitchBlackDark: Boolean,
        val neuralExpressive: Boolean,
        val plainReplies: Boolean,
        val chatSummaries: Boolean,
        val glassControls: Boolean
    )

    /**
     * Internal data class for combining toggle settings.
     */
    private data class SettingsToggles(
        val haptics: Boolean,
        val notifications: Boolean,
        val aiTitles: Boolean,
        val titleModel: String,
        val autoCheck: Boolean,
        val assistantSettings: AssistantSettings
    )

    /**
     * Internal data class for combining core assistant flows (avoids Triple).
     */
    private data class AssistantCore(
        val updateState: com.materialchat.domain.model.UpdateState,
        val rememberLastModel: Boolean,
        val assistantEnabled: Boolean,
        val showTokenCounter: Boolean
    )

    /**
     * Internal data class for assistant-related settings.
     */
    private data class AssistantSettings(
        val updateState: com.materialchat.domain.model.UpdateState,
        val rememberLastModel: Boolean,
        val assistantEnabled: Boolean,
        val assistantVoiceEnabled: Boolean,
        val assistantTtsEnabled: Boolean,
        val beautifulModelNamesEnabled: Boolean,
        val alwaysShowThinking: Boolean,
        val showTokenCounter: Boolean
    )

    /**
     * Internal data class for combining web search preference flows.
     */
    private data class WebSearchPrefs(
        val enabled: Boolean,
        val provider: String,
        val url: String,
        val maxResults: Int
    )

    /**
     * Internal data class for combining web search and monetization flows.
     */
    private data class MonetizationPrefs(
        val webSearch: WebSearchPrefs,
        val premiumState: PremiumState
    )

    private companion object {
        /** Grace period before a second binding sample, so boot transients don't prompt. */
        const val BINDING_RECONFIRM_DELAY_MS = 1_500L
    }
}
