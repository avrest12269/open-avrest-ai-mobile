package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.ChatLanguageMode
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "avrest_prefs")

data class LocalAppSettings(
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val chatLanguageMode: ChatLanguageMode = ChatLanguageMode.AUTO,
    val themeMode: AppThemeMode = AppThemeMode.OLED_BLACK,
    val saveHistoryEnabled: Boolean = true,
    val voiceAutoReadEnabled: Boolean = false,
    val isGuestMode: Boolean = false,
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val CHAT_LANGUAGE_MODE = stringPreferencesKey("chat_language_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val VOICE_AUTO_READ = booleanPreferencesKey("voice_auto_read")
        val IS_GUEST_MODE = booleanPreferencesKey("is_guest_mode")
    }

    val settings: Flow<LocalAppSettings> = context.dataStore.data.map { prefs ->
        LocalAppSettings(
            appLanguage = AppLanguage.fromCode(prefs[Keys.APP_LANGUAGE]),
            chatLanguageMode = ChatLanguageMode.fromCode(prefs[Keys.CHAT_LANGUAGE_MODE]),
            themeMode = AppThemeMode.fromId(prefs[Keys.THEME_MODE]),
            saveHistoryEnabled = prefs[Keys.SAVE_HISTORY] ?: true,
            voiceAutoReadEnabled = prefs[Keys.VOICE_AUTO_READ] ?: false,
            isGuestMode = prefs[Keys.IS_GUEST_MODE] ?: false,
        )
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = language.code }
    }

    suspend fun setChatLanguageMode(mode: ChatLanguageMode) {
        context.dataStore.edit { it[Keys.CHAT_LANGUAGE_MODE] = mode.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setSaveHistoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setVoiceAutoReadEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOICE_AUTO_READ] = enabled }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IS_GUEST_MODE] = enabled }
    }
}
