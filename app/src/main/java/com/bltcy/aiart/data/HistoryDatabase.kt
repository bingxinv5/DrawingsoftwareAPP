package com.bltcy.aiart.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history_table")
data class HistoryEntity(
    @PrimaryKey val taskId: String,
    val prompt: String,
    val model: String,
    val localUri: String? = null,
    val status: String = "PENDING", // PENDING, SUCCESS, FAILED
    val createdAt: Long = System.currentTimeMillis()
)

// ========== Chat Entities ==========

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String = "新对话",
    val model: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [ForeignKey(
        entity = ChatSessionEntity::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,       // "user", "assistant", "system"
    val content: String,
    val imageUris: String? = null,  // JSON array of image URI strings
    val fileUris: String? = null,   // JSON array of file URI strings
    val isStreaming: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

// ========== Video Entity ==========

@Entity(tableName = "video_history")
data class VideoHistoryEntity(
    @PrimaryKey val taskId: String,
    val prompt: String,
    val model: String,
    val mode: String = "text2video",  // "text2video" / "image2video"
    val duration: Int = 5,            // 视频时长(秒)
    val resolution: String = "720p",
    val localUri: String? = null,     // 本地视频路径
    val coverUri: String? = null,     // 封面图本地路径
    val status: String = "PENDING",   // PENDING, SUCCESS, FAILED
    val createdAt: Long = System.currentTimeMillis()
)

// ========== DAOs ==========

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(history: HistoryEntity)

    @Query("SELECT * FROM history_table ORDER BY createdAt DESC")
    fun getAllHistories(): Flow<List<HistoryEntity>>
    
    @Query("SELECT * FROM history_table WHERE taskId = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): HistoryEntity?

    @Query("UPDATE history_table SET localUri = :uri, status = :status WHERE taskId = :taskId")
    suspend fun updateTaskSuccess(taskId: String, uri: String, status: String = "SUCCESS")
    
    @Query("UPDATE history_table SET status = :status WHERE taskId = :taskId")
    suspend fun updateTaskStatus(taskId: String, status: String)

    @Delete
    suspend fun deleteHistory(history: HistoryEntity)
}

@Dao
interface ChatDao {
    // ---- Sessions ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity)

    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun getAllSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Query("UPDATE chat_sessions SET title = :title WHERE id = :id")
    suspend fun updateSessionTitle(id: String, title: String)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSessionUpdatedAt(id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    // ---- Messages ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    fun getMessagesBySession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY createdAt ASC")
    suspend fun getMessagesBySessionList(sessionId: String): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET content = :content, isStreaming = :isStreaming WHERE id = :id")
    suspend fun updateMessageContent(id: String, content: String, isStreaming: Boolean = false)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesBySession(sessionId: String)

    @Query("SELECT COUNT(*) FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun getMessageCount(sessionId: String): Int

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND createdAt >= :timestamp")
    suspend fun deleteMessagesAfter(sessionId: String, timestamp: Long)
}

// ========== Video DAO ==========

@Dao
interface VideoDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideo(entity: VideoHistoryEntity)

    @Query("SELECT * FROM video_history ORDER BY createdAt DESC")
    fun getAllVideos(): Flow<List<VideoHistoryEntity>>

    @Query("SELECT * FROM video_history WHERE status = 'PENDING'")
    suspend fun getPendingVideos(): List<VideoHistoryEntity>

    @Query("SELECT * FROM video_history WHERE taskId = :taskId LIMIT 1")
    suspend fun getVideoByTaskId(taskId: String): VideoHistoryEntity?

    @Query("SELECT * FROM video_history WHERE taskId = :taskId LIMIT 1")
    fun observeVideoByTaskId(taskId: String): Flow<VideoHistoryEntity?>

    @Query("UPDATE video_history SET localUri = :uri, coverUri = :coverUri, status = :status WHERE taskId = :taskId")
    suspend fun updateVideoSuccess(taskId: String, uri: String, coverUri: String? = null, status: String = "SUCCESS")

    @Query("UPDATE video_history SET status = :status WHERE taskId = :taskId")
    suspend fun updateVideoStatus(taskId: String, status: String)

    @Update
    suspend fun updateVideo(entity: VideoHistoryEntity)

    @Delete
    suspend fun deleteVideo(entity: VideoHistoryEntity)
}

// ========== Database ==========

@Database(
    entities = [HistoryEntity::class, ChatSessionEntity::class, ChatMessageEntity::class, VideoHistoryEntity::class],
    version = 3,
    exportSchema = false
)
abstract class HistoryDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun chatDao(): ChatDao
    abstract fun videoDao(): VideoDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `chat_sessions` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `title` TEXT NOT NULL DEFAULT '新对话',
                        `model` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `chat_messages` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `sessionId` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `imageUris` TEXT,
                        `fileUris` TEXT,
                        `isStreaming` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY (`sessionId`) REFERENCES `chat_sessions`(`id`) ON DELETE CASCADE
                    )
                """.trimIndent())

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_sessionId` ON `chat_messages` (`sessionId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `video_history` (
                        `taskId` TEXT NOT NULL PRIMARY KEY,
                        `prompt` TEXT NOT NULL,
                        `model` TEXT NOT NULL,
                        `mode` TEXT NOT NULL DEFAULT 'text2video',
                        `duration` INTEGER NOT NULL DEFAULT 5,
                        `resolution` TEXT NOT NULL DEFAULT '720p',
                        `localUri` TEXT,
                        `coverUri` TEXT,
                        `status` TEXT NOT NULL DEFAULT 'PENDING',
                        `createdAt` INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())
            }
        }
    }
}
