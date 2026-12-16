package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "guest_conversations")
data class GuestConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val lastMessagePreview: String,
    val languageCode: String,
    val messageCount: Long,
    val pinned: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(
    tableName = "guest_messages",
    foreignKeys = [
        ForeignKey(
            entity = GuestConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["conversationId", "createdAtMillis"])],
)
data class GuestMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val text: String,
    val hasImage: Boolean,
    val imageLabel: String?,
    val languageHint: String,
    val createdAtMillis: Long,
)

@Dao
interface GuestChatDao {
    @Query("SELECT * FROM guest_conversations ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeConversations(): Flow<List<GuestConversationEntity>>

    @Query("SELECT * FROM guest_messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeMessages(conversationId: String): Flow<List<GuestMessageEntity>>

    @Query("SELECT id FROM guest_messages WHERE conversationId = :conversationId")
    suspend fun getMessageIdsForConversation(conversationId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: GuestConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: GuestMessageEntity)

    @Query(
        "UPDATE guest_conversations " +
            "SET lastMessagePreview = :preview, messageCount = messageCount + 1, updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :conversationId"
    )
    suspend fun touchConversationOnNewMessage(
        conversationId: String,
        preview: String,
        updatedAtMillis: Long,
    )

    @Query("UPDATE guest_conversations SET title = :title, updatedAtMillis = :updatedAtMillis WHERE id = :conversationId")
    suspend fun renameConversation(conversationId: String, title: String, updatedAtMillis: Long)

    @Query("UPDATE guest_conversations SET pinned = :pinned, updatedAtMillis = :updatedAtMillis WHERE id = :conversationId")
    suspend fun setPinned(conversationId: String, pinned: Boolean, updatedAtMillis: Long)

    @Query("DELETE FROM guest_conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM guest_conversations")
    suspend fun deleteAllConversations()
}

@Database(
    entities = [GuestConversationEntity::class, GuestMessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class GuestChatDatabase : RoomDatabase() {
    abstract fun guestChatDao(): GuestChatDao

    companion object {
        @Volatile
        private var INSTANCE: GuestChatDatabase? = null

        fun getInstance(context: Context): GuestChatDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GuestChatDatabase::class.java,
                    "open_avrest_guest_chat.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
