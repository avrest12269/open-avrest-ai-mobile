package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val shortLabel: String,
    val speechLocaleTag: String,
    val isRtl: Boolean,
) {
    KURDISH_SORANI("ckb", "کوردی (سۆرانی)", "کوردی (سۆرانی)", "ckb-IQ", true),
    KURDISH_KURMANJI("kmr", "Kurdî (Kurmancî / Badînî)", "کوردی بادینی", "kmr-IQ", false),
    ARABIC("ar", "العربية", "العربية", "ar-IQ", true),
    ENGLISH("en", "English", "English", "en-US", false);

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code == raw } ?: ENGLISH
    }
}

enum class ChatLanguageMode(
    val code: String,
    val chipLabel: String,
    val menuLabel: String,
    val speechLocaleTag: String?,
) {
    AUTO("auto", "Auto", "Auto (Sorani / Badînî / AR / EN)", null),
    KURDISH_SORANI("ckb", "سۆرانی", "کوردی (سۆرانی)", "ckb-IQ"),
    KURDISH_KURMANJI("kmr", "Badînî", "Kurdî (Kurmancî / Badînî)", "kmr-IQ"),
    ARABIC("ar", "عربي", "العربية", "ar-IQ"),
    ENGLISH("en", "EN", "English", "en-US");

    companion object {
        fun fromCode(raw: String?): ChatLanguageMode =
            entries.firstOrNull { it.code == raw } ?: AUTO
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val preferredLanguage: String = AppLanguage.ENGLISH.code,
    val themeMode: String = "oled_black",
    val saveHistoryEnabled: Boolean = true,
    val voiceAutoReadEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val lastMessagePreview: String = "",
    val languageCode: String = ChatLanguageMode.AUTO.code,
    val messageCount: Long = 0L,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user", // "user" or "model"
    val text: String = "",
    val hasImage: Boolean = false,
    val imageLabel: String? = null,
    val languageHint: String = ChatLanguageMode.AUTO.code,
    @ServerTimestamp val createdAt: Timestamp? = null,
    // Local-only UI fields excluded by @IgnoreExtraProperties on Firestore reads, never written to Firestore Maps
    val localImagePath: String? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
