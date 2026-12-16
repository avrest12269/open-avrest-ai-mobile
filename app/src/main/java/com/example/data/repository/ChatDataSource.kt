package com.example.data.repository

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.model.AppLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.UserProfile
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow

interface ChatDataSource {
    val isCloudBacked: Boolean

    fun observeUserProfile(userId: String): Flow<UserProfile?>

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String,
        defaultLanguage: AppLanguage,
        defaultTheme: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit>

    suspend fun updateUserSettings(
        userId: String,
        preferredLanguage: AppLanguage,
        themeMode: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit>

    fun observeConversations(userId: String): Flow<List<Conversation>>

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>>

    suspend fun createConversation(
        userId: String,
        title: String,
        preview: String,
        languageCode: String,
    ): Result<String>

    suspend fun appendMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        hasImage: Boolean,
        imageLabel: String?,
        languageHint: String,
        thumbnailBitmap: Bitmap? = null,
    ): Result<String>

    suspend fun renameConversation(
        userId: String,
        conversationId: String,
        newTitle: String,
    ): Result<Unit>

    suspend fun togglePinConversation(
        userId: String,
        conversationId: String,
        pinned: Boolean,
    ): Result<Unit>

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit>

    suspend fun clearAllHistory(userId: String): Result<Unit>

    suspend fun decodeScaledBitmap(uri: Uri, maxDimension: Int = 1280): Bitmap?
}
