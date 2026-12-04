package com.sidra.fox.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.migration.Migration
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages", indices = [Index(value = ["conversationId", "timestamp"])])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val pinned: Boolean = false,
    val feedback: Int = 0,
    @ColumnInfo(defaultValue = "'default'") val conversationId: String = "default",
    val editedAt: Long? = null,
    val replyToMessageId: Long? = null,
    val attachmentUri: String? = null
)

@Entity(tableName = "knowledge_pairs", indices = [Index(value = ["questionKey"], unique = true)])
data class KnowledgeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val question: String,
    val answer: String,
    val source: String = "manual",
    @ColumnInfo(defaultValue = "''") val questionKey: String
)

@Entity(tableName = "conversations", indices = [Index(value = ["updatedAt"])])
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean = false,
    val pinned: Boolean = false,
    val projectId: String? = null
)

@Entity(tableName = "sidra_reminders", indices = [Index(value = ["triggerAt"])])
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerAt: Long,
    val createdAt: Long,
    val completed: Boolean = false
)

@Entity(tableName = "sidra_projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long
)

@Dao
interface SidraDao {
    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    suspend fun allMessages(): List<MessageEntity>

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun messagesForConversation(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Query("UPDATE chat_messages SET replyToMessageId = :replyId WHERE id = :messageId")
    suspend fun setReplyTo(messageId: Long, replyId: Long?)

    @Query("UPDATE chat_messages SET text = :text, editedAt = :editedAt WHERE id = :id")
    suspend fun editMessage(id: Long, text: String, editedAt: Long)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteMessage(id: Long)

    @Query("DELETE FROM chat_messages WHERE conversationId = :conversationId AND id >= :fromId")
    suspend fun deleteMessagesFrom(conversationId: String, fromId: Long)

    @Query("UPDATE chat_messages SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE chat_messages SET feedback = :feedback WHERE id = :id")
    suspend fun setFeedback(id: Long, feedback: Int)

    @Query("DELETE FROM chat_messages WHERE conversationId = :conversationId")
    suspend fun clearMessages(conversationId: String)

    @Query("SELECT * FROM knowledge_pairs ORDER BY id ASC")
    suspend fun allKnowledge(): List<KnowledgeEntity>

    @Query("SELECT COUNT(*) FROM knowledge_pairs")
    fun observeKnowledgeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM knowledge_pairs")
    suspend fun countKnowledgeNow(): Int

    @Query("SELECT questionKey FROM knowledge_pairs")
    suspend fun allKnowledgeKeys(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertKnowledge(items: List<KnowledgeEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertKnowledge(item: KnowledgeEntity): Long

    @Query("DELETE FROM knowledge_pairs")
    suspend fun clearKnowledge()

    @Query("SELECT DISTINCT source FROM knowledge_pairs")
    suspend fun knowledgeSources(): List<String>

    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY createdAt ASC")
    suspend fun allConversations(): List<ConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameConversation(id: String, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET archived = :archived, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean, updatedAt: Long)

    @Query("UPDATE conversations SET pinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setConversationPinned(id: String, pinned: Boolean, updatedAt: Long)

    @Query("UPDATE conversations SET projectId = :projectId WHERE id = :id")
    suspend fun moveConversationToProject(id: String, projectId: String?)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM chat_messages WHERE conversationId = :id")
    suspend fun deleteConversationMessages(id: String)

    @Query("SELECT * FROM sidra_reminders ORDER BY completed ASC, triggerAt ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM sidra_reminders WHERE completed = 0 AND triggerAt > :now ORDER BY triggerAt ASC")
    suspend fun activeFutureReminders(now: Long): List<ReminderEntity>

    @Insert
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Query("UPDATE sidra_reminders SET completed = :completed WHERE id = :id")
    suspend fun setReminderCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM sidra_reminders WHERE id = :id")
    suspend fun deleteReminder(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("SELECT * FROM sidra_projects ORDER BY createdAt DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM sidra_projects ORDER BY createdAt ASC")
    suspend fun allProjects(): List<ProjectEntity>

    @Query("DELETE FROM sidra_projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    @Query("UPDATE conversations SET projectId = NULL WHERE projectId = :projectId")
    suspend fun detachProject(projectId: String)

}

@Database(
    entities = [MessageEntity::class, KnowledgeEntity::class, ConversationEntity::class, ProjectEntity::class, ReminderEntity::class],
    version = 4,
    exportSchema = false
)
abstract class SidraDatabase : RoomDatabase() {
    abstract fun dao(): SidraDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN conversationId TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN editedAt INTEGER")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN replyToMessageId INTEGER")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN attachmentUri TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_chat_messages_conversationId_timestamp ON chat_messages(conversationId, timestamp)")
                db.execSQL("CREATE TABLE IF NOT EXISTS conversations (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, archived INTEGER NOT NULL, pinned INTEGER NOT NULL, projectId TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_conversations_updatedAt ON conversations(updatedAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sidra_projects (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                val now = System.currentTimeMillis()
                db.execSQL("INSERT OR IGNORE INTO conversations(id,title,createdAt,updatedAt,archived,pinned,projectId) VALUES('default','محادثة قديمة',$now,$now,0,1,NULL)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(knowledge_pairs)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) columns += cursor.getString(nameIndex)
                }
                if ("questionKey" !in columns) {
                    db.execSQL("ALTER TABLE knowledge_pairs ADD COLUMN questionKey TEXT NOT NULL DEFAULT ''")
                    db.execSQL("UPDATE knowledge_pairs SET questionKey = lower(trim(question))")
                    db.execSQL("UPDATE knowledge_pairs SET questionKey = questionKey || '#' || id WHERE questionKey IN (SELECT questionKey FROM knowledge_pairs GROUP BY questionKey HAVING COUNT(*) > 1)")
                } else {
                    db.execSQL("UPDATE knowledge_pairs SET questionKey = lower(trim(question)) || '#' || id WHERE questionKey IS NULL OR trim(questionKey) = ''")
                    db.execSQL("UPDATE knowledge_pairs SET questionKey = questionKey || '#' || id WHERE questionKey IN (SELECT questionKey FROM knowledge_pairs GROUP BY questionKey HAVING COUNT(*) > 1)")
                }
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_knowledge_pairs_questionKey ON knowledge_pairs(questionKey)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS sidra_reminders (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, triggerAt INTEGER NOT NULL, createdAt INTEGER NOT NULL, completed INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sidra_reminders_triggerAt ON sidra_reminders(triggerAt)")
            }
        }

        @Volatile private var INSTANCE: SidraDatabase? = null

        fun get(context: Context): SidraDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                SidraDatabase::class.java,
                "sidra_fox.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
        }
    }
}
