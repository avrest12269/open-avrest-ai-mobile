package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.data.local.GuestChatDao
import com.example.data.local.GuestChatDatabase
import com.example.data.local.GuestConversationEntity
import com.example.data.local.GuestMessageEntity
import com.example.data.model.AiMemoryItem
import com.example.data.model.AppLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.DailyUsage
import com.example.data.model.MemoryCategory
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import com.example.data.preferences.UserPreferencesStore
import com.example.ui.theme.AppThemeMode
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import java.util.UUID

private const val TAG = "GuestChatRepository"
const val GUEST_USER_ID = "guest_local_user"

class QuotaLimitExceededException(
    val quotaType: String,
    val limit: Int,
    val tier: PlanTier,
) : IllegalStateException("Daily $quotaType limit reached ($limit/day on ${tier.code} plan).")

class GuestChatRepository(
    private val appContext: Context,
    private val preferencesStore: UserPreferencesStore = UserPreferencesStore(appContext),
    private val dao: GuestChatDao = GuestChatDatabase.getInstance(appContext).guestChatDao(),
) : ChatDataSource {

    override val isCloudBacked: Boolean = false

    private val thumbnailDir: File
        get() = File(appContext.filesDir, "guest_thumbnails").apply {
            if (!exists()) mkdirs()
        }

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flowOf(null)

    override suspend fun refreshUserProfile(userId: String): Result<UserProfile?> = Result.success(null)

    override suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String,
        defaultLanguage: AppLanguage,
        defaultTheme: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun updateUserSettings(
        userId: String,
        preferredLanguage: AppLanguage,
        themeMode: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit> = Result.success(Unit)

    override fun observeDailyUsage(userId: String, dateKey: String): Flow<DailyUsage> =
        preferencesStore.observeGuestDailyUsage(dateKey)

    override suspend fun consumeDailyQuota(
        userId: String,
        dateKey: String,
        limits: PlanLimits,
        chatDelta: Int,
        imageDelta: Int,
        pdfDelta: Int,
        imageGenDelta: Int,
    ): Result<DailyUsage> {
        return try {
            val current = preferencesStore.observeGuestDailyUsage(dateKey).first()
            val nextChat = current.chatCount + chatDelta
            val nextImg = current.imageUploadCount + imageDelta
            val nextPdf = current.pdfAnalysisCount + pdfDelta
            val nextImgGen = current.imageGenCount + imageGenDelta

            if (nextChat > limits.maxDailyChats) {
                return Result.failure(QuotaLimitExceededException("chat", limits.maxDailyChats, limits.tier))
            }
            if (nextImg > limits.maxDailyImageUploads) {
                return Result.failure(QuotaLimitExceededException("image", limits.maxDailyImageUploads, limits.tier))
            }
            if (nextPdf > limits.maxDailyPdfAnalyses) {
                return Result.failure(QuotaLimitExceededException("pdf", limits.maxDailyPdfAnalyses, limits.tier))
            }
            if (nextImgGen > limits.maxDailyImageGenerations) {
                return Result.failure(QuotaLimitExceededException("image_gen", limits.maxDailyImageGenerations, limits.tier))
            }

            preferencesStore.incrementGuestUsage(
                dateKey = dateKey,
                chatDelta = chatDelta,
                imageDelta = imageDelta,
                pdfDelta = pdfDelta,
                imageGenDelta = imageGenDelta,
            )
            Result.success(
                current.copy(
                    chatCount = nextChat,
                    imageUploadCount = nextImg,
                    pdfAnalysisCount = nextPdf,
                    imageGenCount = nextImgGen,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun recordTokenEstimate(
        userId: String,
        dateKey: String,
        tokensDelta: Int,
    ): Result<Unit> {
        return try {
            if (tokensDelta > 0) {
                preferencesStore.incrementGuestUsage(dateKey = dateKey, tokensDelta = tokensDelta)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observeMemories(userId: String): Flow<List<AiMemoryItem>> =
        preferencesStore.guestMemories

    override suspend fun addMemory(
        userId: String,
        content: String,
        category: MemoryCategory,
    ): Result<Unit> {
        return try {
            val clean = content.trim().take(240)
            require(clean.isNotEmpty()) { "Memory note cannot be empty." }
            preferencesStore.addGuestMemory(clean, category)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun toggleMemory(
        userId: String,
        memoryId: String,
        enabled: Boolean,
    ): Result<Unit> {
        return try {
            preferencesStore.toggleGuestMemory(memoryId, enabled)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        return try {
            preferencesStore.deleteGuestMemory(memoryId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observeConversations(userId: String): Flow<List<Conversation>> =
        dao.observeConversations().map { entities ->
            entities.map { entity ->
                Conversation(
                    id = entity.id,
                    userId = GUEST_USER_ID,
                    title = entity.title,
                    lastMessagePreview = entity.lastMessagePreview,
                    languageCode = entity.languageCode,
                    messageCount = entity.messageCount,
                    pinned = entity.pinned,
                    createdAt = Timestamp(Date(entity.createdAtMillis)),
                    updatedAt = Timestamp(Date(entity.updatedAtMillis)),
                )
            }
        }

    override fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> =
        dao.observeMessages(conversationId).map { entities ->
            entities.map { entity ->
                val thumbPath = if (entity.hasImage) {
                    val file = File(thumbnailDir, "${entity.id}.jpg")
                    if (file.exists()) file.absolutePath else null
                } else {
                    null
                }
                ChatMessage(
                    id = entity.id,
                    userId = GUEST_USER_ID,
                    conversationId = entity.conversationId,
                    role = entity.role,
                    text = entity.text,
                    hasImage = entity.hasImage,
                    imageLabel = entity.imageLabel,
                    languageHint = entity.languageHint,
                    createdAt = Timestamp(Date(entity.createdAtMillis)),
                    localImagePath = thumbPath,
                )
            }
        }

    override suspend fun createConversation(
        userId: String,
        title: String,
        preview: String,
        languageCode: String,
    ): Result<String> {
        return try {
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val entity = GuestConversationEntity(
                id = id,
                title = title.trim().ifBlank { "New Chat" }.take(120),
                lastMessagePreview = preview.trim().take(300),
                languageCode = languageCode,
                messageCount = 0L,
                pinned = false,
                createdAtMillis = now,
                updatedAtMillis = now,
            )
            dao.insertConversation(entity)
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create guest conversation", e)
            Result.failure(e)
        }
    }

    override suspend fun appendMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        hasImage: Boolean,
        imageLabel: String?,
        languageHint: String,
        thumbnailBitmap: Bitmap?,
    ): Result<String> {
        return try {
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
            require(role == "user" || role == "model") { "Invalid message role." }

            val safeText = text.take(32000).let {
                if (it.isEmpty() && !hasImage) " " else it
            }
            val msgId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            dao.insertMessage(
                GuestMessageEntity(
                    id = msgId,
                    conversationId = conversationId,
                    role = role,
                    text = safeText,
                    hasImage = hasImage,
                    imageLabel = imageLabel?.take(200),
                    languageHint = languageHint,
                    createdAtMillis = now,
                )
            )

            if (thumbnailBitmap != null && hasImage) {
                saveLocalThumbnail(msgId, thumbnailBitmap)
            }

            val preview = safeText.ifBlank { imageLabel ?: "Image" }.replace('\n', ' ').take(300)
            dao.touchConversationOnNewMessage(
                conversationId = conversationId,
                preview = preview,
                updatedAtMillis = now,
            )
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to append guest message", e)
            Result.failure(e)
        }
    }

    override suspend fun renameConversation(
        userId: String,
        conversationId: String,
        newTitle: String,
    ): Result<Unit> {
        return try {
            val safeTitle = newTitle.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Title cannot be empty." }
            dao.renameConversation(
                conversationId = conversationId,
                title = safeTitle,
                updatedAtMillis = System.currentTimeMillis(),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to rename guest conversation", e)
            Result.failure(e)
        }
    }

    override suspend fun togglePinConversation(
        userId: String,
        conversationId: String,
        pinned: Boolean,
    ): Result<Unit> {
        return try {
            dao.setPinned(
                conversationId = conversationId,
                pinned = pinned,
                updatedAtMillis = System.currentTimeMillis(),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle pin on guest conversation", e)
            Result.failure(e)
        }
    }

    override suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        return try {
            val msgIds = dao.getMessageIdsForConversation(conversationId)
            withContext(Dispatchers.IO) {
                msgIds.forEach { msgId ->
                    File(thumbnailDir, "$msgId.jpg").delete()
                }
            }
            dao.deleteConversation(conversationId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete guest conversation", e)
            Result.failure(e)
        }
    }

    override suspend fun clearAllHistory(userId: String): Result<Unit> {
        return try {
            dao.deleteAllConversations()
            withContext(Dispatchers.IO) {
                thumbnailDir.listFiles()?.forEach { it.delete() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear guest history", e)
            Result.failure(e)
        }
    }

    override suspend fun decodeScaledBitmap(uri: Uri, maxDimension: Int): Bitmap? =
        decodeScaledBitmapFromUri(appContext, uri, maxDimension)

    override suspend fun readDocumentBytes(uri: Uri, maxBytes: Int): Pair<String, ByteArray>? =
        readDocumentBytesFromUri(appContext, uri, maxBytes)

    private suspend fun saveLocalThumbnail(messageId: String, bitmap: Bitmap) {
        saveCompressedThumbnail(thumbnailDir, messageId, bitmap)
    }
}

internal suspend fun decodeScaledBitmapFromUri(
    appContext: Context,
    uri: Uri,
    maxDimension: Int = 1280,
): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        val srcWidth = boundsOptions.outWidth
        val srcHeight = boundsOptions.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return@withContext null

        var inSampleSize = 1
        while (srcWidth / inSampleSize > maxDimension * 2 || srcHeight / inSampleSize > maxDimension * 2) {
            inSampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@withContext null

        val scale = minOf(
            maxDimension.toFloat() / decoded.width,
            maxDimension.toFloat() / decoded.height,
            1f,
        )
        if (scale < 1f) {
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to decode selected image", e)
        null
    }
}

internal suspend fun saveCompressedThumbnail(
    thumbnailDir: File,
    messageId: String,
    bitmap: Bitmap,
) {
    withContext(Dispatchers.IO) {
        try {
            val maxThumb = 480
            val scale = minOf(
                maxThumb.toFloat() / bitmap.width,
                maxThumb.toFloat() / bitmap.height,
                1f,
            )
            val thumb = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)
            FileOutputStream(File(thumbnailDir, "$messageId.jpg")).use { fos ->
                fos.write(out.toByteArray())
            }
            if (thumb != bitmap) thumb.recycle()
        } catch (e: Exception) {
            Log.w(TAG, "Could not cache local thumbnail", e)
        }
    }
}

internal suspend fun readDocumentBytesFromUri(
    appContext: Context,
    uri: Uri,
    maxBytes: Int = 15 * 1024 * 1024,
): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
    try {
        var displayName = "document.pdf"
        var declaredSize = -1L
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    declaredSize = cursor.getLong(sizeIdx)
                }
            }
        }
        if (declaredSize > maxBytes.toLong()) {
            Log.w(TAG, "Document exceeds max size ($declaredSize > $maxBytes bytes)")
            return@withContext null
        }

        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    Log.w(TAG, "Document stream exceeded max size ($maxBytes bytes)")
                    return@withContext null
                }
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) null else displayName.take(120) to bytes
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to read selected document", e)
        null
    }
}

