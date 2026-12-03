package com.duckyesp.app.domain.model

import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ScriptParser

data class Script(
    val id: Long,
    val name: String,
    val content: String,
    val layout: KeyboardLayout,
    val typingDelayMs: Int,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: Long? = null
) {
    val lineCount: Int get() = ScriptParser.splitLines(content).size
    val byteCount: Int get() = content.toByteArray(Charsets.UTF_8).size
}

data class ScriptFolder(val id: Long, val name: String, val createdAt: Long)

data class FolderSummary(val folder: ScriptFolder, val count: Int)

sealed interface ScriptFilter {
    data object All : ScriptFilter
    data object Favorites : ScriptFilter
    data object Unfiled : ScriptFilter
    data class InFolder(val id: Long) : ScriptFilter
}

enum class ScriptSort(val label: String) {
    MODIFIED("Last modified"),
    NAME("Name"),
    CREATED("Date created"),
    FAVORITES("Favorites first")
}

object ScriptListing {
    fun matches(script: Script, filter: ScriptFilter, folderIds: Set<Long>): Boolean = when (filter) {
        ScriptFilter.All -> true
        ScriptFilter.Favorites -> script.favorite
        ScriptFilter.Unfiled -> script.folderId == null || script.folderId !in folderIds
        is ScriptFilter.InFolder -> script.folderId == filter.id
    }

    fun summaries(folders: List<ScriptFolder>, scripts: List<Script>): List<FolderSummary> =
        folders.sortedBy { it.name.lowercase() }.map { f -> FolderSummary(f, scripts.count { it.folderId == f.id }) }

    fun filterAndSort(
        scripts: List<Script>,
        query: String,
        sort: ScriptSort,
        filter: ScriptFilter = ScriptFilter.All,
        folderIds: Set<Long> = emptySet()
    ): List<Script> {
        val q = query.trim()
        val scoped = if (filter == ScriptFilter.All) scripts else scripts.filter { matches(it, filter, folderIds) }
        val filtered = if (q.isEmpty()) scoped else scoped.filter {
            it.name.contains(q, ignoreCase = true) || it.content.contains(q, ignoreCase = true)
        }
        return when (sort) {
            ScriptSort.MODIFIED -> filtered.sortedByDescending { it.updatedAt }
            ScriptSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            ScriptSort.CREATED -> filtered.sortedByDescending { it.createdAt }
            ScriptSort.FAVORITES -> filtered.sortedWith(
                compareByDescending<Script> { it.favorite }.thenByDescending { it.updatedAt }
            )
        }
    }

    fun uniqueName(base: String, existing: Collection<String>): String {
        val taken = existing.map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base $n".lowercase() in taken) n++
        return "$base $n"
    }

    fun sanitizeName(raw: String, fallback: String = "Untitled script"): String =
        raw.replace(Regex("[\\r\\n]+"), " ").trim().take(60).ifBlank { fallback }
}
