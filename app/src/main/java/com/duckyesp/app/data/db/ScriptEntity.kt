package com.duckyesp.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val content: String,
    val layout: String,
    val typingDelayMs: Int,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: Long? = null
) {
    fun toDomain(): Script = Script(
        id = id,
        name = name,
        content = content,
        layout = KeyboardLayout.fromName(layout) ?: KeyboardLayout.EN,
        typingDelayMs = typingDelayMs,
        favorite = favorite,
        createdAt = createdAt,
        updatedAt = updatedAt,
        folderId = folderId
    )

    companion object {
        fun fromDomain(s: Script): ScriptEntity = ScriptEntity(
            id = s.id,
            name = s.name,
            content = s.content,
            layout = s.layout.name,
            typingDelayMs = s.typingDelayMs,
            favorite = s.favorite,
            createdAt = s.createdAt,
            updatedAt = s.updatedAt,
            folderId = s.folderId
        )
    }
}
