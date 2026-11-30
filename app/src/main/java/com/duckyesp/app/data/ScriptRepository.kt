package com.duckyesp.app.data

import com.duckyesp.app.data.db.ScriptDao
import com.duckyesp.app.data.db.ScriptEntity
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.model.ScriptListing
import com.duckyesp.app.domain.script.ScriptDocument
import com.duckyesp.app.domain.script.ScriptFileFormat
import com.duckyesp.app.domain.script.ScriptLimits
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class ScriptRepository(
    private val dao: ScriptDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun observeAll(): Flow<List<Script>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observe(id: Long): Flow<Script?> = dao.observe(id).map { it?.toDomain() }

    suspend fun get(id: Long): Script? = dao.get(id)?.toDomain()

    private suspend fun existingNames(): List<String> = dao.observeAll().first().map { it.name }

    suspend fun create(
        name: String,
        layout: KeyboardLayout,
        typingDelayMs: Int,
        content: String = ""
    ): Script {
        val now = clock()
        val unique = ScriptListing.uniqueName(ScriptListing.sanitizeName(name), existingNames())
        val entity = ScriptEntity(
            name = unique,
            content = content,
            layout = layout.name,
            typingDelayMs = typingDelayMs.coerceIn(0, ScriptLimits.MAX_TYPING_DELAY_MS),
            favorite = false,
            createdAt = now,
            updatedAt = now
        )
        val id = dao.insert(entity)
        return entity.copy(id = id).toDomain()
    }

    suspend fun save(script: Script): Script {
        val updated = script.copy(
            name = ScriptListing.sanitizeName(script.name),
            typingDelayMs = script.typingDelayMs.coerceIn(0, ScriptLimits.MAX_TYPING_DELAY_MS),
            updatedAt = clock()
        )
        dao.update(ScriptEntity.fromDomain(updated))
        return updated
    }

    suspend fun rename(id: Long, name: String) {
        val current = get(id) ?: return
        save(current.copy(name = name))
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        val current = dao.get(id) ?: return
        dao.update(current.copy(favorite = favorite))
    }

    suspend fun setLayout(id: Long, layout: KeyboardLayout) {
        val current = get(id) ?: return
        save(current.copy(layout = layout))
    }

    suspend fun duplicate(id: Long): Script? {
        val source = get(id) ?: return null
        return create("${source.name} copy", source.layout, source.typingDelayMs, source.content)
    }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun import(
        text: String,
        fileName: String,
        defaultLayout: KeyboardLayout,
        defaultTypingDelayMs: Int
    ): Script {
        val doc = ScriptFileFormat.decode(
            text = text,
            fallbackName = ScriptFileFormat.baseName(fileName),
            defaultLayout = defaultLayout,
            defaultTypingDelayMs = defaultTypingDelayMs
        )
        return create(doc.name, doc.layout, doc.typingDelayMs, doc.content)
    }

    fun toDocument(script: Script): ScriptDocument =
        ScriptDocument(script.name, script.layout, script.typingDelayMs, script.content)

    fun export(script: Script): String = ScriptFileFormat.encode(toDocument(script))
}
