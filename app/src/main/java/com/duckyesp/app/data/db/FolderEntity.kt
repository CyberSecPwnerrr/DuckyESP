package com.duckyesp.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.duckyesp.app.domain.model.ScriptFolder

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
) {
    fun toDomain(): ScriptFolder = ScriptFolder(id, name, createdAt)
}
