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
    /** Missão em segundo plano à qual o passo pertence (v3). */
    val missionId: Long? = null,
    val step: String,
    /** "executando", "ok", "erro", "autorizacao" ou "info". */
    val status: String,
    val detail: String,
    val timestamp: Long
)


// ---------------------------------------------------------------------------
// Missões em segundo plano (v3): trabalho persistente que continua com a
// interface fechada (WorkManager) e retoma do estado salvo.
// ---------------------------------------------------------------------------

@Entity(tableName = "missions")
data class MissionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Objetivo dado pelo Bruno, em linguagem natural. */
    val objective: String,
    /** Plano registrado pelo agente (atualizado durante a execução). */
    val plan: String,
    /** pendente/executando/pausada/aguardando_autorizacao/concluida/falhou/cancelada. */
    val status: String,
    /** Último andamento legível (para a tela e a notificação). */
    val progress: String,
    /** Relatório final quando conclui/falha/pausa. */
    val report: String,
    /** Ação sensível esperando decisão do Bruno (se houver). */
    val pendingAuthorization: String?,
    /** "aprovada"/"recusada" quando o Bruno decide; consumido na retomada. */
    val authorizationDecision: String?,
    val conversationId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val startedAt: Long?,
    val finishedAt: Long?
)

@Entity(tableName = "mission_steps")
data class MissionStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val missionId: Long,
    val description: String,
    /** nuvem/local/pausavel/precisa_usuario (ver StepKind). */
    val kind: String,
    /** ok/erro/autorizacao/info. */
    val status: String,
    val result: String,
    val timestamp: Long
)

