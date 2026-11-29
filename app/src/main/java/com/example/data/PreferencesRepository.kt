package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.GlassThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mendDataStore: DataStore<Preferences> by preferencesDataStore(name = "m_end_preferences")

data class UserPreferences(
    val themeMode: GlassThemeMode = GlassThemeMode.DARK,
    val animationsEnabled: Boolean = true,
    val defaultProviderId: String = "builtin_firebase_gemini",
    val defaultModelId: String = "gemini-3.8-flash",
    val defaultSkillId: String = "skill_general_assistant",
    val activeSessionId: String = "",
    val safWorkspaceUri: String = "",
    val safWorkspaceName: String = "",
    val voiceLanguageTag: String = "en-US",
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val autoSpeakResponses: Boolean = false,
    val requireToolConfirmation: Boolean = true,
    val networkTimeoutSeconds: Int = 60,
    val privacyRedactSensitiveLogs: Boolean = true,
    val notificationsEnabled: Boolean = true
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val DEFAULT_PROVIDER_ID = stringPreferencesKey("default_provider_id")
        val DEFAULT_MODEL_ID = stringPreferencesKey("default_model_id")
        val DEFAULT_SKILL_ID = stringPreferencesKey("default_skill_id")
        val ACTIVE_SESSION_ID = stringPreferencesKey("active_session_id")
        val SAF_WORKSPACE_URI = stringPreferencesKey("saf_workspace_uri")
        val SAF_WORKSPACE_NAME = stringPreferencesKey("saf_workspace_name")
        val VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val REQUIRE_TOOL_CONFIRMATION = booleanPreferencesKey("require_tool_confirmation")
        val NETWORK_TIMEOUT_SEC = intPreferencesKey("network_timeout_sec")
        val PRIVACY_REDACT = booleanPreferencesKey("privacy_redact")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
    }

    val preferences: Flow<UserPreferences> = context.mendDataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_MODE] ?: GlassThemeMode.DARK.name
        UserPreferences(
            themeMode = runCatching { GlassThemeMode.valueOf(themeName) }.getOrDefault(GlassThemeMode.DARK),
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
            defaultProviderId = prefs[Keys.DEFAULT_PROVIDER_ID] ?: "builtin_firebase_gemini",
            defaultModelId = prefs[Keys.DEFAULT_MODEL_ID] ?: "gemini-3.8-flash",
            defaultSkillId = prefs[Keys.DEFAULT_SKILL_ID] ?: "skill_general_assistant",
            activeSessionId = prefs[Keys.ACTIVE_SESSION_ID] ?: "",
            safWorkspaceUri = prefs[Keys.SAF_WORKSPACE_URI] ?: "",
            safWorkspaceName = prefs[Keys.SAF_WORKSPACE_NAME] ?: "",
            voiceLanguageTag = prefs[Keys.VOICE_LANGUAGE] ?: "en-US",
            ttsRate = prefs[Keys.TTS_RATE] ?: 1.0f,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
            autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: false,
            requireToolConfirmation = prefs[Keys.REQUIRE_TOOL_CONFIRMATION] ?: true,
            networkTimeoutSeconds = prefs[Keys.NETWORK_TIMEOUT_SEC] ?: 60,
            privacyRedactSensitiveLogs = prefs[Keys.PRIVACY_REDACT] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true
        )
    }

    suspend fun setThemeMode(mode: GlassThemeMode) {
        context.mendDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        context.mendDataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    suspend fun setDefaultModel(providerId: String, modelId: String) {
        context.mendDataStore.edit {
            it[Keys.DEFAULT_PROVIDER_ID] = providerId
            it[Keys.DEFAULT_MODEL_ID] = modelId
        }
    }

    suspend fun setDefaultSkill(skillId: String) {
        context.mendDataStore.edit { it[Keys.DEFAULT_SKILL_ID] = skillId }
    }

    suspend fun setActiveSessionId(sessionId: String) {
        context.mendDataStore.edit { it[Keys.ACTIVE_SESSION_ID] = sessionId }
    }

    suspend fun setSafWorkspace(uri: String, name: String) {
        context.mendDataStore.edit {
            it[Keys.SAF_WORKSPACE_URI] = uri
            it[Keys.SAF_WORKSPACE_NAME] = name
        }
    }

    suspend fun setVoiceSettings(languageTag: String, rate: Float, pitch: Float, autoSpeak: Boolean) {
        context.mendDataStore.edit {
            it[Keys.VOICE_LANGUAGE] = languageTag
            it[Keys.TTS_RATE] = rate.coerceIn(0.5f, 2.0f)
            it[Keys.TTS_PITCH] = pitch.coerceIn(0.5f, 2.0f)
            it[Keys.AUTO_SPEAK] = autoSpeak
        }
    }

    suspend fun setSecurityAndNetworkSettings(
        requireToolConfirmation: Boolean,
        timeoutSeconds: Int,
        redactLogs: Boolean,
        notificationsEnabled: Boolean
    ) {
        context.mendDataStore.edit {
            it[Keys.REQUIRE_TOOL_CONFIRMATION] = requireToolConfirmation
            it[Keys.NETWORK_TIMEOUT_SEC] = timeoutSeconds.coerceIn(15, 180)
            it[Keys.PRIVACY_REDACT] = redactLogs
            it[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
        }
    }
}
