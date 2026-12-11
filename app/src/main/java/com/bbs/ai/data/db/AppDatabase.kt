package com.bbs.ai.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Conversas (v1 — preservadas)
// ---------------------------------------------------------------------------

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    /** "user" ou "assistant" (padrão OpenAI). */
    val role: String,
    val content: String,
    val timestamp: Long
)

// ---------------------------------------------------------------------------
// Memória persistente (v2): fatos duráveis — preferências, projetos,
// decisões. A chave é única: salvar de novo atualiza o valor.
// ---------------------------------------------------------------------------

@Entity(
    tableName = "memories",
    indices = [Index(value = ["key"], unique = true)]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val value: String,
    /** "preferencia", "projeto", "decisao" ou "fato". */
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
)

// ---------------------------------------------------------------------------
// Tarefas (v2): trabalhos que a BBS IA executa, com andamento salvo para
// continuar depois de uma interrupção.
// ---------------------------------------------------------------------------

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String,
    /** "pendente", "em_andamento", "concluida", "bloqueada" ou "cancelada". */
    val status: String,
    /** Última nota de andamento (o que já foi feito / o que falta). */
    val progress: String,
    val conversationId: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

// ---------------------------------------------------------------------------
// Registro de execução (v2): cada passo do agente fica gravado, para o
// painel mostrar o andamento e o trabalho poder ser retomado.
// ---------------------------------------------------------------------------

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long?,
    val taskId: Long?,
    val step: String,
    /** "executando", "ok", "erro", "autorizacao" ou "info". */
    val status: String,
    val detail: String,
    val timestamp: Long
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeByConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun lastMessages(conversationId: Long, limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteByConversation(conversationId: Long)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<MemoryEntity>

    @Query(
        "SELECT * FROM memories WHERE key LIKE '%' || :term || '%' " +
            "OR value LIKE '%' || :term || '%' ORDER BY updatedAt DESC LIMIT :limit"
    )
    suspend fun search(term: String, limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE key = :key LIMIT 1")
    suspend fun byKey(key: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(memory: MemoryEntity): Long

    @Query("DELETE FROM memories WHERE key = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status IN ('pendente', 'em_andamento', 'bloqueada') ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun active(limit: Int): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): TaskEntity?

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Query(
        "UPDATE tasks SET status = :status, progress = :progress, updatedAt = :updatedAt " +
            "WHERE id = :id"
    )
    suspend fun updateStatus(id: Long, status: String, progress: String, updatedAt: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ExecutionLogDao {
    @Insert
    suspend fun insert(log: ExecutionLogEntity): Long

    @Query("SELECT * FROM execution_logs WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC LIMIT :limit")
    suspend fun byConversation(conversationId: Long, limit: Int): List<ExecutionLogEntity>
}

/**
 * Migração 1 → 2: cria memória, tarefas e registro de execução
 * sem apagar conversas nem mensagens existentes.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `memories` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`key` TEXT NOT NULL, " +
                "`value` TEXT NOT NULL, " +
                "`category` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_memories_key` ON `memories` (`key`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `tasks` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`description` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`progress` TEXT NOT NULL, " +
                "`conversationId` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `execution_logs` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`conversationId` INTEGER, " +
                "`taskId` INTEGER, " +
                "`step` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`detail` TEXT NOT NULL, " +
                "`timestamp` INTEGER NOT NULL)"
        )
    }
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryEntity::class,
        TaskEntity::class,
        ExecutionLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun taskDao(): TaskDao
    abstract fun executionLogDao(): ExecutionLogDao
}
