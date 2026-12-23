package com.materialchat.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.materialchat.domain.model.ReasoningEffort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * DataStore extension for the Context.
 */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_preferences")

/**
 * Application preferences manager for non-sensitive data.
 *
 * This class manages app-wide preferences such as:
 * - System prompt
 * - Theme selection
 * - Dynamic color toggle
 *
 * Note: API keys and other sensitive data should be stored using EncryptedPreferences.
 */
class AppPreferences(private val context: Context) {

    private val dataStore = context.dataStore

    /**
     * Preference keys for app settings.
     */
    private object Keys {
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val CHAT_BUBBLE_STYLE = stringPreferencesKey("chat_bubble_style")
        val PLAIN_REPLIES = booleanPreferencesKey("plain_replies")
        val GLASS_CONTROLS = booleanPreferencesKey("glass_controls")
        val CHAT_SUMMARIES = booleanPreferencesKey("chat_summaries")
        val CONTROL_SHAPE_STYLE = stringPreferencesKey("control_shape_style")
        val MAIN_BUTTON_SHAPE = stringPreferencesKey("main_button_shape")
        val CHAT_BUTTON_SHAPE = stringPreferencesKey("chat_button_shape")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val CHAT_HAPTICS_ENABLED = booleanPreferencesKey("chat_haptics_enabled")
        val NAVIGATION_HAPTICS_ENABLED = booleanPreferencesKey("navigation_haptics_enabled")
        val LIST_HAPTICS_ENABLED = booleanPreferencesKey("list_haptics_enabled")
        val GESTURE_HAPTICS_ENABLED = booleanPreferencesKey("gesture_haptics_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val REASONING_EFFORT = stringPreferencesKey("reasoning_effort")
        val FIRST_LAUNCH_COMPLETE = booleanPreferencesKey("first_launch_complete")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val ON_DEVICE_PROVIDERS_SEEDED = booleanPreferencesKey("on_device_providers_seeded")
        val AI_GENERATED_TITLES_ENABLED = booleanPreferencesKey("ai_generated_titles_enabled")
        val TITLES_FROM_REPLY = booleanPreferencesKey("titles_from_reply")
        val PREFER_ON_DEVICE_TITLE_MODEL = booleanPreferencesKey("prefer_on_device_title_model")
        val TITLE_GENERATION_MODEL = stringPreferencesKey("title_generation_model")
        val MEMORY_EXTRACTION_MODEL = stringPreferencesKey("memory_extraction_model")
        val PREFER_ON_DEVICE_BACKGROUND_TASKS = booleanPreferencesKey("prefer_on_device_background_tasks")
        val DEFAULT_IMAGE_GENERATION_MODEL = stringPreferencesKey("default_image_generation_model")
        val DEFAULT_IMAGE_OUTPUT_FORMAT = stringPreferencesKey("default_image_output_format")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")
        val WHATS_NEW_SEEN_VERSION = stringPreferencesKey("whats_new_seen_version")
        val REMEMBER_LAST_MODEL = booleanPreferencesKey("remember_last_model")
        val LAST_USED_MODEL = stringPreferencesKey("last_used_model")
        val VOICE_PROVIDER = stringPreferencesKey("assistant_voice_provider")
        val VOICE_MODEL = stringPreferencesKey("assistant_voice_model")
        val VOICE_REASONING = stringPreferencesKey("assistant_voice_reasoning")
        val VOICE_BACKEND = stringPreferencesKey("assistant_voice_backend")
        val VOICE_ANDROID_ID = stringPreferencesKey("assistant_voice_android_id")
        val VOICE_TTS_ENGINE = stringPreferencesKey("assistant_voice_tts_engine")
        val VOICE_LANGUAGE = stringPreferencesKey("assistant_voice_language")
        val VOICE_RECOGNITION_LANGUAGE = stringPreferencesKey("assistant_voice_recognition_language")
        val VOICE_RECOGNITION_ENGINE = stringPreferencesKey("assistant_voice_recognition_engine")
        val VOICE_RATE = floatPreferencesKey("assistant_voice_rate")
        val ASSISTANT_CONTINUE_CHAT_MINUTES = intPreferencesKey("assistant_continue_chat_minutes")
        val VOICE_GEMINI_MODEL = stringPreferencesKey("assistant_voice_gemini_model")
        val VOICE_GEMINI_VOICE = stringPreferencesKey("assistant_voice_gemini_voice")
        val VOICE_SHERPA_MODEL = stringPreferencesKey("assistant_voice_sherpa_model")
        // Assistant settings
        val ASSISTANT_ENABLED = booleanPreferencesKey("assistant_enabled")
        val ASSISTANT_VOICE_ENABLED = booleanPreferencesKey("assistant_voice_enabled")
        val ASSISTANT_TTS_ENABLED = booleanPreferencesKey("assistant_tts_enabled")
        val ASSISTANT_SCREEN_CONTEXT_MODE = stringPreferencesKey("assistant_screen_context_mode")
        val ASSISTANT_SCREEN_CONTEXT_SCREENSHOT = booleanPreferencesKey("assistant_screen_context_screenshot")
        val ASSISTANT_SCREEN_CONTEXT_TEXT = booleanPreferencesKey("assistant_screen_context_text")
        val BEAUTIFUL_MODEL_NAMES = booleanPreferencesKey("beautiful_model_names")
        val ALWAYS_SHOW_THINKING = booleanPreferencesKey("always_show_thinking")
        val SHOW_TOKEN_COUNTER = booleanPreferencesKey("show_token_counter")
        val AUTO_ARCHIVE_CONNECTION_CHECKS = booleanPreferencesKey("auto_archive_connection_checks")
        val CONNECTION_CHECK_SWEEP_DONE = booleanPreferencesKey("connection_check_sweep_done")
        val REFERENCE_SAVED_MEMORIES = booleanPreferencesKey("reference_saved_memories")
        val REFERENCE_CHAT_HISTORY = booleanPreferencesKey("reference_chat_history")
        val USER_PROFILE_TEXT = stringPreferencesKey("user_profile_text")
        val USER_PROFILE_BUILT_AT = longPreferencesKey("user_profile_built_at")
        val USER_PROFILE_REVISION = longPreferencesKey("user_profile_revision")
        val USER_PROFILE_LAST_ATTEMPT_AT = longPreferencesKey("user_profile_last_attempt_at")
        val FONT_SIZE_SCALE = stringPreferencesKey("font_size_scale")
        val PITCH_BLACK_DARK = booleanPreferencesKey("pitch_black_dark")
        val NEURAL_EXPRESSIVE = booleanPreferencesKey("neural_expressive")
        // Web search settings
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val WEB_SEARCH_PROVIDER = stringPreferencesKey("web_search_provider")
        val SEARXNG_BASE_URL = stringPreferencesKey("searxng_base_url")
        val WEB_SEARCH_MAX_RESULTS = stringPreferencesKey("web_search_max_results")
        // Monetization settings
        val LIFETIME_AD_FREE = booleanPreferencesKey("lifetime_ad_free")
        val REWARDED_PREMIUM_UNTIL = longPreferencesKey("rewarded_premium_until")
    }

