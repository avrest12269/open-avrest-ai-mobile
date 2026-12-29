package com.example.data.repository

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.model.AiMemoryItem
import com.example.data.model.AppLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.DailyUsage
import com.example.data.model.MemoryCategory
import com.example.data.model.PlanLimits
import com.example.data.model.UserProfile
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow

interface ChatDataSource {
    val isCloudBacked: Boolean

    fun observeUserProfile(userId: String): Flow<UserProfile?>

    suspend fun refreshUserProfile(userId: String): Result<UserProfile?>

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

    fun observeDailyUsage(userId: String, dateKey: String): Flow<DailyUsage>

    /**
     * Atomically reserves/increments daily usage counters and fails if the quota
     * for [limits] would be exceeded.
     */
    suspend fun consumeDailyQuota(
        userId: String,
        dateKey: String,
        limits: PlanLimits,
        chatDelta: Int = 0,
        imageDelta: Int = 0,
        pdfDelta: Int = 0,
        imageGenDelta: Int = 0,
    ): Result<DailyUsage>

    suspend fun recordTokenEstimate(
        userId: String,
        dateKey: String,
        tokensDelta: Int,
    ): Result<Unit>

    fun observeMemories(userId: String): Flow<List<AiMemoryItem>>

    suspend fun addMemory(
        userId: String,
        content: String,
        category: MemoryCategory,
    ): Result<Unit>

    suspend fun toggleMemory(
        userId: String,
        memoryId: String,
        enabled: Boolean,
    ): Result<Unit>

    suspend fun deleteMemory(
        userId: String,
        memoryId: String,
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

    suspend fun readDocumentBytes(uri: Uri, maxBytes: Int = 15 * 1024 * 1024): Pair<String, ByteArray>?
}
