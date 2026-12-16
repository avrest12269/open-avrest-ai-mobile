package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AppLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

private const val TAG = "ChatRepository"

class ChatRepository(
    private val db: FirebaseFirestore,
    private val appContext: Context,
    private val auth: FirebaseAuth = Firebase.auth,
) {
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

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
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

    suspend fun ensureUserProfile(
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

    suspend fun updateUserSettings(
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

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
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

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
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

    suspend fun createConversation(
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

    suspend fun appendMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        hasImage: Boolean,
        imageLabel: String?,
        languageHint: String,
        thumbnailBitmap: Bitmap? = null,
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

    suspend fun renameConversation(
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

    suspend fun togglePinConversation(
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

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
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

    suspend fun clearAllHistory(userId: String): Result<Unit> {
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

    suspend fun decodeScaledBitmap(uri: Uri, maxDimension: Int = 1280): Bitmap? =
        withContext(Dispatchers.IO) {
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
                    1f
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

    private suspend fun saveLocalThumbnail(messageId: String, bitmap: Bitmap) {
        withContext(Dispatchers.IO) {
            try {
                val maxThumb = 480
                val scale = minOf(
                    maxThumb.toFloat() / bitmap.width,
                    maxThumb.toFloat() / bitmap.height,
                    1f
                )
                val thumb = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt().coerceAtLeast(1),
                        (bitmap.height * scale).toInt().coerceAtLeast(1),
                        true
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
}
