@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.materialchat.ui.screens.settings

import androidx.compose.material.icons.outlined.WaterDrop
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.components.LoadErrorContent

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsSystemDaydream
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Storage
import com.materialchat.assistant.service.AssistantBindingStatus
import com.materialchat.ui.components.AppAlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.ExpressiveTopBarTitle
import com.materialchat.ui.components.HomeSettingsSlot
import com.materialchat.ui.components.rememberHomeSettingsPalette
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChipDefaults
import com.materialchat.ui.components.ExpressiveSwitch
import com.materialchat.ui.components.ExpressiveSlider
import com.materialchat.ui.components.ExpressiveSnackbar
import com.materialchat.ui.components.dialogEntrance
import androidx.compose.material3.Text
import com.materialchat.ui.components.ExpressiveButtonStyle
import androidx.compose.material3.TopAppBarDefaults
import com.materialchat.ui.components.sideInsetsPadding
import com.materialchat.ui.glass.GlassSupported
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.Composable
import com.materialchat.ui.whatsnew.WhatsNewSheet
import com.materialchat.ui.whatsnew.WhatsNewRelease
import com.materialchat.ui.whatsnew.WhatsNew
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import com.materialchat.BuildConfig
import com.materialchat.R
import com.materialchat.data.backup.BackupExport
import com.materialchat.data.backup.BackupPreview
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.data.monetization.PremiumState
import com.materialchat.domain.model.AppUpdate
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.UpdateState
import java.io.ByteArrayOutputStream
import java.io.IOException

import com.materialchat.ui.screens.conversations.listBottomClearance
import com.materialchat.ui.screens.settings.components.AddProviderSheet
import com.materialchat.ui.screens.settings.components.ProviderCard
import com.materialchat.ui.screens.settings.components.SettingsChoiceGroup
import com.materialchat.ui.screens.settings.components.SettingsGroup
import com.materialchat.ui.screens.settings.components.SettingsNavRow
import com.materialchat.ui.screens.settings.components.SettingsSectionHeader
import com.materialchat.ui.screens.settings.components.SettingsToggleRow
import com.materialchat.ui.screens.settings.components.SystemPromptField
import com.materialchat.ui.components.HapticPattern
import com.materialchat.ui.components.rememberHapticFeedback
import androidx.compose.ui.graphics.Shape
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveMotion
import com.materialchat.ui.theme.MessageBubbleShapes
import com.materialchat.ui.theme.ExpressiveShapeToken
import com.materialchat.ui.theme.expressiveControlShape
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.theme.ExpressiveSizes
import com.materialchat.ui.theme.MaterialChatThemePalettes
import com.materialchat.ui.theme.dialogActionColor
import com.materialchat.ui.theme.dialogDestructiveColor
import com.materialchat.ui.components.ExpressiveFilterChip