@Dao
interface MissionDao {
    @Query("SELECT * FROM missions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MissionEntity>>

    @Query("SELECT * FROM missions WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): MissionEntity?

    @Query(
        "SELECT * FROM missions WHERE status IN " +
            "('pendente', 'executando', 'pausada', 'aguardando_autorizacao') " +
            "ORDER BY updatedAt DESC"
    )
    suspend fun resumable(): List<MissionEntity>

    @Insert
    suspend fun insert(mission: MissionEntity): Long

    @Query(
        "UPDATE missions SET status = :status, progress = :progress, " +
            "report = :report, plan = :plan, updatedAt = :updatedAt, " +
            "startedAt = :startedAt, finishedAt = :finishedAt WHERE id = :id"
    )
    suspend fun updateState(
        id: Long,
        status: String,
        progress: String,
        report: String,
        plan: String,
        updatedAt: Long,
        startedAt: Long?,
        finishedAt: Long?
    )

    @Query(
        "UPDATE missions SET pendingAuthorization = :pending, " +
            "authorizationDecision = :decision, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateAuthorization(
        id: Long,
        pending: String?,
        decision: String?,
        updatedAt: Long
    )

    @Query("DELETE FROM missions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface MissionStepDao {
    @Insert
    suspend fun insert(step: MissionStepEntity): Long

    @Query(
        "SELECT * FROM mission_steps WHERE missionId = :missionId " +
            "ORDER BY timestamp ASC, id ASC"
    )
    fun observeByMission(missionId: Long): Flow<List<MissionStepEntity>>

    @Query(
        "SELECT * FROM mission_steps WHERE missionId = :missionId " +
            "ORDER BY timestamp ASC, id ASC"
    )
    suspend fun byMission(missionId: Long): List<MissionStepEntity>

    @Query("DELETE FROM mission_steps WHERE missionId = :missionId")
    suspend fun deleteByMission(missionId: Long)
}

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


/**
 * Migração 2 → 3: cria missões e etapas de missão e liga o registro de
 * execução às missões, sem apagar nada do que já existe.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `missions` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`objective` TEXT NOT NULL, " +
                "`plan` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`progress` TEXT NOT NULL, " +
                "`report` TEXT NOT NULL, " +
                "`pendingAuthorization` TEXT, " +
                "`authorizationDecision` TEXT, " +
                "`conversationId` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, " +
                "`startedAt` INTEGER, " +
                "`finishedAt` INTEGER)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `mission_steps` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`missionId` INTEGER NOT NULL, " +
                "`description` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`result` TEXT NOT NULL, " +
                "`timestamp` INTEGER NOT NULL)"
        )
        db.execSQL(
            "ALTER TABLE `execution_logs` ADD COLUMN `missionId` INTEGER"
        )
    }
}


// ---------------------------------------------------------------------------
// Judicial (v4): processos públicos monitorados (DataJud/CNJ).
// ---------------------------------------------------------------------------

@Entity(tableName = "monitored_processes", indices = [Index(value = ["numero"], unique = true)])
data class MonitoredProcessEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Número CNJ só com dígitos (20). */
    val numero: String,
    val tribunalAlias: String,
    val tribunalNome: String,
    val apelido: String,
    /** Assinatura da última movimentação conhecida (data|nome). */
    val ultimaMovimentacao: String,
    val ultimoResumo: String,
    val ativo: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastCheckedAt: Long?
)

@Dao
interface MonitoredProcessDao {
    @Query("SELECT * FROM monitored_processes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MonitoredProcessEntity>>

    @Query("SELECT * FROM monitored_processes WHERE ativo = 1 ORDER BY updatedAt DESC")
    suspend fun active(): List<MonitoredProcessEntity>

    @Query("SELECT * FROM monitored_processes WHERE numero = :numero LIMIT 1")
    suspend fun byNumero(numero: String): MonitoredProcessEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(process: MonitoredProcessEntity): Long

    @Query(
        "UPDATE monitored_processes SET ultimaMovimentacao = :assinatura, " +
            "ultimoResumo = :resumo, updatedAt = :updatedAt, lastCheckedAt = :checkedAt " +
            "WHERE id = :id"
    )
    suspend fun updateCheck(
        id: Long, assinatura: String, resumo: String, updatedAt: Long, checkedAt: Long
    )

    @Query("UPDATE monitored_processes SET ativo = :ativo, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setAtivo(id: Long, ativo: Boolean, updatedAt: Long)

    @Query("DELETE FROM monitored_processes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

// ---------------------------------------------------------------------------
// Aprendizado (v4): resultado de missões/delegações/tarefas + lições.
// ---------------------------------------------------------------------------

@Entity(tableName = "learning_records")
data class LearningRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** missao/delegacao/tarefa/chat. */
    val origem: String,
    val titulo: String,
    /** sucesso/falha/parcial. */
    val resultado: String,
    val motivo: String,
    val licao: String,
    val createdAt: Long
)

@Dao
interface LearningDao {
    @Insert
    suspend fun insert(record: LearningRecordEntity): Long

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<LearningRecordEntity>>

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<LearningRecordEntity>
}

/**
 * Migração 3 → 4: processos judiciais monitorados e registros de
 * aprendizado, sem apagar nada do que já existe.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `monitored_processes` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`numero` TEXT NOT NULL, " +
                "`tribunalAlias` TEXT NOT NULL, " +
                "`tribunalNome` TEXT NOT NULL, " +
                "`apelido` TEXT NOT NULL, " +
                "`ultimaMovimentacao` TEXT NOT NULL, " +
                "`ultimoResumo` TEXT NOT NULL, " +
                "`ativo` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, " +
                "`lastCheckedAt` INTEGER)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_monitored_processes_numero` " +
                "ON `monitored_processes` (`numero`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `learning_records` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`origem` TEXT NOT NULL, " +
                "`titulo` TEXT NOT NULL, " +
                "`resultado` TEXT NOT NULL, " +
                "`motivo` TEXT NOT NULL, " +
                "`licao` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL)"
        )
    }
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryEntity::class,
        TaskEntity::class,
        ExecutionLogEntity::class,
        MissionEntity::class,
        MissionStepEntity::class,
        MonitoredProcessEntity::class,
        LearningRecordEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun taskDao(): TaskDao
    abstract fun executionLogDao(): ExecutionLogDao
    abstract fun missionDao(): MissionDao
    abstract fun missionStepDao(): MissionStepDao
    abstract fun monitoredProcessDao(): MonitoredProcessDao
    abstract fun learningDao(): LearningDao
}
