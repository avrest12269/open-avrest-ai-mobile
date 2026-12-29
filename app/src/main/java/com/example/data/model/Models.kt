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
    val isKurdish: Boolean = false,
    val dialectLabel: String? = null,
) {
    KURDISH_SORANI(
        code = "ckb",
        nativeLabel = "کوردی (سۆرانی)",
        shortLabel = "کوردی (سۆرانی)",
        speechLocaleTag = "ckb-IQ",
        isRtl = true,
        isKurdish = true,
        dialectLabel = "کوردی سۆرانی",
    ),
    KURDISH_KURMANJI(
        code = "kmr",
        nativeLabel = "کوردی بادینی",
        shortLabel = "کوردی بادینی",
        speechLocaleTag = "kmr-IQ",
        isRtl = true,
        isKurdish = true,
        dialectLabel = "کوردی بادینی (کورمانجی)",
    ),
    KURDISH_HAWRAMI(
        code = "hac",
        nativeLabel = "کوردی هەورامی",
        shortLabel = "کوردی هەورامی",
        speechLocaleTag = "ckb-IQ",
        isRtl = true,
        isKurdish = true,
        dialectLabel = "کوردی هەورامی",
    ),
    KURDISH_ZAZAKI(
        code = "diq",
        nativeLabel = "کوردی زازاکی",
        shortLabel = "کوردی زازاکی",
        speechLocaleTag = "ckb-IQ",
        isRtl = true,
        isKurdish = true,
        dialectLabel = "کوردی زازاکی",
    ),
    KURDISH_LAKI(
        code = "lki",
        nativeLabel = "کوردی لەکی",
        shortLabel = "کوردی لەکی",
        speechLocaleTag = "ckb-IQ",
        isRtl = true,
        isKurdish = true,
        dialectLabel = "کوردی لەکی",
    ),
    ARABIC("ar", "العربية", "العربية", "ar-IQ", true),
    ENGLISH("en", "English", "English", "en-US", false);

    companion object {
        val kurdishDialects: List<AppLanguage> = listOf(
            KURDISH_SORANI,
            KURDISH_KURMANJI,
            KURDISH_HAWRAMI,
            KURDISH_ZAZAKI,
            KURDISH_LAKI,
        )

        val nonKurdishLanguages: List<AppLanguage> = listOf(
            ARABIC,
            ENGLISH,
        )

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
    AUTO("auto", "Auto", "Auto (کوردی / AR / EN)", null),
    KURDISH_SORANI("ckb", "سۆرانی", "کوردی (سۆرانی)", "ckb-IQ"),
    KURDISH_KURMANJI("kmr", "بادینی", "کوردی بادینی", "kmr-IQ"),
    KURDISH_HAWRAMI("hac", "هەورامی", "کوردی هەورامی", "ckb-IQ"),
    KURDISH_ZAZAKI("diq", "زازاکی", "کوردی زازاکی", "ckb-IQ"),
    KURDISH_LAKI("lki", "لەکی", "کوردی لەکی", "ckb-IQ"),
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