    /**
     * Theme mode options.
     */
    enum class ThemeMode {
        SYSTEM,
        LIGHT,
        DARK
    }

    /**
     * Static Material 3 palette options used when dynamic color is off or unavailable.
     */
    enum class ThemePalette {
        VIOLET,
        OCEAN,
        JADE,
        SUNSET,
        ROSE,
        AMBER,
        GRAPHITE,
        COSMIC,
        FLAMINGO,
        CITRUS
    }

    /**
     * Material 3 chat bubble shape families.
     */
    enum class ChatBubbleStyle {
        EXPRESSIVE,
        ROUNDED,
        COMPACT,
        GEOMETRIC
    }

    /**
     * Material Expressive control shape intensity.
     */
    enum class ControlShapeStyle {
        CLASSIC,
        BALANCED,
        EXPRESSIVE
    }

    /**
     * Preferred Material Expressive shape token for page-specific buttons.
     */
    enum class ComponentButtonShape {
        SYSTEM,
        COOKIE,
        COOKIE_SOFT,
        CLOVER,
        FLOWER,
        PUFFY,
        SOFT_BURST
    }

    /**
     * Default values for preferences.
     */
    companion object {
        const val DEFAULT_SYSTEM_PROMPT = "You are a helpful assistant."
        val DEFAULT_THEME_MODE = ThemeMode.SYSTEM
        val DEFAULT_THEME_PALETTE = ThemePalette.VIOLET
        val DEFAULT_CHAT_BUBBLE_STYLE = ChatBubbleStyle.EXPRESSIVE
        val DEFAULT_CONTROL_SHAPE_STYLE = ControlShapeStyle.EXPRESSIVE
        val DEFAULT_COMPONENT_BUTTON_SHAPE = ComponentButtonShape.SYSTEM
        const val DEFAULT_DYNAMIC_COLOR_ENABLED = true
        const val DEFAULT_PITCH_BLACK_DARK = false
        const val DEFAULT_PLAIN_REPLIES = false
        const val DEFAULT_GLASS_CONTROLS = false
        const val DEFAULT_CHAT_SUMMARIES = true
        const val DEFAULT_NEURAL_EXPRESSIVE = true
        const val DEFAULT_HAPTICS_ENABLED = true
        const val DEFAULT_NOTIFICATIONS_ENABLED = false
        const val DEFAULT_AI_GENERATED_TITLES_ENABLED = true
        const val DEFAULT_TITLES_FROM_REPLY = true
        const val DEFAULT_PREFER_ON_DEVICE_BACKGROUND_TASKS = true
        const val DEFAULT_PREFER_ON_DEVICE_TITLE_MODEL = DEFAULT_PREFER_ON_DEVICE_BACKGROUND_TASKS
        val DEFAULT_REASONING_EFFORT = ReasoningEffort.HIGH
        const val DEFAULT_REMEMBER_LAST_MODEL = true
        const val DEFAULT_IMAGE_GENERATION_MODEL = "gpt-image-2.6-sunburst"
        const val DEFAULT_IMAGE_OUTPUT_FORMAT = "png"
        val SUPPORTED_IMAGE_GENERATION_MODELS = listOf(
            DEFAULT_IMAGE_GENERATION_MODEL,
            "codex/gpt-image-2-low",
            "codex/gpt-image-2-medium",
            "codex/gpt-image-2-high"
        )
        val SUPPORTED_IMAGE_OUTPUT_FORMATS = listOf("png", "jpeg", "webp")
        const val DEFAULT_BEAUTIFUL_MODEL_NAMES = true
        const val DEFAULT_FONT_SIZE_SCALE_VALUE = 1.0f
        const val DEFAULT_SEARXNG_BASE_URL = "https://searx.be"
        const val DEFAULT_WEB_SEARCH_MAX_RESULTS = 5
    }

    // ========== System Prompt ==========