/**
 * Settings screen for managing providers, theme, and app preferences.
 *
 * Features:
 * - Provider list with add/edit/delete
 * - System prompt configuration
 * - Theme selection (System/Light/Dark)
 * - Dynamic color toggle
 *
 * @param onNavigateBack Callback to navigate back
 * @param viewModel The ViewModel for this screen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateToInteractionSettings: () -> Unit = {},
    onNavigateToModelAssignments: () -> Unit = {},
    onNavigateToOnDeviceModels: () -> Unit = {},
    onNavigateToMemories: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val formState by viewModel.formState.collectAsStateWithLifecycle()
    val titleModelPickerState by viewModel.titleModelPickerState.collectAsStateWithLifecycle()
    val assistantBinding by viewModel.assistantBinding.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    var showCreateBackupDialog by remember { mutableStateOf(false) }
    var showRestorePasswordDialog by remember { mutableStateOf(false) }
    var restorePreview by remember { mutableStateOf<BackupPreview?>(null) }
    var pendingBackupExport by remember { mutableStateOf<BackupExport?>(null) }
    var backupPassphrase by remember { mutableStateOf("") }
    var restorePassphrase by remember { mutableStateOf("") }
    var pendingRestoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isBackupBusy by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.updateNotificationsEnabled(granted)
        if (!granted) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message = "Notification permission denied",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val export = pendingBackupExport
        if (uri == null || export == null) {
            pendingBackupExport = null
            return@rememberLauncherForActivityResult
        }

        coroutineScope.launch {
            isBackupBusy = true
            runCatching { context.writeBytesToUri(uri, export.bytes) }
                .onSuccess {
                    snackbarHostState.showSnackbar(
                        message = "Encrypted backup saved: ${export.summary.label()}",
                        duration = SnackbarDuration.Short
                    )
                }
                .onFailure { error ->
                    snackbarHostState.showSnackbar(
                        message = "Could not save the backup",
                        duration = SnackbarDuration.Short
                    )
                }
            pendingBackupExport = null
            isBackupBusy = false
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        coroutineScope.launch {
            isBackupBusy = true
            runCatching { context.readBytesFromUri(uri) }
                .onSuccess { bytes ->
                    pendingRestoreBytes = bytes
                    showRestorePasswordDialog = true
                }
                .onFailure { error ->
                    snackbarHostState.showSnackbar(
                        message = "Could not read the backup",
                        duration = SnackbarDuration.Short
                    )
                }
            isBackupBusy = false
        }
    }

    // Handle events
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.NavigateBack -> { /* No-op: Settings is a top-level tab */ }
                is SettingsEvent.ShowSnackbar -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = event.message,
                            actionLabel = event.actionLabel,
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is SettingsEvent.ProviderSaved -> {
                    val action = if (event.isNew) "added" else "updated"
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = "${event.providerName} $action",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is SettingsEvent.ProviderDeleted -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = "${event.providerName} deleted",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is SettingsEvent.ProviderActivated -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = "${event.providerName} is now active",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is SettingsEvent.SettingsSaved -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = "Settings saved",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                is SettingsEvent.ConnectionTestResult -> {
                    val message = if (event.success) {
                        "Connected to ${event.providerName}"
                    } else {
                        "Could not connect to ${event.providerName}"
                    }
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = message,
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            }
        }
    }

    // Hoist callback lambdas out of recomposition. Each only depends on stable captures
    // (viewModel / context / launchers / remembered state), so remembering them lets every
    // downstream item composable skip when its own slice of uiState is unchanged.
    val onAddProvider = remember(viewModel) { { viewModel.showAddProviderSheet() } }
    val onEditProvider = remember(viewModel) { { provider: Provider -> viewModel.editProvider(provider) } }
    val onDeleteProvider = remember(viewModel) { { provider: Provider -> viewModel.showDeleteConfirmation(provider) } }
    val onSetActiveProvider = remember(viewModel) { { id: String -> viewModel.setActiveProvider(id) } }
    val onTestConnection = remember(viewModel) { { id: String -> viewModel.testConnection(id) } }
    val onSystemPromptChange = remember(viewModel) { { prompt: String -> viewModel.updateSystemPrompt(prompt) } }
    val onThemeModeChange = remember(viewModel) { { mode: AppPreferences.ThemeMode -> viewModel.updateThemeMode(mode) } }
    val onThemePaletteChange = remember(viewModel) { { palette: AppPreferences.ThemePalette -> viewModel.updateThemePalette(palette) } }
    val onChatBubbleStyleChange = remember(viewModel) { { style: AppPreferences.ChatBubbleStyle -> viewModel.updateChatBubbleStyle(style) } }
    val onPlainRepliesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updatePlainReplies(enabled) } }
    val onChatSummariesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateChatSummaries(enabled) } }
    val onGlassControlsChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateGlassControls(enabled) } }
    val onControlShapeStyleChange = remember(viewModel) { { style: AppPreferences.ControlShapeStyle -> viewModel.updateControlShapeStyle(style) } }
    val onDynamicColorChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateDynamicColorEnabled(enabled) } }
    val onPitchBlackChange = remember(viewModel) { { enabled: Boolean -> viewModel.updatePitchBlackDark(enabled) } }
    val onNeuralExpressiveChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateNeuralExpressive(enabled) } }
    val onHapticsChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateHapticsEnabled(enabled) } }
    val onFontSizeScaleChange = remember(viewModel) { { scale: Float -> viewModel.updateFontSizeScale(scale) } }
    val onNotificationsChange = remember(context, notificationPermissionLauncher, viewModel) {
        { enabled: Boolean ->
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

                if (hasPermission) {
                    viewModel.updateNotificationsEnabled(true)
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                viewModel.updateNotificationsEnabled(enabled)
            }
        }
    }
    val onBeautifulModelNamesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateBeautifulModelNamesEnabled(enabled) } }
    val onAiGeneratedTitlesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAiGeneratedTitlesEnabled(enabled) } }
    val onPreferOnDeviceTitleModelChange = remember(viewModel) { { enabled: Boolean -> viewModel.updatePreferOnDeviceTitleModel(enabled) } }
    val onTitleGenerationModelChange = remember(viewModel) { { model: String -> viewModel.updateTitleGenerationModel(model) } }
    val onLoadTitleGenerationModels = remember(viewModel) { { viewModel.loadTitleGenerationModels(force = true) } }
    val onDefaultImageGenerationModelChange = remember(viewModel) { { model: String -> viewModel.updateDefaultImageGenerationModel(model) } }
    val onDefaultImageOutputFormatChange = remember(viewModel) { { format: String -> viewModel.updateDefaultImageOutputFormat(format) } }
    val onRememberLastModelChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateRememberLastModelEnabled(enabled) } }
    val onAlwaysShowThinkingChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAlwaysShowThinking(enabled) } }
    val onShowTokenCounterChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateShowTokenCounter(enabled) } }
    val onAutoArchiveConnectionChecksChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAutoArchiveConnectionChecks(enabled) } }
    val onReferenceSavedMemoriesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateReferenceSavedMemories(enabled) } }
    val onReferenceChatHistoryChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateReferenceChatHistory(enabled) } }
    val onAutoCheckUpdatesChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAutoCheckUpdates(enabled) } }
    val onCheckForUpdates = remember(viewModel) { { viewModel.checkForUpdates() } }
    val onDownloadUpdate = remember(viewModel) { { update: AppUpdate -> viewModel.downloadUpdate(update) } }
    val onInstallUpdate = remember(viewModel) { { viewModel.installUpdate() } }
    val onCancelDownload = remember(viewModel) { { viewModel.cancelDownload() } }
    val onSkipVersion = remember(viewModel) { { viewModel.skipVersion() } }
    val onRetry = remember(viewModel) { { viewModel.retry() } }
    val onAssistantEnabledChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAssistantEnabled(enabled) } }
    val onAssistantVoiceChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAssistantVoiceEnabled(enabled) } }
    val onAssistantTtsChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateAssistantTtsEnabled(enabled) } }
    val onReconnectAssistant = remember(viewModel) { { viewModel.reconnectAssistant() } }
    // An app update can drop Android's binding to the assistant service while the app is
    // backgrounded, so re-check every time this screen resumes rather than once per process.
    val bindingLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(bindingLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshAssistantBinding()
        }
        bindingLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { bindingLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val onWebSearchEnabledChange = remember(viewModel) { { enabled: Boolean -> viewModel.updateWebSearchEnabled(enabled) } }
    val onWebSearchProviderChange = remember(viewModel) { { provider: String -> viewModel.updateWebSearchProvider(provider) } }
    val onExaApiKeyChange = remember(viewModel) { { key: String -> viewModel.updateExaApiKey(key) } }
    val onSearxngBaseUrlChange = remember(viewModel) { { url: String -> viewModel.updateSearxngBaseUrl(url) } }
    val onWebSearchMaxResultsChange = remember(viewModel) { { results: Int -> viewModel.updateWebSearchMaxResults(results) } }
    val onPurchaseRemoveAds = remember(context, coroutineScope, snackbarHostState, viewModel) {
        {
            context.findActivity()?.let { activity ->
                viewModel.purchaseRemoveAds(activity)
            } ?: coroutineScope.launch {
                snackbarHostState.showSnackbar("Could not open Google Play Billing")
            }
            Unit
        }
    }
    val onWatchRewardedAd = remember(context, coroutineScope, snackbarHostState, viewModel) {
        {
            context.findActivity()?.let { activity ->
                viewModel.watchRewardedAd(activity)
            } ?: coroutineScope.launch {
                snackbarHostState.showSnackbar("Could not show rewarded ad")
            }
            Unit
        }
    }
    val onRestorePurchases = remember(viewModel) { { viewModel.restorePurchases() } }
    val onCreateBackup = remember { { showCreateBackupDialog = true } }
    val onRestoreBackup = remember(restoreBackupLauncher) {
        { restoreBackupLauncher.launch(arrayOf("application/octet-stream", "*/*")) }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            LargeTopAppBar(
                title = {
                    ExpressiveTopBarTitle(
                        title = "Settings",
                        subtitle = "Providers, theme, and app behavior",
                        collapsedFraction = scrollBehavior.state.collapsedFraction
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { snackbarData ->
                ExpressiveSnackbar(snackbarData = snackbarData)
            }
        }
    ) { paddingValues ->
        SettingsContent(
            uiState = uiState,
            paddingValues = paddingValues,
            onAddProvider = onAddProvider,
            onEditProvider = onEditProvider,
            onDeleteProvider = onDeleteProvider,
            onSetActiveProvider = onSetActiveProvider,
            onTestConnection = onTestConnection,
            onSystemPromptChange = onSystemPromptChange,
            onThemeModeChange = onThemeModeChange,
            onThemePaletteChange = onThemePaletteChange,
            onChatBubbleStyleChange = onChatBubbleStyleChange,
            onPlainRepliesChange = onPlainRepliesChange,
            onChatSummariesChange = onChatSummariesChange,
            onGlassControlsChange = onGlassControlsChange,
            onControlShapeStyleChange = onControlShapeStyleChange,
            onDynamicColorChange = onDynamicColorChange,
            onPitchBlackChange = onPitchBlackChange,
            onNeuralExpressiveChange = onNeuralExpressiveChange,
            onHapticsChange = onHapticsChange,
            onFontSizeScaleChange = onFontSizeScaleChange,
            onNotificationsChange = onNotificationsChange,
            onBeautifulModelNamesChange = onBeautifulModelNamesChange,
            onAiGeneratedTitlesChange = onAiGeneratedTitlesChange,
            onPreferOnDeviceTitleModelChange = onPreferOnDeviceTitleModelChange,
            onTitleGenerationModelChange = onTitleGenerationModelChange,
            titleModelPickerState = titleModelPickerState,
            onLoadTitleGenerationModels = onLoadTitleGenerationModels,
            onDefaultImageGenerationModelChange = onDefaultImageGenerationModelChange,
            onDefaultImageOutputFormatChange = onDefaultImageOutputFormatChange,
            onRememberLastModelChange = onRememberLastModelChange,
            onAlwaysShowThinkingChange = onAlwaysShowThinkingChange,
            onShowTokenCounterChange = onShowTokenCounterChange,
            onAutoArchiveConnectionChecksChange = onAutoArchiveConnectionChecksChange,
            onReferenceSavedMemoriesChange = onReferenceSavedMemoriesChange,
            onReferenceChatHistoryChange = onReferenceChatHistoryChange,
            onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
            onCheckForUpdates = onCheckForUpdates,
            onDownloadUpdate = onDownloadUpdate,
            onInstallUpdate = onInstallUpdate,
            onCancelDownload = onCancelDownload,
            onSkipVersion = onSkipVersion,
            onRetry = onRetry,
            onAssistantEnabledChange = onAssistantEnabledChange,
            onAssistantVoiceChange = onAssistantVoiceChange,
            onAssistantTtsChange = onAssistantTtsChange,
            assistantBinding = assistantBinding,
            onReconnectAssistant = onReconnectAssistant,
            onWebSearchEnabledChange = onWebSearchEnabledChange,
            onWebSearchProviderChange = onWebSearchProviderChange,
            onExaApiKeyChange = onExaApiKeyChange,
            onSearxngBaseUrlChange = onSearxngBaseUrlChange,
            onWebSearchMaxResultsChange = onWebSearchMaxResultsChange,
            onPurchaseRemoveAds = onPurchaseRemoveAds,
            onWatchRewardedAd = onWatchRewardedAd,
            onRestorePurchases = onRestorePurchases,
            onCreateBackup = onCreateBackup,
            onRestoreBackup = onRestoreBackup,
            onNavigateToInteractionSettings = onNavigateToInteractionSettings,
            onNavigateToModelAssignments = onNavigateToModelAssignments,
            onNavigateToOnDeviceModels = onNavigateToOnDeviceModels,
            onNavigateToMemories = onNavigateToMemories
        )
    }

    if (showCreateBackupDialog) {
        BackupPasswordDialog(
            title = "Create encrypted backup",
            description = "Choose a password for this backup. You will need it to restore on any device. Images are not included.",
            passphrase = backupPassphrase,
            isBusy = isBackupBusy,
            confirmText = "Choose location",
            onPassphraseChange = { backupPassphrase = it },
            onConfirm = {
                coroutineScope.launch {
                    isBackupBusy = true
                    viewModel.createEncryptedBackup(backupPassphrase)
                        .onSuccess { export ->
                            pendingBackupExport = export
                            backupPassphrase = ""
                            showCreateBackupDialog = false
                            createBackupLauncher.launch(export.filename)
                        }
                        .onFailure { error ->
                            snackbarHostState.showSnackbar(
                                message = "Could not create the backup",
                                duration = SnackbarDuration.Short
                            )
                        }
                    isBackupBusy = false
                }
            },
            onDismiss = {
                showCreateBackupDialog = false
                backupPassphrase = ""
                pendingBackupExport = null
            }
        )
    }

    if (showRestorePasswordDialog) {
        BackupPasswordDialog(
            title = "Unlock backup",
            description = "Enter the password used when this backup was created.",
            passphrase = restorePassphrase,
            isBusy = isBackupBusy,
            confirmText = "Preview",
            onPassphraseChange = { restorePassphrase = it },
            onConfirm = {
                val bytes = pendingRestoreBytes
                if (bytes != null) coroutineScope.launch {
                    isBackupBusy = true
                    viewModel.previewEncryptedBackup(bytes, restorePassphrase)
                        .onSuccess { preview ->
                            restorePreview = preview
                            showRestorePasswordDialog = false
                        }
                        .onFailure { error ->
                            snackbarHostState.showSnackbar(
                                message = "Could not unlock the backup",
                                duration = SnackbarDuration.Short
                            )
                        }
                    isBackupBusy = false
                }
            },
            onDismiss = {
                showRestorePasswordDialog = false
                restorePassphrase = ""
                pendingRestoreBytes = null
            }
        )
    }

    restorePreview?.let { preview ->
        RestoreBackupConfirmationDialog(
            preview = preview,
            isBusy = isBackupBusy,
            onConfirm = {
                val bytes = pendingRestoreBytes
                if (bytes != null) coroutineScope.launch {
                    isBackupBusy = true
                    viewModel.restoreEncryptedBackup(bytes, restorePassphrase)
                        .onSuccess { result ->
                            snackbarHostState.showSnackbar(
                                message = "Backup restored: ${result.summary.label()}",
                                duration = SnackbarDuration.Short
                            )
                            restorePreview = null
                            restorePassphrase = ""
                            pendingRestoreBytes = null
                        }
                        .onFailure { error ->
                            snackbarHostState.showSnackbar(
                                message = "Could not restore the backup",
                                duration = SnackbarDuration.Short
                            )
                        }
                    isBackupBusy = false
                }
            },
            onDismiss = {
                restorePreview = null
                restorePassphrase = ""
                pendingRestoreBytes = null
            }
        )
    }

    // Add Provider Bottom Sheet
    val successState = uiState as? SettingsUiState.Success
    if (successState != null) {
        AddProviderSheet(
            isVisible = successState.showAddProviderSheet,
            isEditing = successState.editingProvider != null,
            editingProvider = successState.editingProvider,
            formState = formState,
            isSaving = successState.isSaving,
            onDismiss = { viewModel.hideProviderSheet() },
            onFieldChange = { name, type, baseUrl, defaultModel, apiKey ->
                viewModel.updateFormField(
                    name = name,
                    type = type,
                    baseUrl = baseUrl,
                    defaultModel = defaultModel,
                    apiKey = apiKey
                )
            },
            onFetchModels = { viewModel.fetchProviderModels() },
            onAuthenticate = { viewModel.authenticateNativeProvider() },
            onSave = { viewModel.saveProvider() }
        )

        // Delete Confirmation Dialog
        successState.showDeleteConfirmation?.let { provider ->
            DeleteProviderDialog(
                providerName = provider.name,
                onConfirm = { viewModel.deleteProvider(provider) },
                onDismiss = { viewModel.hideDeleteConfirmation() }
            )
        }
    }
}

@Composable
private fun SettingsContent(
    uiState: SettingsUiState,
    paddingValues: PaddingValues,
    onAddProvider: () -> Unit,
    onEditProvider: (Provider) -> Unit,
    onDeleteProvider: (Provider) -> Unit,
    onSetActiveProvider: (String) -> Unit,
    onTestConnection: (String) -> Unit,
    onSystemPromptChange: (String) -> Unit,
    onThemeModeChange: (AppPreferences.ThemeMode) -> Unit,
    onThemePaletteChange: (AppPreferences.ThemePalette) -> Unit,
    onChatBubbleStyleChange: (AppPreferences.ChatBubbleStyle) -> Unit,
    onPlainRepliesChange: (Boolean) -> Unit,
    onChatSummariesChange: (Boolean) -> Unit,
    onGlassControlsChange: (Boolean) -> Unit,
    onControlShapeStyleChange: (AppPreferences.ControlShapeStyle) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onPitchBlackChange: (Boolean) -> Unit,
    onNeuralExpressiveChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onFontSizeScaleChange: (Float) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onBeautifulModelNamesChange: (Boolean) -> Unit,
    onAiGeneratedTitlesChange: (Boolean) -> Unit,
    onPreferOnDeviceTitleModelChange: (Boolean) -> Unit,
    onTitleGenerationModelChange: (String) -> Unit,
    titleModelPickerState: TitleModelPickerState,
    onLoadTitleGenerationModels: () -> Unit,
    onDefaultImageGenerationModelChange: (String) -> Unit,
    onDefaultImageOutputFormatChange: (String) -> Unit,
    onRememberLastModelChange: (Boolean) -> Unit,
    onAlwaysShowThinkingChange: (Boolean) -> Unit,
    onShowTokenCounterChange: (Boolean) -> Unit,
    onAutoArchiveConnectionChecksChange: (Boolean) -> Unit,
    onReferenceSavedMemoriesChange: (Boolean) -> Unit,
    onReferenceChatHistoryChange: (Boolean) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (AppUpdate) -> Unit,
    onInstallUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: () -> Unit,
    onRetry: () -> Unit,
    onAssistantEnabledChange: (Boolean) -> Unit,
    onAssistantVoiceChange: (Boolean) -> Unit,
    onAssistantTtsChange: (Boolean) -> Unit,
    assistantBinding: AssistantBindingStatus,
    onReconnectAssistant: () -> Unit,
    onWebSearchEnabledChange: (Boolean) -> Unit,
    onWebSearchProviderChange: (String) -> Unit,
    onExaApiKeyChange: (String) -> Unit,
    onSearxngBaseUrlChange: (String) -> Unit,
    onWebSearchMaxResultsChange: (Int) -> Unit,
    onPurchaseRemoveAds: () -> Unit,
    onWatchRewardedAd: () -> Unit,
    onRestorePurchases: () -> Unit,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onNavigateToInteractionSettings: () -> Unit,
    onNavigateToModelAssignments: () -> Unit,
    onNavigateToOnDeviceModels: () -> Unit,
    onNavigateToMemories: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = paddingValues.calculateTopPadding())
            .sideInsetsPadding()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            // Same screen contour as the home list, so the two surfaces round into
            // their top bars identically.
            shape = ExpressiveShapes.ScreenContainer,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
        when (uiState) {
            is SettingsUiState.Loading -> {
                LoadingContent()
            }
            is SettingsUiState.Success -> {
                SuccessContent(
                    uiState = uiState,
                    onAddProvider = onAddProvider,
                    onEditProvider = onEditProvider,
                    onDeleteProvider = onDeleteProvider,
                    onSetActiveProvider = onSetActiveProvider,
                    onTestConnection = onTestConnection,
                    onSystemPromptChange = onSystemPromptChange,
                    onThemeModeChange = onThemeModeChange,
                    onThemePaletteChange = onThemePaletteChange,
                    onChatBubbleStyleChange = onChatBubbleStyleChange,
                    onPlainRepliesChange = onPlainRepliesChange,
                    onChatSummariesChange = onChatSummariesChange,
                    onGlassControlsChange = onGlassControlsChange,
                    onControlShapeStyleChange = onControlShapeStyleChange,
                    onDynamicColorChange = onDynamicColorChange,
                    onPitchBlackChange = onPitchBlackChange,
                    onNeuralExpressiveChange = onNeuralExpressiveChange,
                    onHapticsChange = onHapticsChange,
                    onFontSizeScaleChange = onFontSizeScaleChange,
                    onNotificationsChange = onNotificationsChange,
                    onBeautifulModelNamesChange = onBeautifulModelNamesChange,
                    onAiGeneratedTitlesChange = onAiGeneratedTitlesChange,
                    onPreferOnDeviceTitleModelChange = onPreferOnDeviceTitleModelChange,
                    onTitleGenerationModelChange = onTitleGenerationModelChange,
                    titleModelPickerState = titleModelPickerState,
                    onLoadTitleGenerationModels = onLoadTitleGenerationModels,
                    onDefaultImageGenerationModelChange = onDefaultImageGenerationModelChange,
                    onDefaultImageOutputFormatChange = onDefaultImageOutputFormatChange,
                    onRememberLastModelChange = onRememberLastModelChange,
                    onAlwaysShowThinkingChange = onAlwaysShowThinkingChange,
                    onShowTokenCounterChange = onShowTokenCounterChange,
                    onAutoArchiveConnectionChecksChange = onAutoArchiveConnectionChecksChange,
                    onReferenceSavedMemoriesChange = onReferenceSavedMemoriesChange,
                    onReferenceChatHistoryChange = onReferenceChatHistoryChange,
                    onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                    onCheckForUpdates = onCheckForUpdates,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onCancelDownload = onCancelDownload,
                    onSkipVersion = onSkipVersion,
                    onAssistantEnabledChange = onAssistantEnabledChange,
                    onAssistantVoiceChange = onAssistantVoiceChange,
                    onAssistantTtsChange = onAssistantTtsChange,
                    assistantBinding = assistantBinding,
                    onReconnectAssistant = onReconnectAssistant,
                    onWebSearchEnabledChange = onWebSearchEnabledChange,
                    onWebSearchProviderChange = onWebSearchProviderChange,
                    onExaApiKeyChange = onExaApiKeyChange,
                    onSearxngBaseUrlChange = onSearxngBaseUrlChange,
                    onWebSearchMaxResultsChange = onWebSearchMaxResultsChange,
                    onPurchaseRemoveAds = onPurchaseRemoveAds,
                    onWatchRewardedAd = onWatchRewardedAd,
                    onRestorePurchases = onRestorePurchases,
                    onCreateBackup = onCreateBackup,
                    onRestoreBackup = onRestoreBackup,
                    onNavigateToInteractionSettings = onNavigateToInteractionSettings,
                    onNavigateToModelAssignments = onNavigateToModelAssignments,
                    onNavigateToOnDeviceModels = onNavigateToOnDeviceModels,
                    onNavigateToMemories = onNavigateToMemories
                )
            }
            is SettingsUiState.Error -> {
                LoadErrorContent(
                    title = "Settings could not be loaded",
                    message = "Something went wrong while reading your preferences",
                    onRetry = onRetry
                )
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(
            modifier = Modifier.size(ExpressiveSizes.IndicatorHero),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SuccessContent(
    uiState: SettingsUiState.Success,
    onAddProvider: () -> Unit,
    onEditProvider: (Provider) -> Unit,
    onDeleteProvider: (Provider) -> Unit,
    onSetActiveProvider: (String) -> Unit,
    onTestConnection: (String) -> Unit,
    onSystemPromptChange: (String) -> Unit,
    onThemeModeChange: (AppPreferences.ThemeMode) -> Unit,
    onThemePaletteChange: (AppPreferences.ThemePalette) -> Unit,
    onChatBubbleStyleChange: (AppPreferences.ChatBubbleStyle) -> Unit,
    onPlainRepliesChange: (Boolean) -> Unit,
    onChatSummariesChange: (Boolean) -> Unit,
    onGlassControlsChange: (Boolean) -> Unit,
    onControlShapeStyleChange: (AppPreferences.ControlShapeStyle) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onPitchBlackChange: (Boolean) -> Unit,
    onNeuralExpressiveChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onFontSizeScaleChange: (Float) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onBeautifulModelNamesChange: (Boolean) -> Unit,
    onAiGeneratedTitlesChange: (Boolean) -> Unit,
    onPreferOnDeviceTitleModelChange: (Boolean) -> Unit,
    onTitleGenerationModelChange: (String) -> Unit,
    titleModelPickerState: TitleModelPickerState,
    onLoadTitleGenerationModels: () -> Unit,
    onDefaultImageGenerationModelChange: (String) -> Unit,
    onDefaultImageOutputFormatChange: (String) -> Unit,
    onRememberLastModelChange: (Boolean) -> Unit,
    onAlwaysShowThinkingChange: (Boolean) -> Unit,
    onShowTokenCounterChange: (Boolean) -> Unit,
    onAutoArchiveConnectionChecksChange: (Boolean) -> Unit,
    onReferenceSavedMemoriesChange: (Boolean) -> Unit,
    onReferenceChatHistoryChange: (Boolean) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (AppUpdate) -> Unit,
    onInstallUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: () -> Unit,
    onAssistantEnabledChange: (Boolean) -> Unit,
    onAssistantVoiceChange: (Boolean) -> Unit,
    onAssistantTtsChange: (Boolean) -> Unit,
    assistantBinding: AssistantBindingStatus,
    onReconnectAssistant: () -> Unit,
    onWebSearchEnabledChange: (Boolean) -> Unit,
    onWebSearchProviderChange: (String) -> Unit,
    onExaApiKeyChange: (String) -> Unit,
    onSearxngBaseUrlChange: (String) -> Unit,
    onWebSearchMaxResultsChange: (Int) -> Unit,
    onPurchaseRemoveAds: () -> Unit,
    onWatchRewardedAd: () -> Unit,
    onRestorePurchases: () -> Unit,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onNavigateToInteractionSettings: () -> Unit,
    onNavigateToModelAssignments: () -> Unit,
    onNavigateToOnDeviceModels: () -> Unit,
    onNavigateToMemories: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .testTag("settings-content")
            .fillMaxSize()
            .imePadding()
            .animateContentSize(
                animationSpec = ExpressiveMotion.Spatial.contentSize()
            ),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            // Clear the floating navigation pill, also above a 3-button navigation bar.
            bottom = listBottomClearance()
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Providers Section
        item {
            SettingsSectionHeader(
                title = "AI providers",
                icon = Icons.Outlined.Cloud,
                supporting = stringResource(R.string.settings_section_providers_supporting)
            )
        }

        items(
            items = uiState.providers,
            key = { it.provider.id }
        ) { providerItem ->
            ProviderCard(
                providerItem = providerItem,
                onActivate = { onSetActiveProvider(providerItem.provider.id) },
                onEdit = { onEditProvider(providerItem.provider) },
                onDelete = { onDeleteProvider(providerItem.provider) },
                onTestConnection = { onTestConnection(providerItem.provider.id) },
                modifier = Modifier.animateItem(
                    fadeInSpec = ExpressiveMotion.ListItem.FadeIn,
                    fadeOutSpec = ExpressiveMotion.ListItem.FadeOut,
                    placementSpec = ExpressiveMotion.ListItem.Placement
                )
            )
        }

        item {
            AddProviderButton(onClick = onAddProvider)
        }

        item {
            SettingsGroup {
                SettingsNavRow(
                    index = 0,
                    count = 2,
                    title = "On-device models",
                    icon = Icons.Outlined.Memory,
                    supporting = "Download, refresh, and delete local Gemma/Qwen models and Gemini Nano",
                    onClick = onNavigateToOnDeviceModels
                )
                SettingsNavRow(
                    index = 1,
                    count = 2,
                    title = "Model assignments",
                    icon = Icons.Outlined.AutoAwesome,
                    supporting = "Pick on-device or cloud models for titles, memories and images",
                    onClick = onNavigateToModelAssignments
                )
            }
        }

        // Premium & Ads Section
        item {
            SettingsSectionHeader(
                title = "Premium & ads",
                icon = Icons.Outlined.AutoAwesome,
                supporting = stringResource(R.string.settings_section_premium_supporting)
            )
        }

        item {
            MonetizationSection(
                premiumState = uiState.premiumState,
                onPurchaseRemoveAds = onPurchaseRemoveAds,
                onWatchRewardedAd = onWatchRewardedAd,
                onRestorePurchases = onRestorePurchases
            )
        }

        // Appearance Section
        item {
            SettingsSectionHeader(
                title = "Appearance",
                icon = Icons.Outlined.Palette,
                supporting = stringResource(R.string.settings_section_appearance_supporting)
            )
        }

        item {
            ThemeModeSelector(
                selectedMode = uiState.themeMode,
                onModeSelected = onThemeModeChange
            )
        }

        item {
            ColorPaletteSelector(
                selectedPalette = uiState.themePalette,
                dynamicColorEnabled = uiState.dynamicColorEnabled && uiState.isDynamicColorSupported,
                onPaletteSelected = onThemePaletteChange
            )
        }

        item {
            ChatBubbleStyleSelector(
                selectedStyle = uiState.chatBubbleStyle,
                onStyleSelected = onChatBubbleStyleChange
            )
        }

        item {
            SettingsGroup {
                val rows = if (GlassSupported) 3 else 2
                SettingsToggleRow(
                    index = 0,
                    count = rows,
                    title = "Replies without bubbles",
                    supporting = "Only your messages sit in a bubble",
                    icon = Icons.AutoMirrored.Outlined.Chat,
                    checked = uiState.plainReplies,
                    onCheckedChange = onPlainRepliesChange
                )
                SettingsToggleRow(
                    index = 1,
                    count = rows,
                    title = "Chat summaries",
                    supporting = "One line in the chat list about each chat",
                    icon = Icons.AutoMirrored.Outlined.Notes,
                    checked = uiState.chatSummaries,
                    onCheckedChange = onChatSummariesChange
                )
                if (GlassSupported) {
                    SettingsToggleRow(
                        index = 2,
                        count = rows,
                        title = "Glass controls",
                        supporting = "See-through bottom bar, message box and buttons",
                        icon = Icons.Outlined.WaterDrop,
                        checked = uiState.glassControls,
                        onCheckedChange = onGlassControlsChange
                    )
                }
            }
        }

        item {
            ControlShapeStyleSelector(
                selectedStyle = uiState.controlShapeStyle,
                onStyleSelected = onControlShapeStyleChange
            )
        }

        item {
            SettingsGroup {
                SettingsNavRow(
                    index = 0,
                    count = 1,
                    title = "Interaction & motion",
                    icon = Icons.Outlined.Vibration,
                    supporting = "Per-component haptics, button shapes, and expressive motion controls",
                    onClick = onNavigateToInteractionSettings
                )
            }
        }

        // Surface toggles: dynamic colour (Android 12+ only), pitch black (hidden in
        // light mode) and the assistant particle field. Indices are derived from the
        // conditions so the segmented first/middle/last shapes stay correct.
        item {
            val showDynamicColor = uiState.isDynamicColorSupported
            val showPitchBlack = uiState.themeMode != AppPreferences.ThemeMode.LIGHT
            val rowCount = 1 + (if (showDynamicColor) 1 else 0) + (if (showPitchBlack) 1 else 0)
            val pitchBlackIndex = if (showDynamicColor) 1 else 0
            SettingsGroup {
                if (showDynamicColor) {
                    SettingsToggleRow(
                        index = 0,
                        count = rowCount,
                        title = "Dynamic color",
                        supporting = "Use colors from your wallpaper",
                        icon = Icons.Outlined.Palette,
                        checked = uiState.dynamicColorEnabled,
                        onCheckedChange = onDynamicColorChange
                    )
                }
                if (showPitchBlack) {
                    SettingsToggleRow(
                        index = pitchBlackIndex,
                        count = rowCount,
                        title = "Pitch black dark mode",
                        supporting = "Uses true black surfaces in dark mode for OLED screens",
                        icon = Icons.Outlined.DarkMode,
                        checked = uiState.pitchBlackDark,
                        onCheckedChange = onPitchBlackChange,
                        modifier = Modifier.testTag("pitch-black-toggle"),
                        switchModifier = Modifier.testTag("pitch-black-switch")
                    )
                }
                SettingsToggleRow(
                    index = rowCount - 1,
                    count = rowCount,
                    title = "Neural expressive edges",
                    supporting = "Drifting particle field around the floating assistant card",
                    icon = Icons.Outlined.AutoAwesome,
                    checked = uiState.neuralExpressive,
                    onCheckedChange = onNeuralExpressiveChange,
                    modifier = Modifier.testTag("neural-expressive-toggle"),
                    switchModifier = Modifier.testTag("neural-expressive-switch")
                )
            }
        }

        // Font Size Selector
        item {
            FontSizeSelector(
                selectedScale = uiState.fontSizeScale,
                onScaleSelected = onFontSizeScaleChange
            )
        }

        // Feedback toggles
        item {
            val activeProvider = uiState.providers.find { it.provider.isActive }?.provider
            SettingsGroup {
                SettingsToggleRow(
                    index = 0,
                    count = 3,
                    title = "Haptic feedback",
                    supporting = "Vibrate on interactions",
                    icon = Icons.Outlined.Vibration,
                    checked = uiState.hapticsEnabled,
                    onCheckedChange = onHapticsChange
                )
                SettingsToggleRow(
                    index = 1,
                    count = 3,
                    title = "Notifications",
                    supporting = "Show agent updates when app is in background",
                    icon = Icons.Outlined.Notifications,
                    checked = uiState.notificationsEnabled,
                    onCheckedChange = onNotificationsChange
                )
                SettingsToggleRow(
                    index = 2,
                    count = 3,
                    title = "Beautiful model names",
                    supporting = if (activeProvider != null) {
                        "Using ${activeProvider.name} • Tap to filter by provider"
                    } else {
                        "Format model names into readable badges"
                    },
                    icon = Icons.Outlined.AutoAwesome,
                    checked = uiState.beautifulModelNamesEnabled,
                    onCheckedChange = onBeautifulModelNamesChange
                )
            }
        }

        // Chat Section
        item {
            SettingsSectionHeader(
                title = "Chat",
                icon = Icons.AutoMirrored.Outlined.Chat,
                supporting = stringResource(R.string.settings_section_chat_supporting)
            )
        }

        item {
            SettingsGroup {
                SettingsToggleRow(
                    index = 0,
                    count = 4,
                    title = "Remember last model",
                    supporting = "New chats use your last selected model",
                    icon = Icons.Outlined.History,
                    checked = uiState.rememberLastModelEnabled,
                    onCheckedChange = onRememberLastModelChange
                )
                SettingsToggleRow(
                    index = 1,
                    count = 4,
                    title = "Always show thinking",
                    supporting = "Show model reasoning content by default",
                    icon = Icons.Outlined.Psychology,
                    checked = uiState.alwaysShowThinking,
                    onCheckedChange = onAlwaysShowThinkingChange
                )
                SettingsToggleRow(
                    index = 2,
                    count = 4,
                    title = "Token counter",
                    supporting = "Show word and estimated token count while typing",
                    icon = Icons.Outlined.Numbers,
                    checked = uiState.showTokenCounter,
                    onCheckedChange = onShowTokenCounterChange
                )
                SettingsToggleRow(
                    index = 3,
                    count = 4,
                    title = "Auto-archive test chats",
                    supporting = "Move \"u up?\", \"test\" and \"hello?\" check-ins to Archived",
                    icon = Icons.Outlined.Archive,
                    checked = uiState.autoArchiveConnectionChecks,
                    onCheckedChange = onAutoArchiveConnectionChecksChange
                )
            }
        }

        // Data Section
        item {
            SettingsSectionHeader(
                title = "Data",
                icon = Icons.Outlined.Storage,
                supporting = stringResource(R.string.settings_section_data_supporting)
            )
        }

        item {
            SettingsGroup {
                SettingsNavRow(
                    index = 0,
                    count = 3,
                    title = "Memories",
                    icon = Icons.Outlined.Memory,
                    supporting = "Review saved memories and what MaterialChat knows about you",
                    onClick = onNavigateToMemories
                )
                SettingsToggleRow(
                    index = 1,
                    count = 3,
                    title = "Reference saved memories",
                    supporting = "Save and recall facts and preferences you share",
                    icon = Icons.Outlined.AutoAwesome,
                    checked = uiState.referenceSavedMemories,
                    onCheckedChange = onReferenceSavedMemoriesChange
                )
                SettingsToggleRow(
                    index = 2,
                    count = 3,
                    title = "Reference chat history",
                    supporting = "Let cloud models use your recent chats and an \"About you\" summary",
                    icon = Icons.Outlined.History,
                    checked = uiState.referenceChatHistory,
                    onCheckedChange = onReferenceChatHistoryChange
                )
            }
        }

        item {
            BackupRestoreSection(
                onCreateBackup = onCreateBackup,
                onRestoreBackup = onRestoreBackup
            )
        }

        // Web Search Section
        item {
            SettingsSectionHeader(
                title = "Web search",
                icon = Icons.Outlined.Language,
                supporting = stringResource(R.string.settings_section_web_search_supporting)
            )
        }

        item {
            WebSearchSection(
                webSearchEnabled = uiState.webSearchEnabled,
                webSearchProvider = uiState.webSearchProvider,
                exaApiKeyConfigured = uiState.exaApiKeyConfigured,
                searxngBaseUrl = uiState.searxngBaseUrl,
                webSearchMaxResults = uiState.webSearchMaxResults,
                onWebSearchEnabledChange = onWebSearchEnabledChange,
                onWebSearchProviderChange = onWebSearchProviderChange,
                onExaApiKeyChange = onExaApiKeyChange,
                onSearxngBaseUrlChange = onSearxngBaseUrlChange,
                onWebSearchMaxResultsChange = onWebSearchMaxResultsChange
            )
        }

        // Assistant Section
        item {
            SettingsSectionHeader(
                title = "Assistant",
                icon = Icons.Outlined.SmartToy,
                supporting = stringResource(R.string.settings_section_assistant_supporting)
            )
        }

        item {
            AssistantSection(
                assistantEnabled = uiState.assistantEnabled,
                voiceEnabled = uiState.assistantVoiceEnabled,
                ttsEnabled = uiState.assistantTtsEnabled,
                binding = assistantBinding,
                onAssistantEnabledChange = onAssistantEnabledChange,
                onVoiceEnabledChange = onAssistantVoiceChange,
                onTtsEnabledChange = onAssistantTtsChange,
                onReconnectAssistant = onReconnectAssistant
            )
            AssistantVoiceSettingsPanel()
            AssistantScreenContextSettingsPanel()
        }

        // System Prompt Section
        item {
            SettingsSectionHeader(
                title = "System prompt",
                icon = Icons.Outlined.Description,
                supporting = stringResource(R.string.settings_section_system_prompt_supporting)
            )
        }

        item {
            SystemPromptField(
                currentPrompt = uiState.systemPrompt,
                onPromptChange = onSystemPromptChange
            )
        }

        // About & Updates Section
        item {
            SettingsSectionHeader(
                title = if (BuildConfig.EXTERNAL_UPDATES_ENABLED) {
                    "About & updates"
                } else {
                    "About"
                },
                icon = Icons.Outlined.Info,
                supporting = stringResource(R.string.settings_section_about_supporting)
            )
        }

        item {
            AboutSection(
                appVersion = uiState.appVersion,
                autoCheckUpdates = uiState.autoCheckUpdates,
                updateState = uiState.updateState,
                onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                onCheckForUpdates = onCheckForUpdates,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onCancelDownload = onCancelDownload,
                onSkipVersion = onSkipVersion
            )
        }

        // Bottom padding for floating toolbar clearance
        item {
            Spacer(modifier = Modifier.height(88.dp))
        }
    }
}

@Composable
private fun AddProviderButton(onClick: () -> Unit) {
    ExpressiveButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        text = "Add provider",
        leadingIcon = Icons.Default.Add,
        style = ExpressiveButtonStyle.Outlined
    )
}

@Composable
private fun BackupRestoreSection(
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Encrypted backup & restore",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Save chats to any folder or Google Drive via the system picker. Images and API keys are not included.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExpressiveButton(
                    onClick = onCreateBackup,
                    modifier = Modifier.weight(1f),
                    text = "Back up",
                    leadingIcon = Icons.Outlined.SystemUpdate,
                    style = ExpressiveButtonStyle.Filled
                )
                ExpressiveButton(
                    onClick = onRestoreBackup,
                    modifier = Modifier.weight(1f),
                    text = "Restore",
                    leadingIcon = Icons.Outlined.Refresh,
                    style = ExpressiveButtonStyle.Outlined
                )
            }
        }
    }
}

