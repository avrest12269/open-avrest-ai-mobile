package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val speechLocaleTag: String,
    val isRtl: Boolean,
) {
    ENGLISH("en", "English", "en-US", false),
    KURDISH_SORANI("ckb", "کوردی (سۆرانی)", "ckb-IQ", true),
    ARABIC("ar", "العربية", "ar-IQ", true);

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code == raw } ?: ENGLISH
    }
}

enum class ChatLanguageMode(val code: String) {
    AUTO("auto"),
    ENGLISH("en"),
    KURDISH_SORANI("ckb"),
    ARABIC("ar");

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
