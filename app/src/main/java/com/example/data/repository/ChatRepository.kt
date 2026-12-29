package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AiMemoryItem
import com.example.data.model.AppLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.DailyUsage
import com.example.data.model.MemoryCategory
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import com.example.ui.theme.AppThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "ChatRepository"

class ChatRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth,
) : ChatDataSource {

    override val isCloudBacked: Boolean = true

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        appContext = context.applicationContext,
    )

    private val thumbnailDir: File
        get() = File(appContext.filesDir, "chat_thumbnails").apply {
            if (!exists()) mkdirs()
        }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun refreshUserProfile(userId: String): Result<UserProfile?> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user profile read blocked." }
            val snapshot = db.collection("users").document(uid).get().await()
            val profile = snapshot.toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    override suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String,
        defaultLanguage: AppLanguage,
        defaultTheme: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user profile initialization blocked." }
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(120),
                    "email" to email.take(200),
                    "preferredLanguage" to defaultLanguage.code,
                    "themeMode" to defaultTheme.id,
                    "saveHistoryEnabled" to saveHistoryEnabled,
                    "voiceAutoReadEnabled" to voiceAutoReadEnabled,
                    "subscriptionTier" to PlanTier.FREE.code,
                    "subscriptionStatus" to "inactive",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateUserSettings(
        userId: String,
        preferredLanguage: AppLanguage,
        themeMode: AppThemeMode,
        saveHistoryEnabled: Boolean,
        voiceAutoReadEnabled: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user profile update blocked." }
            db.collection("users").document(uid).update(
                mapOf(
                    "preferredLanguage" to preferredLanguage.code,
                    "themeMode" to themeMode.id,
                    "saveHistoryEnabled" to saveHistoryEnabled,
                    "voiceAutoReadEnabled" to voiceAutoReadEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override fun observeDailyUsage(userId: String, dateKey: String): Flow<DailyUsage> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/usage/$dateKey"
        emitAll(
            db.collection("users").document(uid)
                .collection("usage").document(dateKey)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        DailyUsage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ) ?: DailyUsage(id = dateKey, userId = uid, dateKey = dateKey)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun consumeDailyQuota(
        userId: String,
        dateKey: String,
        limits: PlanLimits,
        chatDelta: Int,
        imageDelta: Int,
        pdfDelta: Int,
        imageGenDelta: Int,
    ): Result<DailyUsage> {
        val docPath = "users/$userId/usage/$dateKey"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user usage write blocked." }
            val usageRef = db.collection("users").document(uid).collection("usage").document(dateKey)
            val updated = db.runTransaction { txn ->
                val snap = txn.get(usageRef)
                val currentChat = (snap.getLong("chatCount") ?: 0L)
                val currentImg = (snap.getLong("imageUploadCount") ?: 0L)
                val currentPdf = (snap.getLong("pdfAnalysisCount") ?: 0L)
                val currentImgGen = (snap.getLong("imageGenCount") ?: 0L)
                val currentTokens = (snap.getLong("tokensEstimate") ?: 0L)

                val nextChat = currentChat + chatDelta
                val nextImg = currentImg + imageDelta
                val nextPdf = currentPdf + pdfDelta
                val nextImgGen = currentImgGen + imageGenDelta

                if (nextChat > limits.maxDailyChats) {
                    throw QuotaLimitExceededException("chat", limits.maxDailyChats, limits.tier)
                }
                if (nextImg > limits.maxDailyImageUploads) {
                    throw QuotaLimitExceededException("image", limits.maxDailyImageUploads, limits.tier)
                }
                if (nextPdf > limits.maxDailyPdfAnalyses) {
                    throw QuotaLimitExceededException("pdf", limits.maxDailyPdfAnalyses, limits.tier)
                }
                if (nextImgGen > limits.maxDailyImageGenerations) {
                    throw QuotaLimitExceededException("image_gen", limits.maxDailyImageGenerations, limits.tier)
                }

                val payload = mapOf(
                    "userId" to uid,
                    "dateKey" to dateKey,
                    "chatCount" to nextChat,
                    "imageUploadCount" to nextImg,
                    "pdfAnalysisCount" to nextPdf,
                    "imageGenCount" to nextImgGen,
                    "tokensEstimate" to currentTokens,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (snap.exists()) {
                    txn.update(usageRef, payload)
                } else {
                    txn.set(usageRef, payload)
                }

                DailyUsage(
                    id = dateKey,
                    userId = uid,
                    dateKey = dateKey,
                    chatCount = nextChat,
                    imageUploadCount = nextImg,
                    pdfAnalysisCount = nextPdf,
                    imageGenCount = nextImgGen,
                    tokensEstimate = currentTokens,
                )
            }.await()
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: QuotaLimitExceededException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun recordTokenEstimate(
        userId: String,
        dateKey: String,
        tokensDelta: Int,
    ): Result<Unit> {
        if (tokensDelta <= 0) return Result.success(Unit)
        val docPath = "users/$userId/usage/$dateKey"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val usageRef = db.collection("users").document(uid).collection("usage").document(dateKey)
            val safeDelta = tokensDelta.coerceIn(1, 50_000).toLong()
            db.runTransaction { txn ->
                val snap = txn.get(usageRef)
                if (!snap.exists()) return@runTransaction
                val currentTokens = snap.getLong("tokensEstimate") ?: 0L
                val nextTokens = (currentTokens + safeDelta).coerceAtMost(5_000_000L)
                txn.update(
                    usageRef,
                    mapOf(
                        "tokensEstimate" to nextTokens,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observeMemories(userId: String): Flow<List<AiMemoryItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AiMemoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addMemory(
        userId: String,
        content: String,
        category: MemoryCategory,
    ): Result<Unit> {
        var docPath = "users/$userId/memories"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val clean = content.trim().take(240)
            require(clean.isNotEmpty()) { "Memory note cannot be empty." }
            val ref = db.collection("users").document(uid).collection("memories").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "content" to clean,
                    "category" to category.code,
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun toggleMemory(
        userId: String,
        memoryId: String,
        enabled: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("memories").document(memoryId)
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("memories").document(memoryId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/conversations"
        emitAll(
            db.collection("users").document(uid).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Conversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { msg ->
                        if (msg.hasImage) {
                            val thumbFile = File(thumbnailDir, "${msg.id}.jpg")
                            if (thumbFile.exists()) msg.copy(localImagePath = thumbFile.absolutePath)
                            else msg
                        } else {
                            msg
                        }
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun createConversation(
        userId: String,
        title: String,
        preview: String,
        languageCode: String,
    ): Result<String> {
        var docPath = "users/$userId/conversations"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user conversation create blocked." }
            val safeTitle = title.trim().ifBlank { "New Chat" }.take(120)
            val safePreview = preview.trim().take(300)
            val docRef = db.collection("users").document(uid).collection("conversations").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "lastMessagePreview" to safePreview,
                "languageCode" to languageCode,
                "messageCount" to 0L,
                "pinned" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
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
        var docPath = "users/$userId/conversations/$conversationId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user message create blocked." }
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank." }
            require(role == "user" || role == "model") { "Invalid message role." }

            val safeText = text.take(32000).let {
                if (it.isEmpty() && !hasImage) " " else it
            }

            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            val msgRef = convRef.collection("messages").document()
            docPath = msgRef.path

            val payload = mapOf(
                "userId" to uid,
                "conversationId" to conversationId,
                "role" to role,
                "text" to safeText,
                "hasImage" to hasImage,
                "imageLabel" to imageLabel?.take(200),
                "languageHint" to languageHint,
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            msgRef.set(payload).await()

            if (thumbnailBitmap != null && hasImage) {
                saveLocalThumbnail(msgRef.id, thumbnailBitmap)
            }

            val preview = safeText.ifBlank { imageLabel ?: "Image" }.replace('\n', ' ').take(300)
            convRef.update(
                mapOf(
                    "lastMessagePreview" to preview,
                    "messageCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun renameConversation(
        userId: String,
        conversationId: String,
        newTitle: String,
    ): Result<Unit> {
        val docPath = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val safeTitle = newTitle.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Title cannot be empty." }
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .update(
                    mapOf(
                        "title" to safeTitle,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun togglePinConversation(
        userId: String,
        conversationId: String,
        pinned: Boolean,
    ): Result<Unit> {
        val docPath = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val docPath = "users/$userId/conversations/$conversationId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            val messages = convRef.collection("messages").get().await()
            for (chunk in messages.documents.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { doc ->
                    File(thumbnailDir, "${doc.id}.jpg").delete()
                    batch.delete(doc.reference)
                }
                batch.commit().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearAllHistory(userId: String): Result<Unit> {
        val colPath = "users/$userId/conversations"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val conversations = db.collection("users").document(uid)
                .collection("conversations").get().await()
            for (conv in conversations.documents) {
                val msgs = conv.reference.collection("messages").get().await()
                for (chunk in msgs.documents.chunked(400)) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
                conv.reference.delete().await()
            }
            withContext(Dispatchers.IO) {
                thumbnailDir.listFiles()?.forEach { it.delete() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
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
