package com.agnet.app.data.repo

import com.agnet.app.data.MemoryEntity
import com.agnet.app.data.db.MemoryDao
import kotlinx.coroutines.flow.Flow

/** 跨对话长期记忆仓库。 */
class MemoryRepository(private val dao: MemoryDao) {
    fun observeAll(): Flow<List<MemoryEntity>> = dao.observeAll()

    suspend fun all(): List<MemoryEntity> = dao.all()

    suspend fun add(content: String): Long {
        val text = content.trim()
        if (text.isEmpty()) return -1L
        return dao.insert(MemoryEntity(content = text.take(2000), createdAt = System.currentTimeMillis()))
    }

    suspend fun update(id: Long, content: String) = dao.update(id, content.trim())

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.clear()
}
