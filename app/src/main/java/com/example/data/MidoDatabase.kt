package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

enum class MessageKind {
    TEXT, IMAGE, VIDEO, AUDIO, FILE, APK
}

enum class MessageStatus {
    SENDING, SENT, DELIVERED, READ, FAILED, CANCELLED
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val text: String = "",
    val senderIsMe: Boolean,
    val timestamp: Long,
    val kind: String = MessageKind.TEXT.name,
    val mediaPath: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0L,
    val mimeType: String? = null,
    val status: String = MessageStatus.SENT.name,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToSender: String? = null,
    val reactionsJson: String = "{}",
    val isEdited: Boolean = false,
    val isDeleted: Boolean = false,
    val voiceDurationMs: Long = 0L,
    val isDownloadedToDevice: Boolean = false
)

@Entity(tableName = "ai_messages")
data class AiMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "model"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val attachmentKind: String? = null,
    val attachmentName: String? = null,
    val attachmentSize: Long = 0L,
    val attachmentMimeType: String? = null,
    val attachmentPath: String? = null,
    val voiceDurationMs: Long = 0L
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: ChatMessageEntity)

    @Query("UPDATE chat_messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE chat_messages SET status = :status WHERE senderIsMe = 1 AND status != :status")
    suspend fun markAllSentAsRead(status: String = MessageStatus.READ.name)

    @Query("UPDATE chat_messages SET text = :newText, isEdited = 1 WHERE id = :id")
    suspend fun editMessage(id: String, newText: String)

    @Query("UPDATE chat_messages SET isDeleted = 1, text = '' WHERE id = :id")
    suspend fun markDeleted(id: String)

    @Query("UPDATE chat_messages SET reactionsJson = :reactionsJson WHERE id = :id")
    suspend fun updateReactions(id: String, reactionsJson: String)

    @Query("UPDATE chat_messages SET isDownloadedToDevice = 1 WHERE id = :id")
    suspend fun markDownloaded(id: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface AiChatDao {
    @Query("SELECT * FROM ai_messages ORDER BY timestamp ASC, id ASC")
    fun observeAiMessages(): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages ORDER BY timestamp ASC, id ASC")
    suspend fun getAllAiMessages(): List<AiMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAiMessage(message: AiMessageEntity): Long

    @Query("DELETE FROM ai_messages")
    suspend fun clearAiMessages()
}

@Database(
    entities = [ChatMessageEntity::class, AiMessageEntity::class],
    version = 2,
    exportSchema = false
)
abstract class MidoDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun aiChatDao(): AiChatDao

    companion object {
        @Volatile
        private var INSTANCE: MidoDatabase? = null

        fun getInstance(context: Context): MidoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MidoDatabase::class.java,
                    "mido_share_db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