@Composable
private fun MonetizationSection(
    premiumState: PremiumState,
    onPurchaseRemoveAds: () -> Unit,
    onWatchRewardedAd: () -> Unit,
    onRestorePurchases: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PremiumStatusCard(
            premiumState = premiumState,
            onRestorePurchases = onRestorePurchases
        )

        if (premiumState.adsEnabled && !premiumState.hasLifetimeAdFree) {
            RemoveAdsCard(
                premiumState = premiumState,
                onPurchaseRemoveAds = onPurchaseRemoveAds
            )

            RewardedPremiumCard(
                premiumState = premiumState,
                onWatchRewardedAd = onWatchRewardedAd
            )

        }
    }
}

@Composable
private fun PremiumStatusCard(
    premiumState: PremiumState,
    onRestorePurchases: () -> Unit
) {
    val title = when {
        !premiumState.adsEnabled -> "Ad-free build"
        premiumState.hasLifetimeAdFree -> "Premium active"
        premiumState.hasRewardedPremium -> "24-hour premium active"
        else -> "Free with ads"
    }
    val description = when {
        !premiumState.adsEnabled -> "Ads are disabled in this build."
        premiumState.hasLifetimeAdFree -> "Lifetime ad-free is enabled for this Google Play account."
        premiumState.hasRewardedPremium -> "Ads are hidden for ${formatPremiumRemaining(premiumState.rewardedPremiumRemainingMillis)}."
        else -> "Small banner ads help support ongoing development."
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (premiumState.isAdFree) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            contentColor = if (premiumState.isAdFree) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
        shape = ExpressiveShapes.Card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = if (premiumState.isAdFree) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (premiumState.isAdFree) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (premiumState.isAdFree) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (premiumState.adsEnabled) {
                ExpressiveButton(
                    onClick = onRestorePurchases,
                    text = "Restore",
                    style = ExpressiveButtonStyle.Text
                )
            }
        }
    }
}