    /**
     * Get the current system prompt as a Flow.
     */
    val systemPrompt: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.SYSTEM_PROMPT] ?: DEFAULT_SYSTEM_PROMPT
    }.distinctUntilChanged()

    /**
     * Set the system prompt.
     */
    suspend fun setSystemPrompt(prompt: String) {
        dataStore.edit { preferences ->
            preferences[Keys.SYSTEM_PROMPT] = prompt
        }
    }

    // ========== Theme Mode ==========

    /**
     * Get the current theme mode as a Flow.
     */
    val themeMode: Flow<ThemeMode> = dataStore.data.map { preferences ->
        val themeName = preferences[Keys.THEME_MODE] ?: DEFAULT_THEME_MODE.name
        try {
            ThemeMode.valueOf(themeName)
        } catch (e: IllegalArgumentException) {
            DEFAULT_THEME_MODE
        }
    }.distinctUntilChanged()

    /**
     * Set the theme mode.
     */
    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[Keys.THEME_MODE] = mode.name
        }
    }

    // ========== Theme Palette ==========

    /**
     * Get the selected static Material 3 color palette as a Flow.
     */
    val themePalette: Flow<ThemePalette> = dataStore.data.map { preferences ->
        val paletteName = preferences[Keys.THEME_PALETTE] ?: DEFAULT_THEME_PALETTE.name
        // Removed or unknown values (for example a retired appearance that was persisted by an
        // older build) fall back to the default palette instead of crashing on valueOf.
        try {
            ThemePalette.valueOf(paletteName)
        } catch (e: IllegalArgumentException) {
            DEFAULT_THEME_PALETTE
        }
    }.distinctUntilChanged()

    /**
     * Set the static Material 3 color palette.
     */
    suspend fun setThemePalette(palette: ThemePalette) {
        dataStore.edit { preferences ->
            preferences[Keys.THEME_PALETTE] = palette.name
        }
    }

    // ========== Chat Bubble Style ==========

    /**
     * Get the selected chat bubble shape family as a Flow.
     */
    val chatBubbleStyle: Flow<ChatBubbleStyle> = dataStore.data.map { preferences ->
        val styleName = preferences[Keys.CHAT_BUBBLE_STYLE] ?: DEFAULT_CHAT_BUBBLE_STYLE.name
        try {
            ChatBubbleStyle.valueOf(styleName)
        } catch (e: IllegalArgumentException) {
            DEFAULT_CHAT_BUBBLE_STYLE
        }
    }.distinctUntilChanged()

    /**
     * Set the chat bubble shape family.
     */
    suspend fun setChatBubbleStyle(style: ChatBubbleStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.CHAT_BUBBLE_STYLE] = style.name
        }
    }

    /**
     * Whether replies are shown without a bubble (only the user's messages keep one).
     */
    val plainReplies: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.PLAIN_REPLIES] ?: DEFAULT_PLAIN_REPLIES
    }.distinctUntilChanged()

    suspend fun setPlainReplies(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.PLAIN_REPLIES] = enabled
        }
    }

    /** Whether the bottom bar, the message box and the floating buttons are glass. */
    val glassControls: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.GLASS_CONTROLS] ?: DEFAULT_GLASS_CONTROLS
    }.distinctUntilChanged()

    suspend fun setGlassControls(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.GLASS_CONTROLS] = enabled
        }
    }

    /** Whether each chat in the chat list shows one line about what it is. */
    val chatSummaries: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.CHAT_SUMMARIES] ?: DEFAULT_CHAT_SUMMARIES
    }.distinctUntilChanged()

    suspend fun setChatSummaries(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.CHAT_SUMMARIES] = enabled
        }
    }

    // ========== Control Shape Style ==========

    /**
     * Get the selected Material Expressive control shape intensity as a Flow.
     */
    val controlShapeStyle: Flow<ControlShapeStyle> = dataStore.data.map { preferences ->
        val styleName = preferences[Keys.CONTROL_SHAPE_STYLE] ?: DEFAULT_CONTROL_SHAPE_STYLE.name
        try {
            ControlShapeStyle.valueOf(styleName)
        } catch (e: IllegalArgumentException) {
            DEFAULT_CONTROL_SHAPE_STYLE
        }
    }.distinctUntilChanged()

    /**
     * Set the Material Expressive control shape intensity.
     */
    suspend fun setControlShapeStyle(style: ControlShapeStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.CONTROL_SHAPE_STYLE] = style.name
        }
    }

    val mainButtonShape: Flow<ComponentButtonShape> = dataStore.data.map { preferences ->
        preferences[Keys.MAIN_BUTTON_SHAPE].toComponentButtonShape()
    }.distinctUntilChanged()

    suspend fun setMainButtonShape(shape: ComponentButtonShape) {
        dataStore.edit { preferences ->
            preferences[Keys.MAIN_BUTTON_SHAPE] = shape.name
        }
    }

    val chatButtonShape: Flow<ComponentButtonShape> = dataStore.data.map { preferences ->
        preferences[Keys.CHAT_BUTTON_SHAPE].toComponentButtonShape()
    }.distinctUntilChanged()

    suspend fun setChatButtonShape(shape: ComponentButtonShape) {
        dataStore.edit { preferences ->
            preferences[Keys.CHAT_BUTTON_SHAPE] = shape.name
        }
    }

    private fun String?.toComponentButtonShape(): ComponentButtonShape {
        return try {
            ComponentButtonShape.valueOf(this ?: DEFAULT_COMPONENT_BUTTON_SHAPE.name)
        } catch (e: IllegalArgumentException) {
            DEFAULT_COMPONENT_BUTTON_SHAPE
        }
    }

    // ========== Dynamic Color ==========

    /**
     * Get whether dynamic color is enabled as a Flow.
     */
    val dynamicColorEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.DYNAMIC_COLOR_ENABLED] ?: DEFAULT_DYNAMIC_COLOR_ENABLED
    }.distinctUntilChanged()

    /**
     * Set whether dynamic color is enabled.
     */
    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.DYNAMIC_COLOR_ENABLED] = enabled
        }
    }

    // ========== Haptic Feedback ==========

    /**
     * Get whether haptic feedback is enabled as a Flow.
     */
    val hapticsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.HAPTICS_ENABLED] ?: DEFAULT_HAPTICS_ENABLED
    }.distinctUntilChanged()

    /**
     * Set whether haptic feedback is enabled.
     */
    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HAPTICS_ENABLED] = enabled
        }
    }

    val chatHapticsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.CHAT_HAPTICS_ENABLED] ?: DEFAULT_HAPTICS_ENABLED
    }.distinctUntilChanged()

    suspend fun setChatHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.CHAT_HAPTICS_ENABLED] = enabled }
    }

    val navigationHapticsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.NAVIGATION_HAPTICS_ENABLED] ?: DEFAULT_HAPTICS_ENABLED
    }.distinctUntilChanged()

    suspend fun setNavigationHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.NAVIGATION_HAPTICS_ENABLED] = enabled }
    }

    val listHapticsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.LIST_HAPTICS_ENABLED] ?: DEFAULT_HAPTICS_ENABLED
    }.distinctUntilChanged()

    suspend fun setListHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.LIST_HAPTICS_ENABLED] = enabled }
    }

    val gestureHapticsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.GESTURE_HAPTICS_ENABLED] ?: DEFAULT_HAPTICS_ENABLED
    }.distinctUntilChanged()

    suspend fun setGestureHapticsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.GESTURE_HAPTICS_ENABLED] = enabled }
    }

    // ========== Notifications ==========

    /**
     * Get whether app notifications are enabled as a Flow.
     */
    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.NOTIFICATIONS_ENABLED] ?: DEFAULT_NOTIFICATIONS_ENABLED
    }.distinctUntilChanged()

    /**
     * Set whether app notifications are enabled.
     */
    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    // ========== Reasoning Effort ==========

    /**
     * Get the reasoning effort setting as a Flow.
     */
    val reasoningEffort: Flow<ReasoningEffort> = dataStore.data.map { preferences ->
        ReasoningEffort.fromStoredValue(preferences[Keys.REASONING_EFFORT])
    }.distinctUntilChanged()

    /**
     * Set the reasoning effort setting.
     */
    suspend fun setReasoningEffort(effort: ReasoningEffort) {
        dataStore.edit { preferences ->
            preferences[Keys.REASONING_EFFORT] = effort.name
        }
    }

    // ========== First Launch ==========

    /**
     * Check if first launch setup has been completed.
     */
    val firstLaunchComplete: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.FIRST_LAUNCH_COMPLETE] ?: false
    }.distinctUntilChanged()

    /**
     * Mark first launch setup as complete.
     */
    suspend fun setFirstLaunchComplete() {
        dataStore.edit { preferences ->
            preferences[Keys.FIRST_LAUNCH_COMPLETE] = true
        }
    }

    /**
     * Whether first-run onboarding has been completed.
     */
    val onboardingComplete: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ONBOARDING_COMPLETE] ?: false
    }.distinctUntilChanged()

    /**
     * Whether the onboarding flag exists. Used to avoid showing onboarding to existing installs.
     */
    val onboardingPreferenceSet: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences.contains(Keys.ONBOARDING_COMPLETE)
    }.distinctUntilChanged()

    /**
     * Mark first-run onboarding as complete or pending.
     */
    suspend fun setOnboardingComplete(complete: Boolean = true) {
        dataStore.edit { preferences ->
            preferences[Keys.ONBOARDING_COMPLETE] = complete
        }
    }

    /** Whether the on-device providers were added once already. */
    val onDeviceProvidersSeeded: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ON_DEVICE_PROVIDERS_SEEDED] ?: false
    }.distinctUntilChanged()

    suspend fun setOnDeviceProvidersSeeded() {
        dataStore.edit { preferences ->
            preferences[Keys.ON_DEVICE_PROVIDERS_SEEDED] = true
        }
    }

    // ========== AI Generated Titles ==========

    /**
     * Get whether AI-generated titles are enabled as a Flow.
     * When enabled, conversation titles are generated by the AI model after the first response.
     */
    val aiGeneratedTitlesEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.AI_GENERATED_TITLES_ENABLED] ?: DEFAULT_AI_GENERATED_TITLES_ENABLED
    }.distinctUntilChanged()

    /**
     * Set whether AI-generated titles are enabled.
     */
    suspend fun setAiGeneratedTitlesEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AI_GENERATED_TITLES_ENABLED] = enabled
        }
    }

    /**
     * Whether the chat model names the chat inside its first answer. Off: a second request to
     * [titleGenerationModel] does it.
     */
    val titlesFromReply: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.TITLES_FROM_REPLY] ?: DEFAULT_TITLES_FROM_REPLY
    }.distinctUntilChanged()

    suspend fun setTitlesFromReply(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.TITLES_FROM_REPLY] = enabled
        }
    }

    // ========== Title Generation Model ==========

    /**
     * Get the custom model for title generation as a Flow.
     * Empty string means use the conversation's model.
     */
    val titleGenerationModel: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.TITLE_GENERATION_MODEL] ?: ""
    }.distinctUntilChanged()

    /**
     * Set the custom model for title generation.
     * Set to empty string to use the conversation's model.
     */
    suspend fun setTitleGenerationModel(model: String) {
        dataStore.edit { preferences ->
            preferences[Keys.TITLE_GENERATION_MODEL] = model
        }
    }

    /**
     * Prefer smallest downloaded on-device model for titles and memory when no explicit cloud model is set.
     */
    val preferOnDeviceBackgroundTasks: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.PREFER_ON_DEVICE_BACKGROUND_TASKS]
            ?: preferences[Keys.PREFER_ON_DEVICE_TITLE_MODEL]
            ?: DEFAULT_PREFER_ON_DEVICE_BACKGROUND_TASKS
    }.distinctUntilChanged()

    suspend fun setPreferOnDeviceBackgroundTasks(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.PREFER_ON_DEVICE_BACKGROUND_TASKS] = enabled
            preferences[Keys.PREFER_ON_DEVICE_TITLE_MODEL] = enabled
        }
    }

    /**
     * Prefer the smallest available on-device model for title generation.
     *
     * This is the same policy as [preferOnDeviceBackgroundTasks] and reads and writes the same
     * key: the settings toggle and the model-assignments toggle used to write different keys
     * with opposite defaults, so one of them silently did nothing.
     */
    val preferOnDeviceTitleModel: Flow<Boolean> = preferOnDeviceBackgroundTasks

    suspend fun setPreferOnDeviceTitleModel(enabled: Boolean) =
        setPreferOnDeviceBackgroundTasks(enabled)

    val memoryExtractionModel: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.MEMORY_EXTRACTION_MODEL] ?: ""
    }.distinctUntilChanged()

    suspend fun setMemoryExtractionModel(model: String) {
        dataStore.edit { preferences ->
            preferences[Keys.MEMORY_EXTRACTION_MODEL] = model
        }
    }

    // ========== Image Generation Model ==========

    /**
     * Get the default image generation model used when any chat asks to create an image.
     */
    val defaultImageGenerationModel: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.DEFAULT_IMAGE_GENERATION_MODEL].orEmpty().ifBlank { DEFAULT_IMAGE_GENERATION_MODEL }
    }.distinctUntilChanged()

    /**
     * Set the default image generation model.
     */
    suspend fun setDefaultImageGenerationModel(model: String) {
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_IMAGE_GENERATION_MODEL] = model.ifBlank { DEFAULT_IMAGE_GENERATION_MODEL }
        }
    }

    /**
     * Get the default output format used for generated images.
     */
    val defaultImageOutputFormat: Flow<String> = dataStore.data.map { preferences ->
        val format = preferences[Keys.DEFAULT_IMAGE_OUTPUT_FORMAT] ?: DEFAULT_IMAGE_OUTPUT_FORMAT
        format.takeIf { it in SUPPORTED_IMAGE_OUTPUT_FORMATS } ?: DEFAULT_IMAGE_OUTPUT_FORMAT
    }.distinctUntilChanged()

    /**
     * Set the default image output format.
     */
    suspend fun setDefaultImageOutputFormat(format: String) {
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_IMAGE_OUTPUT_FORMAT] =
                format.lowercase().takeIf { it in SUPPORTED_IMAGE_OUTPUT_FORMATS } ?: DEFAULT_IMAGE_OUTPUT_FORMAT
        }
    }

    // ========== App Updates ==========

    /**
     * Get whether automatic update checking is enabled as a Flow.
     * When enabled, the app checks for updates on startup (once per day).
     */
    val autoCheckUpdates: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.AUTO_CHECK_UPDATES] ?: true
    }.distinctUntilChanged()

    /**
     * Set whether automatic update checking is enabled.
     */
    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_CHECK_UPDATES] = enabled
        }
    }

    /**
     * Get the timestamp of the last update check as a Flow.
     */
    val lastUpdateCheck: Flow<Long> = dataStore.data.map { preferences ->
        preferences[Keys.LAST_UPDATE_CHECK] ?: 0L
    }.distinctUntilChanged()

    /**
     * Set the timestamp of the last update check.
     */
    suspend fun setLastUpdateCheck(timestamp: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_UPDATE_CHECK] = timestamp
        }
    }

    /**
     * Get the version that the user has chosen to skip as a Flow.
     * Empty string means no version is skipped.
     */
    val skippedUpdateVersion: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.SKIPPED_UPDATE_VERSION] ?: ""
    }.distinctUntilChanged()

    /**
     * Set the version to skip (user chose to dismiss this update).
     */
    suspend fun setSkippedUpdateVersion(version: String) {
        dataStore.edit { preferences ->
            preferences[Keys.SKIPPED_UPDATE_VERSION] = version
        }
    }

    /** App version whose "What's new" notes were last seen; null before the first time. */
    val whatsNewSeenVersion: Flow<String?> = dataStore.data.map { preferences ->
        preferences[Keys.WHATS_NEW_SEEN_VERSION]
    }.distinctUntilChanged()

    suspend fun setWhatsNewSeenVersion(version: String) {
        dataStore.edit { preferences ->
            preferences[Keys.WHATS_NEW_SEEN_VERSION] = version
        }
    }

    // ========== Remember Last Model ==========

    /**
     * Get whether to remember the last used model for new chats as a Flow.
     * When enabled, new conversations will use the last model the user selected.
     */
    val rememberLastModel: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.REMEMBER_LAST_MODEL] ?: DEFAULT_REMEMBER_LAST_MODEL
    }.distinctUntilChanged()

    /**
     * Set whether to remember the last used model for new chats.
     */
    suspend fun setRememberLastModel(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.REMEMBER_LAST_MODEL] = enabled
        }
    }

    /**
     * Get the last used model name as a Flow.
     * Empty string means no model has been stored yet.
     */
    val lastUsedModel: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.LAST_USED_MODEL] ?: ""
    }.distinctUntilChanged()

    /**
     * Set the last used model name.
     */
    suspend fun setLastUsedModel(model: String) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_USED_MODEL] = model
        }
    }

    /** Voice-only configuration; credentials are exclusively in EncryptedPreferences. */
    val assistantVoiceSettings: Flow<AssistantVoiceSettings> = dataStore.data.map { p ->
        AssistantVoiceSettings(
            providerId = p[Keys.VOICE_PROVIDER],
            model = p[Keys.VOICE_MODEL],
            reasoningEffort = p[Keys.VOICE_REASONING]?.let { stored ->
                ReasoningEffort.entries.firstOrNull { it.name == stored }
            },
            backend = AssistantSpeechBackend.entries.firstOrNull {
                it.name == p[Keys.VOICE_BACKEND]
            } ?: AssistantSpeechBackend.ANDROID,
            androidVoiceId = p[Keys.VOICE_ANDROID_ID],
            ttsEnginePackage = p[Keys.VOICE_TTS_ENGINE],
            languageTag = p[Keys.VOICE_LANGUAGE],
            recognitionLanguageTag = p[Keys.VOICE_RECOGNITION_LANGUAGE],
            recognitionEngine = p[Keys.VOICE_RECOGNITION_ENGINE],
            speechRate = p[Keys.VOICE_RATE] ?: 1f,
            continueChatMinutes = p[Keys.ASSISTANT_CONTINUE_CHAT_MINUTES] ?: 0,
            geminiModel = p[Keys.VOICE_GEMINI_MODEL].orEmpty(),
            geminiVoice = p[Keys.VOICE_GEMINI_VOICE].orEmpty(),
            sherpaModel = p[Keys.VOICE_SHERPA_MODEL].orEmpty()
        ).normalized()
    }.distinctUntilChanged()

    /** Atomic snapshot update; null overrides remove the persisted value (inherit). */
    suspend fun setAssistantVoiceSettings(settings: AssistantVoiceSettings) {
        val value = settings.normalized()
        dataStore.edit { p ->
            fun optional(key: Preferences.Key<String>, text: String?) {
                if (text == null) p.remove(key) else p[key] = text
            }
            optional(Keys.VOICE_PROVIDER, value.providerId)
            optional(Keys.VOICE_MODEL, value.model)
            optional(Keys.VOICE_REASONING, value.reasoningEffort?.name)
            optional(Keys.VOICE_ANDROID_ID, value.androidVoiceId)
            optional(Keys.VOICE_TTS_ENGINE, value.ttsEnginePackage)
            optional(Keys.VOICE_LANGUAGE, value.languageTag)
            optional(Keys.VOICE_RECOGNITION_LANGUAGE, value.recognitionLanguageTag)
            optional(Keys.VOICE_RECOGNITION_ENGINE, value.recognitionEngine)
            p[Keys.VOICE_BACKEND] = value.backend.name
            p[Keys.VOICE_RATE] = value.speechRate
            p[Keys.ASSISTANT_CONTINUE_CHAT_MINUTES] = value.continueChatMinutes
            p[Keys.VOICE_GEMINI_MODEL] = value.geminiModel
            p[Keys.VOICE_GEMINI_VOICE] = value.geminiVoice
            p[Keys.VOICE_SHERPA_MODEL] = value.sherpaModel
        }
    }

    // ========== Assistant Settings ==========

    /**
     * Get whether the assistant is enabled as a Flow.
     * When enabled, MaterialChat can be set as the default digital assistant.
     */
    val assistantEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ASSISTANT_ENABLED] ?: true
    }.distinctUntilChanged()

    /**
     * Set whether the assistant is enabled.
     */
    suspend fun setAssistantEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ASSISTANT_ENABLED] = enabled
        }
    }

    /**
     * Get whether voice input is enabled for the assistant as a Flow.
     */
    val assistantVoiceEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ASSISTANT_VOICE_ENABLED] ?: true
    }.distinctUntilChanged()

    /**
     * Soft glowing boundary with drifting dots around floating surfaces.
     */
    val neuralExpressive: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.NEURAL_EXPRESSIVE] ?: DEFAULT_NEURAL_EXPRESSIVE
    }.distinctUntilChanged()

    suspend fun setNeuralExpressive(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.NEURAL_EXPRESSIVE] = enabled
        }
    }

    /**
     * Pitch-black surfaces for dark mode, as on OLED panels.
     */
    val pitchBlackDark: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.PITCH_BLACK_DARK] ?: DEFAULT_PITCH_BLACK_DARK
    }.distinctUntilChanged()

    suspend fun setPitchBlackDark(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.PITCH_BLACK_DARK] = enabled
        }
    }

    /**
     * Set whether voice input is enabled for the assistant.
     */
    suspend fun setAssistantVoiceEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ASSISTANT_VOICE_ENABLED] = enabled
        }
    }

    /**
     * Get whether text-to-speech is enabled for the assistant as a Flow.
     */
    val assistantTtsEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ASSISTANT_TTS_ENABLED] ?: true
    }.distinctUntilChanged()

    /**
     * Set whether text-to-speech is enabled for the assistant.
     */
    suspend fun setAssistantTtsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ASSISTANT_TTS_ENABLED] = enabled
        }
    }

    /** Settings > Assistant > Screen context (see [AssistantScreenContextSettings]). */
    val assistantScreenContextSettings: Flow<AssistantScreenContextSettings> = dataStore.data.map { preferences ->
        AssistantScreenContextSettings(
            mode = ScreenContextMode.fromStored(preferences[Keys.ASSISTANT_SCREEN_CONTEXT_MODE]),
            includeScreenshot = preferences[Keys.ASSISTANT_SCREEN_CONTEXT_SCREENSHOT] ?: true,
            includeScreenText = preferences[Keys.ASSISTANT_SCREEN_CONTEXT_TEXT] ?: true
        )
    }.distinctUntilChanged()

    suspend fun setAssistantScreenContextSettings(value: AssistantScreenContextSettings) {
        dataStore.edit { preferences ->
            preferences[Keys.ASSISTANT_SCREEN_CONTEXT_MODE] = value.mode.name
            preferences[Keys.ASSISTANT_SCREEN_CONTEXT_SCREENSHOT] = value.includeScreenshot
            preferences[Keys.ASSISTANT_SCREEN_CONTEXT_TEXT] = value.includeScreenText
        }
    }

    // ========== Beautiful Model Names ==========

    /**
     * Get whether beautiful model names display is enabled as a Flow.
     * When enabled, raw model identifiers are formatted into readable dual pill badges.
     */
    val beautifulModelNamesEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.BEAUTIFUL_MODEL_NAMES] ?: DEFAULT_BEAUTIFUL_MODEL_NAMES
    }.distinctUntilChanged()

    /**
     * Set whether beautiful model names display is enabled.
     */
    suspend fun setBeautifulModelNamesEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.BEAUTIFUL_MODEL_NAMES] = enabled
        }
    }

    // ========== Always Show Thinking ==========

    /**
     * Get whether thinking content is always shown expanded as a Flow.
     * When enabled, model reasoning content is expanded by default after completion.
     */
    val alwaysShowThinking: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.ALWAYS_SHOW_THINKING] ?: false
    }.distinctUntilChanged()

    /**
     * Set whether thinking content is always shown expanded.
     */
    suspend fun setAlwaysShowThinking(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ALWAYS_SHOW_THINKING] = enabled
        }
    }

    /**
     * Get the font size scale as a Flow (continuous value, 0.85 to 1.4).
     */
    val fontSizeScale: Flow<Float> = dataStore.data.map { preferences ->
        preferences[Keys.FONT_SIZE_SCALE]?.toFloatOrNull() ?: DEFAULT_FONT_SIZE_SCALE_VALUE
    }.distinctUntilChanged()

    /**
     * Set the font size scale (continuous value).
     */
    suspend fun setFontSizeScale(scale: Float) {
        dataStore.edit { preferences ->
            preferences[Keys.FONT_SIZE_SCALE] = scale.toString()
        }
    }

    // ========== Token Counter ==========

    /**
     * Get whether the token counter is shown in the message input as a Flow.
     * When enabled, shows live word count and estimated token count while typing.
     */
    val showTokenCounter: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.SHOW_TOKEN_COUNTER] ?: false
    }.distinctUntilChanged()

    /**
     * Set whether the token counter is shown in the message input.
     */
    suspend fun setShowTokenCounter(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SHOW_TOKEN_COUNTER] = enabled
        }
    }

    // ========== Chat-history memory ==========

    /** "Reference saved memories": recall saved memories into prompts. On by default. */
    val referenceSavedMemories: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.REFERENCE_SAVED_MEMORIES] ?: true
    }.distinctUntilChanged()

    suspend fun setReferenceSavedMemories(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.REFERENCE_SAVED_MEMORIES] = enabled }
    }

    /**
     * "Reference chat history": send a digest of recent chats and the "About you" profile with
     * cloud requests, ChatGPT/Gemini style. On by default.
     */
    val referenceChatHistory: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.REFERENCE_CHAT_HISTORY] ?: true
    }.distinctUntilChanged()

    suspend fun setReferenceChatHistory(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.REFERENCE_CHAT_HISTORY] = enabled }
    }

    /** The "About you" profile distilled from past chats (user-editable). Empty when none. */
    val userProfileText: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.USER_PROFILE_TEXT].orEmpty()
    }.distinctUntilChanged()

    /** When the profile was last rebuilt from chats (epoch ms), 0 when never. */
    val userProfileBuiltAt: Flow<Long> = dataStore.data.map { preferences ->
        preferences[Keys.USER_PROFILE_BUILT_AT] ?: 0L
    }.distinctUntilChanged()

    /** Bumped by every user edit or clear, so a rebuild in flight never overwrites them. */
    val userProfileRevision: Flow<Long> = dataStore.data.map { preferences ->
        preferences[Keys.USER_PROFILE_REVISION] ?: 0L
    }.distinctUntilChanged()

    /** When a background rebuild was last attempted (epoch ms), for failure backoff. */
    val userProfileLastAttemptAt: Flow<Long> = dataStore.data.map { preferences ->
        preferences[Keys.USER_PROFILE_LAST_ATTEMPT_AT] ?: 0L
    }.distinctUntilChanged()

    suspend fun setUserProfileLastAttemptAt(at: Long) {
        dataStore.edit { preferences -> preferences[Keys.USER_PROFILE_LAST_ATTEMPT_AT] = at }
    }

    /** A user edit of the profile. Keeps the rebuild cursor; bumps the revision. */
    suspend fun setUserProfile(text: String) {
        dataStore.edit { preferences ->
            preferences[Keys.USER_PROFILE_TEXT] = text
            preferences[Keys.USER_PROFILE_REVISION] = (preferences[Keys.USER_PROFILE_REVISION] ?: 0L) + 1
        }
    }

    /**
     * Stores a rebuilt profile only if nobody edited or cleared it since the rebuild started
     * ([expectedRevision]). Returns false when the result was discarded.
     */
    suspend fun replaceUserProfileFromRebuild(text: String, builtAt: Long, expectedRevision: Long): Boolean {
        var stored = false
        dataStore.edit { preferences ->
            if ((preferences[Keys.USER_PROFILE_REVISION] ?: 0L) == expectedRevision) {
                preferences[Keys.USER_PROFILE_TEXT] = text
                preferences[Keys.USER_PROFILE_BUILT_AT] = builtAt
                stored = true
            }
        }
        return stored
    }

    /** Clears the profile; the next build starts over from the most recent chats. */
    suspend fun clearUserProfile() {
        dataStore.edit { preferences ->
            preferences.remove(Keys.USER_PROFILE_TEXT)
            preferences.remove(Keys.USER_PROFILE_BUILT_AT)
            preferences.remove(Keys.USER_PROFILE_LAST_ATTEMPT_AT)
            preferences[Keys.USER_PROFILE_REVISION] = (preferences[Keys.USER_PROFILE_REVISION] ?: 0L) + 1
        }
    }

    // ========== Connection-check chats ==========

    /**
     * Whether throwaway "u up?" / "test" / "hello?" chats are archived automatically so they
     * stay out of the conversation list. On by default.
     */
    val autoArchiveConnectionChecks: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.AUTO_ARCHIVE_CONNECTION_CHECKS] ?: true
    }.distinctUntilChanged()

    /** Enabling also re-arms the one-time sweep of existing chats. */
    suspend fun setAutoArchiveConnectionChecks(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.AUTO_ARCHIVE_CONNECTION_CHECKS] = enabled
            if (enabled) preferences[Keys.CONNECTION_CHECK_SWEEP_DONE] = false
        }
    }

    /** Whether existing chats have already been swept for connection checks. */
    val connectionCheckSweepDone: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.CONNECTION_CHECK_SWEEP_DONE] ?: false
    }.distinctUntilChanged()

    suspend fun setConnectionCheckSweepDone(done: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.CONNECTION_CHECK_SWEEP_DONE] = done
        }
    }

    /**
     * Clear all preferences (for testing or reset functionality).
     */
    suspend fun clearAll() {
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    // ========== Monetization ==========

    /**
     * Whether the user has permanently removed ads through Google Play Billing.
     */
    val lifetimeAdFree: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.LIFETIME_AD_FREE] ?: false
    }.distinctUntilChanged()

    suspend fun setLifetimeAdFree(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.LIFETIME_AD_FREE] = enabled
        }
    }

    /**
     * Timestamp until which rewarded-ad premium is active. Zero means inactive.
     */
    val rewardedPremiumUntilMillis: Flow<Long> = dataStore.data.map { preferences ->
        preferences[Keys.REWARDED_PREMIUM_UNTIL] ?: 0L
    }.distinctUntilChanged()

    suspend fun setRewardedPremiumUntilMillis(untilMillis: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.REWARDED_PREMIUM_UNTIL] = untilMillis.coerceAtLeast(0L)
        }
    }

    suspend fun extendRewardedPremium(durationMillis: Long): Long {
        val now = System.currentTimeMillis()
        var newUntil = now + durationMillis
        dataStore.edit { preferences ->
            val currentUntil = preferences[Keys.REWARDED_PREMIUM_UNTIL] ?: 0L
            val baseTime = maxOf(now, currentUntil)
            newUntil = baseTime + durationMillis
            preferences[Keys.REWARDED_PREMIUM_UNTIL] = newUntil.coerceAtLeast(0L)
        }
        return newUntil
    }

    // ========== Web Search Settings ==========

    /**
     * Get whether web search is enabled as a Flow.
     */
    val webSearchEnabled: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[Keys.WEB_SEARCH_ENABLED] ?: false
    }.distinctUntilChanged()

    /**
     * Set whether web search is enabled.
     */
    suspend fun setWebSearchEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.WEB_SEARCH_ENABLED] = enabled
        }
    }

    /**
     * Get the web search provider as a Flow.
     */
    val webSearchProvider: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.WEB_SEARCH_PROVIDER] ?: "EXA"
    }.distinctUntilChanged()

    /**
     * Set the web search provider.
     */
    suspend fun setWebSearchProvider(provider: String) {
        dataStore.edit { preferences ->
            preferences[Keys.WEB_SEARCH_PROVIDER] = provider
        }
    }

    /**
     * Get the SearXNG base URL as a Flow.
     */
    val searxngBaseUrl: Flow<String> = dataStore.data.map { preferences ->
        preferences[Keys.SEARXNG_BASE_URL] ?: DEFAULT_SEARXNG_BASE_URL
    }.distinctUntilChanged()

    /**
     * Set the SearXNG base URL.
     */
    suspend fun setSearxngBaseUrl(url: String) {
        dataStore.edit { preferences ->
            preferences[Keys.SEARXNG_BASE_URL] = url
        }
    }

    /**
     * Get the web search max results as a Flow.
     */
    val webSearchMaxResults: Flow<Int> = dataStore.data.map { preferences ->
        preferences[Keys.WEB_SEARCH_MAX_RESULTS]?.toIntOrNull() ?: DEFAULT_WEB_SEARCH_MAX_RESULTS
    }.distinctUntilChanged()

    /**
     * Set the web search max results.
     */
    suspend fun setWebSearchMaxResults(maxResults: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.WEB_SEARCH_MAX_RESULTS] = maxResults.toString()
        }
    }
}
