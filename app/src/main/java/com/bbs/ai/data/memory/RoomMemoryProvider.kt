package com.bbs.ai.data.memory

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.MemoryEntity
import com.bbs.ai.domain.memory.MemoryProvider
import com.bbs.ai.domain.model.MemoryFact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Implementação da memória persistente usando Room (só neste aparelho). */
class RoomMemoryProvider(private val db: AppDatabase) : MemoryProvider {

    fun observeAll(): Flow<List<MemoryFact>> =
        db.memoryDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun remember(key: String, value: String, category: String) {
        val cleanKey = key.trim().lowercase().replace(' ', '_')
        require(cleanKey.isNotBlank()) { "A chave da memória não pode ficar vazia." }
        val now = System.currentTimeMillis()
        val existing = db.memoryDao().byKey(cleanKey)
        db.memoryDao().upsert(
            MemoryEntity(
                id = existing?.id ?: 0,
                key = cleanKey,
                value = value.trim(),
                category = normalizeCategory(category),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
        )
    }

    override suspend fun recall(query: String, limit: Int): List<MemoryFact> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .distinct()
            .take(6)
        if (terms.isEmpty()) return recent(limit)
        val found = LinkedHashMap<Long, MemoryFact>()
        for (term in terms) {
            db.memoryDao().search(term, limit).forEach { entity ->
                found[entity.id] = entity.toDomain()
            }
            if (found.size >= limit) break
        }
        return found.values.take(limit)
    }

    override suspend fun recent(limit: Int): List<MemoryFact> =
        db.memoryDao().recent(limit).map { it.toDomain() }

    override suspend fun forget(key: String): Boolean {
        val cleanKey = key.trim().lowercase().replace(' ', '_')
        val existing = db.memoryDao().byKey(cleanKey) ?: return false
        db.memoryDao().deleteById(existing.id)
        return true
    }

    private fun normalizeCategory(category: String): String =
        when (category.trim().lowercase()) {
            "preferencia", "preferência" -> "preferencia"
            "projeto" -> "projeto"
            "decisao", "decisão" -> "decisao"
            "licao", "lição", "aprendizado" -> "licao"
            else -> "fato"
        }

    private fun MemoryEntity.toDomain() = MemoryFact(
        id = id,
        key = key,
        value = value,
        category = category,
        updatedAt = updatedAt
    )
}