@Composable
private fun RemoveAdsCard(
    premiumState: PremiumState,
    onPurchaseRemoveAds: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Remove ads forever",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "One-time Google Play purchase for this Play Store build.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            ExpressiveButton(
                onClick = onPurchaseRemoveAds,
                enabled = premiumState.billingReady && !premiumState.isPurchaseInProgress,
                text = when {
                    premiumState.isPurchaseInProgress -> "Opening purchase…"
                    premiumState.removeAdsPrice != null -> "Remove ads • ${premiumState.removeAdsPrice}"
                    premiumState.billingReady -> "Remove ads"
                    else -> "Loading price…"
                },
                style = ExpressiveButtonStyle.Filled,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RewardedPremiumCard(
    premiumState: PremiumState,
    onWatchRewardedAd: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "24-hour premium",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "Watch one rewarded video to hide ads for 24 hours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            ExpressiveButton(
                onClick = onWatchRewardedAd,
                enabled = premiumState.rewardedAdReady && !premiumState.isRewardedAdLoading,
                text = when {
                    premiumState.isRewardedAdLoading -> "Loading ad…"
                    premiumState.rewardedAdReady && premiumState.hasRewardedPremium -> "Extend by 24 hours"
                    premiumState.rewardedAdReady -> "Watch ad"
                    else -> "Ad loading…"
                },
                style = ExpressiveButtonStyle.FilledTonal,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun formatPremiumRemaining(remainingMillis: Long): String {
    val totalMinutes = (remainingMillis / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) {
        "${hours}h ${minutes}m"
    } else {
        "${minutes}m"
    }
}

@Composable
private fun ThemeModeSelector(
    selectedMode: AppPreferences.ThemeMode,
    onModeSelected: (AppPreferences.ThemeMode) -> Unit
) {
    val haptics = rememberHapticFeedback()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "Theme",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingsChoiceGroup(
                options = AppPreferences.ThemeMode.entries,
                selected = selectedMode,
                onSelect = { mode ->
                    haptics.perform(HapticPattern.CLICK)
                    onModeSelected(mode)
                },
                label = { mode -> mode.name.lowercase().replaceFirstChar { it.uppercase() } },
                icon = { mode ->
                    when (mode) {
                        AppPreferences.ThemeMode.SYSTEM -> Icons.Outlined.SettingsSystemDaydream
                        AppPreferences.ThemeMode.LIGHT -> Icons.Outlined.LightMode
                        AppPreferences.ThemeMode.DARK -> Icons.Outlined.DarkMode
                    }
                }
            )
        }
    }
}

@Composable
private fun ColorPaletteSelector(
    selectedPalette: AppPreferences.ThemePalette,
    dynamicColorEnabled: Boolean,
    onPaletteSelected: (AppPreferences.ThemePalette) -> Unit
) {
    val haptics = rememberHapticFeedback()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Material palette & appearance",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (dynamicColorEnabled) {
                            "Dynamic color is on; palettes are used when it is unavailable"
                        } else {
                            "Choose a Material 3 palette"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                modifier = Modifier.testTag("appearance-palettes"),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(AppPreferences.ThemePalette.entries, key = { it }) { palette ->
                    val selected = selectedPalette == palette
                    Surface(
                        onClick = {
                            haptics.perform(HapticPattern.CLICK)
                            onPaletteSelected(palette)
                        },
                        shape = if (selected) ExpressiveShapes.Card else ExpressiveShapes.DisclosurePanel,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                        tonalElevation = if (selected) 4.dp else 1.dp,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 56.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(MaterialChatThemePalettes.previewColor(palette))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(MaterialChatThemePalettes.previewSecondaryColor(palette))
                                )
                            }
                            Text(
                                text = palette.prettyName(),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleStyleSelector(
    selectedStyle: AppPreferences.ChatBubbleStyle,
    onStyleSelected: (AppPreferences.ChatBubbleStyle) -> Unit
) {
    val haptics = rememberHapticFeedback()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chat bubble shape",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Pick a Material 3 bubble geometry",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(AppPreferences.ChatBubbleStyle.entries, key = { it }) { style ->
                    val selected = selectedStyle == style
                    Surface(
                        onClick = {
                            haptics.perform(HapticPattern.MORPH_TRANSITION)
                            onStyleSelected(style)
                        },
                        shape = if (selected) ExpressiveShapes.Card else ExpressiveShapes.DisclosurePanel,
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                        tonalElevation = if (selected) 4.dp else 1.dp,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .width(128.dp)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.size(width = 52.dp, height = 24.dp),
                                    shape = previewBubbleShape(style, isUser = false),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                                ) {}
                                Surface(
                                    modifier = Modifier.size(width = 48.dp, height = 24.dp),
                                    shape = previewBubbleShape(style, isUser = true),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {}
                            }
                            Text(
                                text = style.prettyName(),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlShapeStyleSelector(
    selectedStyle: AppPreferences.ControlShapeStyle,
    onStyleSelected: (AppPreferences.ControlShapeStyle) -> Unit
) {
    val haptics = rememberHapticFeedback()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Control shape intensity",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose how playful buttons and controls feel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(AppPreferences.ControlShapeStyle.entries, key = { it }) { style ->
                    val selected = selectedStyle == style
                    Surface(
                        onClick = {
                            haptics.perform(HapticPattern.MORPH_TRANSITION)
                            onStyleSelected(style)
                        },
                        shape = if (selected) ExpressiveShapes.Card else ExpressiveShapes.DisclosurePanel,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                        tonalElevation = if (selected) 4.dp else 1.dp,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 56.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .width(124.dp)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ShapePreviewDot(style, ExpressiveShapeToken.Cookie, selected)
                                ShapePreviewDot(style, ExpressiveShapeToken.Flower, false)
                            }
                            Text(
                                text = style.prettyName(),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapePreviewDot(
    style: AppPreferences.ControlShapeStyle,
    token: ExpressiveShapeToken,
    selected: Boolean
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(expressiveControlShape(token, pressed = false, style = style))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondaryContainer
            )
    )
}

private fun AppPreferences.ThemePalette.prettyName(): String {
    return name.lowercase().replaceFirstChar { it.uppercase() }
}

private fun AppPreferences.ChatBubbleStyle.prettyName(): String {
    return name.lowercase().replaceFirstChar { it.uppercase() }
}

private fun AppPreferences.ControlShapeStyle.prettyName(): String {
    return name.lowercase().replaceFirstChar { it.uppercase() }
}

/**
 * The bubble-style preview reads the theme's bubble radii record ([ExpressiveShapes.Bubble]),
 * the same table chat's `bubbleShapeFor` draws for a single (ungrouped) user or assistant bubble,
 * so the picker cannot show a shape the chat never renders (W6 cross-surface audit #1; W7 theme
 * H1). `EXPRESSIVE` is the theme's [MessageBubbleShapes] pair. No local radii table.
 */
private fun previewBubbleShape(
    style: AppPreferences.ChatBubbleStyle,
    isUser: Boolean
): Shape = when (style) {
    AppPreferences.ChatBubbleStyle.EXPRESSIVE ->
        if (isUser) MessageBubbleShapes.UserBubble else MessageBubbleShapes.AssistantBubble
    AppPreferences.ChatBubbleStyle.ROUNDED -> ExpressiveShapes.Bubble.Rounded
    AppPreferences.ChatBubbleStyle.COMPACT ->
        if (isUser) ExpressiveShapes.Bubble.Compact.User else ExpressiveShapes.Bubble.Compact.Assistant
    AppPreferences.ChatBubbleStyle.GEOMETRIC ->
        if (isUser) ExpressiveShapes.Bubble.Geometric.User else ExpressiveShapes.Bubble.Geometric.Assistant
}

@Composable
private fun FontSizeSelector(
    selectedScale: Float,
    onScaleSelected: (Float) -> Unit
) {
    val haptics = rememberHapticFeedback()
    var lastSegment by remember { mutableStateOf(-1) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.FormatSize,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chat font size",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Adjust text size in chat bubbles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Size labels above the slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "A",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "A",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // M3 Slider with discrete steps at the preset sizes.
            // SEGMENT_TICK fires when the thumb snaps to a new stop — the
            // classic expressive slider feel (12 stops across the range).
            ExpressiveSlider(
                value = selectedScale,
                onValueChange = {
                    val segment = ((it - 0.85f) / 0.55f * 11f).roundToInt()
                    if (segment != lastSegment) {
                        lastSegment = segment
                        haptics.perform(HapticPattern.SEGMENT_TICK)
                    }
                    onScaleSelected(it)
                },
                valueRange = 0.85f..1.4f,
                steps = 10,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            )

            // Step labels below the slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Small",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Default",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedScale in 0.97f..1.03f) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (selectedScale in 0.97f..1.03f) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal
                )
                Text(
                    text = "Large",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Preview text
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "The quick brown fox jumps over the lazy dog.",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = MaterialTheme.typography.bodyLarge.fontSize * selectedScale,
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * selectedScale
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun AiGeneratedTitlesToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Title,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "AI-generated titles",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Use AI to create meaningful chat titles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ExpressiveSwitch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun PreferOnDeviceTitleModelToggle(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Memory,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Native title generation",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Use the smallest downloaded on-device model before cloud title generation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ExpressiveSwitch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

/**
 * Parses the stored title generation model value.
 * Accepts two formats:
 *  - "providerId|modelId" (new) — use that provider explicitly
 *  - "modelId"            (legacy) — reuse the conversation's provider
 * Returns (providerId-or-null, modelId).
 */
private fun parseTitleModelStored(raw: String): Pair<String?, String> {
    if (raw.isBlank()) return null to ""
    val pipe = raw.indexOf('|')
    if (pipe < 0) return null to raw.trim()
    val p = raw.substring(0, pipe).trim()
    val m = raw.substring(pipe + 1).trim()
    return (p.ifBlank { null }) to m
}

@Composable
private fun TitleGenerationModelField(
    currentModel: String,
    providers: List<Provider>,
    pickerState: TitleModelPickerState,
    onLoadModels: () -> Unit,
    onModelChange: (String) -> Unit
) {
    val (currentProviderId, currentModelId) = remember(currentModel) {
        parseTitleModelStored(currentModel)
    }

    var manualMode by remember(currentModel) {
        // If we already have a stored bare model id (legacy) or the picker has no data yet,
        // default to dropdown mode. User can switch explicitly.
        mutableStateOf(false)
    }
    var manualText by remember(currentModel) { mutableStateOf(currentModelId) }
    var dropdownExpanded by remember { mutableStateOf(false) }

    // Kick off a one-shot load when this field first composes so the dropdown is populated.
    LaunchedEffect(Unit) {
        if (!pickerState.hasLoaded && !pickerState.isLoading) {
            onLoadModels()
        }
    }

    val allModels = remember(pickerState.modelsByProvider, providers) {
        providers.flatMap { p ->
            (pickerState.modelsByProvider[p.id] ?: emptyList()).map { m -> p to m }
        }
    }

    val selectedLabel = when {
        currentModel.isBlank() -> "Use the chat's model"
        currentProviderId != null -> {
            val provName = providers.firstOrNull { it.id == currentProviderId }?.name ?: currentProviderId
            "$provName · $currentModelId"
        }
        else -> currentModelId
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Title generation model",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Leave empty to use the chat's model",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onLoadModels() },
                    enabled = !pickerState.isLoading
                ) {
                    if (pickerState.isLoading) {
                        LoadingIndicator(modifier = Modifier.size(ExpressiveSizes.IndicatorInline))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh models"
                        )
                    }
                }
                IconButton(onClick = { manualMode = !manualMode }) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = if (manualMode) "Use dropdown" else "Enter manually"
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (manualMode) {
                // Free-text fallback. Saved as bare model id (uses conversation provider).
                OutlinedTextField(
                    value = manualText,
                    onValueChange = { manualText = it },
                    placeholder = {
                        Text(
                            text = "e.g., llama3.2:1b or gpt-4o-mini",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Manual entry uses the current chat's provider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    ExpressiveButton(
                        onClick = { onModelChange(manualText.trim()) },
                        enabled = manualText.trim() != currentModel,
                        text = "Save",
                        style = ExpressiveButtonStyle.FilledTonal
                    )
                }
            } else {
                // Dropdown mode: pick any model from any configured provider.
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable { dropdownExpanded = true },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Expand"
                            )
                        }
                    }
                    AppDropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false },
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                    ) {
                        // "Use the chat's model" option.
                        DropdownMenuItem(
                            text = { Text("Use the chat's model") },
                            onClick = {
                                dropdownExpanded = false
                                onModelChange("")
                            }
                        )
                        HorizontalDivider()

                        when {
                            pickerState.isLoading && allModels.isEmpty() -> {
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            LoadingIndicator(modifier = Modifier.size(ExpressiveSizes.IndicatorInline))
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text("Loading models…")
                                        }
                                    },
                                    onClick = {}
                                )
                            }
                            allModels.isEmpty() -> {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = if (pickerState.error != null)
                                                    "Could not fetch models"
                                                else "No models available",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            if (pickerState.error != null) {
                                                Text(
                                                    text = pickerState.error,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Tap the pencil icon to enter manually.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    },
                                    onClick = {
                                        dropdownExpanded = false
                                        manualMode = true
                                    }
                                )
                            }
                            else -> {
                                providers.forEach { provider ->
                                    val provModels = pickerState.modelsByProvider[provider.id].orEmpty()
                                    if (provModels.isEmpty()) return@forEach
                                    // Section header for provider
                                    DropdownMenuItem(
                                        enabled = false,
                                        text = {
                                            Text(
                                                text = provider.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {}
                                    )
                                    provModels.forEach { model ->
                                        val isSelected = currentProviderId == provider.id && currentModelId == model.id
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = model.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (isSelected)
                                                        MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                dropdownExpanded = false
                                                onModelChange("${provider.id}|${model.id}")
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (pickerState.error != null && allModels.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = pickerState.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DefaultImageGenerationModelField(
    currentModel: String,
    onModelChange: (String) -> Unit
) {
    var text by remember(currentModel) { mutableStateOf(currentModel) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Default image model",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Codex image quality model. Low, medium, and high are supported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppPreferences.SUPPORTED_IMAGE_GENERATION_MODELS.forEach { model ->
                    val tier = model.substringAfterLast('-').replaceFirstChar { it.uppercase() }
                    ExpressiveFilterChip(
                        selected = currentModel == model,
                        onClick = {
                            text = model
                            onModelChange(model)
                        },
                        label = { Text(tier) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = ExpressiveSizes.Target),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = text,
                onValueChange = { newValue -> text = newValue },
                placeholder = {
                    Text(
                        text = AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                ExpressiveButton(
                    onClick = { onModelChange(text) },
                    enabled = text != currentModel,
                    text = "Save",
                    style = ExpressiveButtonStyle.FilledTonal
                )
            }
        }
    }
}

@Composable
private fun DefaultImageOutputFormatField(
    currentFormat: String,
    onFormatChange: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(ExpressiveSizes.IconLarge)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Image output format",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Generated images are saved in this format",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppPreferences.SUPPORTED_IMAGE_OUTPUT_FORMATS.forEach { format ->
                    ExpressiveFilterChip(
                        selected = currentFormat == format,
                        onClick = { onFormatChange(format) },
                        label = { Text(format.uppercase()) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    description: String,
    passphrase: String,
    isBusy: Boolean,
    confirmText: String,
    onPassphraseChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        modifier = Modifier.dialogEntrance(),
        shape = ExpressiveShapes.Dialog,
        title = { Text(text = title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = onPassphraseChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy,
                    singleLine = true,
                    label = { Text("Backup password") },
                    supportingText = { Text("Minimum 8 characters. This password cannot be recovered.") },
                    visualTransformation = PasswordVisualTransformation()
                )
            }
        },
        confirmButton = {
            ExpressiveButton(
                onClick = onConfirm,
                enabled = passphrase.length >= 8 && !isBusy,
                text = confirmText,
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogActionColor()
            )
        },
        dismissButton = {
            ExpressiveButton(
                onClick = onDismiss,
                enabled = !isBusy,
                text = "Cancel",
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogActionColor()
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun RestoreBackupConfirmationDialog(
    preview: BackupPreview,
    isBusy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        modifier = Modifier.dialogEntrance(),
        shape = ExpressiveShapes.Dialog,
        title = { Text(text = "Restore backup?", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Backup from ${preview.appVersionName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = preview.summary.label(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Restore merges providers, custom personas, chats, messages, and bookmarks. Matching chats are replaced. API keys and images are not restored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            ExpressiveButton(
                onClick = onConfirm,
                enabled = !isBusy,
                text = "Restore",
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogActionColor()
            )
        },
        dismissButton = {
            ExpressiveButton(
                onClick = onDismiss,
                enabled = !isBusy,
                text = "Cancel",
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogActionColor()
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun DeleteProviderDialog(
    providerName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        shape = ExpressiveShapes.Dialog,
        title = {
            Text(
                text = "Delete provider",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = "Are you sure you want to delete \"$providerName\"? This action cannot be undone. Existing chats will remain but will show \"Provider deleted\".",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            ExpressiveButton(
                onClick = onConfirm,
                text = "Delete",
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogDestructiveColor()
            )
        },
        dismissButton = {
            ExpressiveButton(
                onClick = onDismiss,
                text = "Cancel",
                style = ExpressiveButtonStyle.Text,
                contentColor = MaterialTheme.colorScheme.dialogActionColor()
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun AboutSection(
    appVersion: String,
    autoCheckUpdates: Boolean,
    updateState: UpdateState,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (AppUpdate) -> Unit,
    onInstallUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // App Version Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            shape = ExpressiveShapes.Card
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(ExpressiveSizes.IconLarge)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "MaterialChat",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Version $appVersion",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        var showWhatsNew by rememberSaveable { mutableStateOf(false) }
        SettingsGroup {
            SettingsNavRow(
                index = 0,
                count = 1,
                title = "What\u2019s new",
                icon = Icons.Outlined.AutoAwesome,
                supporting = "See what changed in each version",
                onClick = { showWhatsNew = true }
            )
        }
        if (showWhatsNew) {
            val context = LocalContext.current
            val releases by produceState(emptyList<WhatsNewRelease>()) { value = WhatsNew.load(context) }
            if (releases.isNotEmpty()) {
                WhatsNewSheet(releases = releases, onDismiss = { showWhatsNew = false })
            }
        }

        if (!BuildConfig.EXTERNAL_UPDATES_ENABLED) return@Column

        // Auto-check for updates toggle
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            shape = ExpressiveShapes.Card
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(ExpressiveSizes.IconLarge)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Auto-check for updates",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Check for updates on startup",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                ExpressiveSwitch(
                    checked = autoCheckUpdates,
                    onCheckedChange = onAutoCheckUpdatesChange
                )
            }
        }

        // Check for updates button with status
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            shape = ExpressiveShapes.Card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(ExpressiveSizes.IconLarge)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Check for updates",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = getUpdateStatusText(updateState),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    when (updateState) {
                        is UpdateState.Checking -> {
                            LoadingIndicator(
                                modifier = Modifier.size(ExpressiveSizes.IndicatorInline),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        is UpdateState.Downloading -> {
                            LoadingIndicator(
                                modifier = Modifier.size(ExpressiveSizes.IndicatorInline),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        else -> {
                            com.materialchat.ui.components.ExpressiveButton(
                                onClick = onCheckForUpdates,
                                text = "Check",
                                style = com.materialchat.ui.components.ExpressiveButtonStyle.Outlined,
                                enabled = updateState !is UpdateState.Installing
                            )
                        }
                    }
                }

                // Show actions based on update state
                when (updateState) {
                    is UpdateState.Available -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpressiveButton(
                                onClick = onSkipVersion,
                                text = "Skip version",
                                style = ExpressiveButtonStyle.Text
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            com.materialchat.ui.components.ExpressiveButton(
                                onClick = { onDownloadUpdate(updateState.update) },
                                text = "Download v${updateState.update.versionName}",
                                style = com.materialchat.ui.components.ExpressiveButtonStyle.Outlined
                            )
                        }
                    }
                    is UpdateState.Downloading -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            ExpressiveButton(
                                onClick = onCancelDownload,
                                text = "Cancel",
                                style = ExpressiveButtonStyle.Text
                            )
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            com.materialchat.ui.components.ExpressiveButton(
                                onClick = onInstallUpdate,
                                text = "Install now",
                                style = com.materialchat.ui.components.ExpressiveButtonStyle.Outlined
                            )
                        }
                    }
                    is UpdateState.Error -> {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> { /* No additional UI */ }
                }
            }
        }
    }
}

private fun getUpdateStatusText(state: UpdateState): String {
    return when (state) {
        is UpdateState.Idle -> "Tap to check for updates"
        is UpdateState.Checking -> "Checking…"
        is UpdateState.Available -> "Update available: v${state.update.versionName}"
        is UpdateState.UpToDate -> "You're up to date"
        is UpdateState.Downloading -> "Downloading… ${(state.progress * 100).toInt()}%"
        is UpdateState.ReadyToInstall -> "Ready to install v${state.update.versionName}"
        is UpdateState.Installing -> "Installing…"
        is UpdateState.Error -> "Error checking for updates"
    }
}

@Composable
private fun AssistantSection(
    assistantEnabled: Boolean,
    voiceEnabled: Boolean,
    ttsEnabled: Boolean,
    binding: AssistantBindingStatus,
    onAssistantEnabledChange: (Boolean) -> Unit,
    onVoiceEnabledChange: (Boolean) -> Unit,
    onTtsEnabledChange: (Boolean) -> Unit,
    onReconnectAssistant: () -> Unit
) {
    val context = LocalContext.current

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Android can drop its binding to the assistant service when the app is
        // updated. The assistant then looks like it vanished until the user
        // re-selects it, so surface that state instead of silently doing nothing.
        if (binding == AssistantBindingStatus.NeedsReconnect) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("assistant-reconnect-card"),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                shape = ExpressiveShapes.Card
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Assistant not connected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Android stopped routing the assistant gesture to MaterialChat, " +
                                "usually after an update. Re-select it to reconnect.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    ExpressiveButton(
                        onClick = onReconnectAssistant,
                        text = "Reconnect",
                        style = ExpressiveButtonStyle.Filled
                    )
                }
            }
        }

        // Assistant toggles: one segmented group of three. The two dependent rows stay in
        // place and are disabled while the assistant is off (W8 part 2): the group's shape no
        // longer reflows on the parent toggle, and the user can see what turning it on unlocks.
        SettingsGroup {
            SettingsToggleRow(
                index = 0,
                count = 3,
                title = "System assistant",
                supporting = "Replace default assistant on your device",
                icon = Icons.Outlined.SmartToy,
                checked = assistantEnabled,
                onCheckedChange = onAssistantEnabledChange
            )
            SettingsToggleRow(
                index = 1,
                count = 3,
                title = "Voice input",
                supporting = "Use microphone for voice queries",
                icon = Icons.Outlined.Mic,
                checked = voiceEnabled,
                onCheckedChange = onVoiceEnabledChange,
                enabled = assistantEnabled
            )
            SettingsToggleRow(
                index = 2,
                count = 3,
                title = "Read aloud",
                supporting = "Use text-to-speech for responses",
                icon = Icons.Outlined.RecordVoiceOver,
                checked = ttsEnabled,
                onCheckedChange = onTtsEnabledChange,
                enabled = assistantEnabled
            )
        }

        // Set as Default Assistant button
        if (assistantEnabled) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                ),
                shape = ExpressiveShapes.Card
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Set as default assistant",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Open system settings to select MaterialChat",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ExpressiveButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                            context.startActivity(intent)
                        },
                        text = "Open",
                        style = ExpressiveButtonStyle.Outlined
                    )
                }
            }
        }
    }
}

@Composable
private fun WebSearchSection(
    webSearchEnabled: Boolean,
    webSearchProvider: String,
    exaApiKeyConfigured: Boolean,
    searxngBaseUrl: String,
    webSearchMaxResults: Int,
    onWebSearchEnabledChange: (Boolean) -> Unit,
    onWebSearchProviderChange: (String) -> Unit,
    onExaApiKeyChange: (String) -> Unit,
    onSearxngBaseUrlChange: (String) -> Unit,
    onWebSearchMaxResultsChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = ExpressiveShapes.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .animateContentSize(
                    animationSpec = ExpressiveMotion.Spatial.contentSize()
                )
        ) {
            // Enable toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(ExpressiveSizes.IconLarge)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Web search",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Search the web before each message",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                ExpressiveSwitch(
                    checked = webSearchEnabled,
                    onCheckedChange = onWebSearchEnabledChange
                )
            }

            // Expanded settings when enabled
            if (webSearchEnabled) {
                Spacer(modifier = Modifier.height(16.dp))

                // Provider selection
                Text(
                    text = "Search provider",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SettingsChoiceGroup(
                    options = WEB_SEARCH_PROVIDERS,
                    selected = webSearchProvider,
                    onSelect = onWebSearchProviderChange,
                    label = { provider ->
                        when (provider) {
                            "EXA" -> "Exa"
                            "SEARXNG" -> "SearXNG"
                            else -> "Native"
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Provider-specific fields
                when (webSearchProvider) {
                    "EXA" -> {
                        var apiKeyText by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = { apiKeyText = it },
                            label = {
                                Text(
                                    if (exaApiKeyConfigured) "Exa API key (configured)"
                                    else "Exa API key"
                                )
                            },
                            placeholder = { Text("Enter your Exa API key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium
                        )
                        if (apiKeyText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            ExpressiveButton(
                                onClick = {
                                    onExaApiKeyChange(apiKeyText)
                                    apiKeyText = ""
                                },
                                text = "Save API key",
                                style = ExpressiveButtonStyle.FilledTonal
                            )
                        }
                    }
                    "SEARXNG" -> {
                        var urlText by remember(searxngBaseUrl) { mutableStateOf(searxngBaseUrl) }
                        OutlinedTextField(
                            value = urlText,
                            onValueChange = {
                                urlText = it
                                onSearxngBaseUrlChange(it)
                            },
                            label = { Text("SearXNG base URL") },
                            placeholder = { Text("https://searx.be") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium
                        )
                    }
                    "NATIVE" -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ExpressiveShapes.DisclosurePanel,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.58f),
                            // Gated as HomeSettingsSlot.SearchNativeNote (the wash composited over the card).
                            contentColor = rememberHomeSettingsPalette()[HomeSettingsSlot.SearchNativeNote]
                        ) {
                            Text(
                                text = "Uses the selected chat provider's backend search through the proxy /v2 chat endpoint. Configure search providers in the proxy; MaterialChat will ask for citations and turn a final Sources section into the collapsible sources carousel.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                if (webSearchProvider != "NATIVE") {
                    Spacer(modifier = Modifier.height(16.dp))

                    // Max results slider with per-stop tick haptics
                    val maxResultsHaptics = rememberHapticFeedback()
                    var lastMaxResults by remember { mutableStateOf(-1) }
                    Text(
                        text = "Max results: $webSearchMaxResults",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ExpressiveSlider(
                        value = webSearchMaxResults.toFloat(),
                        onValueChange = {
                            val stop = it.roundToInt()
                            if (stop != lastMaxResults) {
                                lastMaxResults = stop
                                maxResultsHaptics.perform(HapticPattern.SEGMENT_TICK)
                            }
                            onWebSearchMaxResultsChange(stop)
                        },
                        valueRange = 3f..10f,
                        steps = 6,
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

private suspend fun Context.writeBytesToUri(uri: Uri, bytes: ByteArray) {
    withContext(Dispatchers.IO) {
        val output = contentResolver.openOutputStream(uri)
            ?: throw IOException("Could not open backup destination")
        output.use { it.write(bytes) }
    }
}

private suspend fun Context.readBytesFromUri(uri: Uri): ByteArray {
    return withContext(Dispatchers.IO) {
        val input = contentResolver.openInputStream(uri)
            ?: throw IOException("Could not open backup file")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var totalBytes = 0L

            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                totalBytes += read
                if (totalBytes > MAX_BACKUP_FILE_BYTES) {
                    throw IOException("Backup file is too large")
                }
                output.write(buffer, 0, read)
            }

            output.toByteArray()
        }
    }
}

private const val MAX_BACKUP_FILE_BYTES = 100L * 1024L * 1024L

/** Web search backends in picker order; values are the stored preference strings. */
private val WEB_SEARCH_PROVIDERS = listOf("EXA", "SEARXNG", "NATIVE")
