package com.example.sophia.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserThemeMode
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.SophiaSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sophiaSettingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "sophia_ai_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val CONFIRM_EXTERNAL = booleanPreferencesKey("confirm_before_external_action")
        val SAVE_HISTORY = booleanPreferencesKey("save_history_locally")
        val AI_BRAIN_ENABLED = booleanPreferencesKey("ai_brain_enabled")
        val FLOATING_POPUP_ENABLED = booleanPreferencesKey("floating_popup_enabled")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val CLOUD_BACKEND_URL = stringPreferencesKey("cloud_backend_url")
        val OPERATING_MODE = stringPreferencesKey("operating_mode")
        val BROWSER_THEME_MODE = stringPreferencesKey("browser_theme_mode")
        val BROWSER_DESKTOP_DEFAULT = booleanPreferencesKey("browser_desktop_default")
        val BROWSER_JS_ENABLED = booleanPreferencesKey("browser_js_enabled")
        val BROWSER_COOKIES_ENABLED = booleanPreferencesKey("browser_cookies_enabled")
        val BROWSER_3P_COOKIES = booleanPreferencesKey("browser_3p_cookies")
        val BROWSER_TEXT_ZOOM = intPreferencesKey("browser_text_zoom")
        val VOICE_STANDBY = booleanPreferencesKey("voice_standby")
    }

    val settingsFlow: Flow<SophiaSettings> = context.sophiaSettingsStore.data.map { prefs ->
        SophiaSettings(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = (prefs[Keys.TTS_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
            ttsPitch = (prefs[Keys.TTS_PITCH] ?: 1.0f).coerceIn(0.7f, 1.5f),
            confirmBeforeExternalAction = prefs[Keys.CONFIRM_EXTERNAL] ?: true,
            saveHistoryLocally = prefs[Keys.SAVE_HISTORY] ?: true,
            aiBrainEnabled = prefs[Keys.AI_BRAIN_ENABLED] ?: true,
            floatingPopupEnabled = prefs[Keys.FLOATING_POPUP_ENABLED] ?: false,
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID]?.ifBlank { "gemini-4-hydrogen" }
                ?: "gemini-4-hydrogen",
            cloudBackendUrl = prefs[Keys.CLOUD_BACKEND_URL]?.trim().orEmpty(),
            operatingMode = OperatingMode.fromCode(prefs[Keys.OPERATING_MODE]),
            browserThemeMode = BrowserThemeMode.fromCode(prefs[Keys.BROWSER_THEME_MODE]),
            browserDesktopDefault = prefs[Keys.BROWSER_DESKTOP_DEFAULT] ?: false,
            browserJavascriptEnabled = prefs[Keys.BROWSER_JS_ENABLED] ?: true,
            browserCookiesEnabled = prefs[Keys.BROWSER_COOKIES_ENABLED] ?: true,
            browserThirdPartyCookies = prefs[Keys.BROWSER_3P_COOKIES] ?: false,
            browserTextZoom = (prefs[Keys.BROWSER_TEXT_ZOOM] ?: 100).coerceIn(50, 200),
            voiceStandby = prefs[Keys.VOICE_STANDBY] ?: false
        )
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.sophiaSettingsStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun updateTtsEnabled(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun updateTtsRate(rate: Float) {
        context.sophiaSettingsStore.edit { it[Keys.TTS_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun updateTtsPitch(pitch: Float) {
        context.sophiaSettingsStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.7f, 1.5f) }
    }

    suspend fun updateConfirmExternal(confirm: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.CONFIRM_EXTERNAL] = confirm }
    }

    suspend fun updateSaveHistory(save: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.SAVE_HISTORY] = save }
    }

    suspend fun updateAiBrainEnabled(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.AI_BRAIN_ENABLED] = enabled }
    }

    suspend fun updateFloatingPopupEnabled(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.FLOATING_POPUP_ENABLED] = enabled }
    }

    suspend fun updateSelectedModelId(modelId: String) {
        val cleaned = modelId.trim().ifBlank { "gemini-4-hydrogen" }
        context.sophiaSettingsStore.edit { it[Keys.SELECTED_MODEL_ID] = cleaned }
    }

    suspend fun updateCloudBackendUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        context.sophiaSettingsStore.edit { it[Keys.CLOUD_BACKEND_URL] = normalized }
    }

    suspend fun updateOperatingMode(mode: OperatingMode) {
        context.sophiaSettingsStore.edit { it[Keys.OPERATING_MODE] = mode.code }
    }

    suspend fun updateBrowserThemeMode(mode: BrowserThemeMode) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_THEME_MODE] = mode.code }
    }

    suspend fun updateBrowserDesktopDefault(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_DESKTOP_DEFAULT] = enabled }
    }

    suspend fun updateBrowserJavascriptEnabled(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_JS_ENABLED] = enabled }
    }

    suspend fun updateBrowserCookiesEnabled(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_COOKIES_ENABLED] = enabled }
    }

    suspend fun updateBrowserThirdPartyCookies(enabled: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_3P_COOKIES] = enabled }
    }

    suspend fun updateBrowserTextZoom(zoom: Int) {
        context.sophiaSettingsStore.edit { it[Keys.BROWSER_TEXT_ZOOM] = zoom.coerceIn(50, 200) }
    }

    suspend fun updateVoiceStandby(standby: Boolean) {
        context.sophiaSettingsStore.edit { it[Keys.VOICE_STANDBY] = standby }
    }
}
