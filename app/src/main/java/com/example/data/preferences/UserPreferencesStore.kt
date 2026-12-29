package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AiMemoryItem
import com.example.data.model.AppLanguage
import com.example.data.model.ChatLanguageMode
import com.example.data.model.DailyUsage
import com.example.data.model.MemoryCategory
import com.example.ui.theme.AppThemeMode
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "avrest_prefs")

fun currentUtcDateKey(nowMillis: Long = System.currentTimeMillis()): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return formatter.format(Date(nowMillis))
}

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

        // Guest local usage tracking (resets every UTC day)
        val GUEST_USAGE_DATE = stringPreferencesKey("guest_usage_date")
        val GUEST_CHAT_COUNT = intPreferencesKey("guest_chat_count")
        val GUEST_IMAGE_COUNT = intPreferencesKey("guest_image_count")
        val GUEST_PDF_COUNT = intPreferencesKey("guest_pdf_count")
        val GUEST_IMAGE_GEN_COUNT = intPreferencesKey("guest_image_gen_count")
        val GUEST_TOKENS_ESTIMATE = intPreferencesKey("guest_tokens_estimate")

        // Guest local Smart AI Memory JSON
        val GUEST_MEMORIES_JSON = stringPreferencesKey("guest_memories_json")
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

    fun observeGuestDailyUsage(dateKey: String = currentUtcDateKey()): Flow<DailyUsage> =
        context.dataStore.data.map { prefs ->
            val storedDate = prefs[Keys.GUEST_USAGE_DATE]
            if (storedDate != dateKey) {
                DailyUsage(id = dateKey, userId = "guest_local_user", dateKey = dateKey)
            } else {
                DailyUsage(
                    id = dateKey,
                    userId = "guest_local_user",
                    dateKey = dateKey,
                    chatCount = (prefs[Keys.GUEST_CHAT_COUNT] ?: 0).toLong(),
                    imageUploadCount = (prefs[Keys.GUEST_IMAGE_COUNT] ?: 0).toLong(),
                    pdfAnalysisCount = (prefs[Keys.GUEST_PDF_COUNT] ?: 0).toLong(),
                    imageGenCount = (prefs[Keys.GUEST_IMAGE_GEN_COUNT] ?: 0).toLong(),
                    tokensEstimate = (prefs[Keys.GUEST_TOKENS_ESTIMATE] ?: 0).toLong(),
                )
            }
        }

    suspend fun incrementGuestUsage(
        dateKey: String = currentUtcDateKey(),
        chatDelta: Int = 0,
        imageDelta: Int = 0,
        pdfDelta: Int = 0,
        imageGenDelta: Int = 0,
        tokensDelta: Int = 0,
    ) {
        context.dataStore.edit { prefs ->
            val sameDay = prefs[Keys.GUEST_USAGE_DATE] == dateKey
            val chat = if (sameDay) (prefs[Keys.GUEST_CHAT_COUNT] ?: 0) else 0
            val img = if (sameDay) (prefs[Keys.GUEST_IMAGE_COUNT] ?: 0) else 0
            val pdf = if (sameDay) (prefs[Keys.GUEST_PDF_COUNT] ?: 0) else 0
            val imgGen = if (sameDay) (prefs[Keys.GUEST_IMAGE_GEN_COUNT] ?: 0) else 0
            val tokens = if (sameDay) (prefs[Keys.GUEST_TOKENS_ESTIMATE] ?: 0) else 0
            prefs[Keys.GUEST_USAGE_DATE] = dateKey
            prefs[Keys.GUEST_CHAT_COUNT] = (chat + chatDelta).coerceAtLeast(0)
            prefs[Keys.GUEST_IMAGE_COUNT] = (img + imageDelta).coerceAtLeast(0)
            prefs[Keys.GUEST_PDF_COUNT] = (pdf + pdfDelta).coerceAtLeast(0)
            prefs[Keys.GUEST_IMAGE_GEN_COUNT] = (imgGen + imageGenDelta).coerceAtLeast(0)
            prefs[Keys.GUEST_TOKENS_ESTIMATE] = (tokens + tokensDelta).coerceAtLeast(0)
        }
    }

    val guestMemories: Flow<List<AiMemoryItem>> = context.dataStore.data.map { prefs ->
        decodeMemories(prefs[Keys.GUEST_MEMORIES_JSON])
    }

    suspend fun addGuestMemory(content: String, category: MemoryCategory): AiMemoryItem {
        val clean = content.trim().take(240)
        val newItem = AiMemoryItem(
            id = UUID.randomUUID().toString(),
            userId = "guest_local_user",
            content = clean,
            category = category.code,
            enabled = true,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now(),
        )
        context.dataStore.edit { prefs ->
            val current = decodeMemories(prefs[Keys.GUEST_MEMORIES_JSON]).toMutableList()
            current.add(0, newItem)
            prefs[Keys.GUEST_MEMORIES_JSON] = encodeMemories(current.take(50))
        }
        return newItem
    }

    suspend fun toggleGuestMemory(memoryId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val updated = decodeMemories(prefs[Keys.GUEST_MEMORIES_JSON]).map {
                if (it.id == memoryId) it.copy(enabled = enabled, updatedAt = Timestamp.now()) else it
            }
            prefs[Keys.GUEST_MEMORIES_JSON] = encodeMemories(updated)
        }
    }

    suspend fun deleteGuestMemory(memoryId: String) {
        context.dataStore.edit { prefs ->
            val updated = decodeMemories(prefs[Keys.GUEST_MEMORIES_JSON]).filterNot { it.id == memoryId }
            prefs[Keys.GUEST_MEMORIES_JSON] = encodeMemories(updated)
        }
    }

    private fun decodeMemories(raw: String?): List<AiMemoryItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val content = obj.optString("content").trim()
                    if (content.isEmpty()) continue
                    val tsMillis = obj.optLong("updatedAt", System.currentTimeMillis())
                    add(
                        AiMemoryItem(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            userId = "guest_local_user",
                            content = content.take(240),
                            category = MemoryCategory.fromCode(obj.optString("category")).code,
                            enabled = obj.optBoolean("enabled", true),
                            createdAt = Timestamp(Date(tsMillis)),
                            updatedAt = Timestamp(Date(tsMillis)),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeMemories(items: List<AiMemoryItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("content", item.content)
                    put("category", item.category)
                    put("enabled", item.enabled)
                    put("updatedAt", item.updatedAt?.toDate()?.time ?: System.currentTimeMillis())
                }
            )
        }
        return array.toString()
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
