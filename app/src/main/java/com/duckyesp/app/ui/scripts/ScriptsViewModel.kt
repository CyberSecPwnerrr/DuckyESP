package com.duckyesp.app.ui.scripts

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.files.ScriptFileIo
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.FolderSummary
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.model.ScriptFilter
import com.duckyesp.app.domain.model.ScriptFolder
import com.duckyesp.app.domain.model.ScriptListing
import com.duckyesp.app.domain.model.ScriptSort
import com.duckyesp.app.domain.script.ScriptFileException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class ScriptsUiState(
    val loading: Boolean = true,
    val total: Int = 0,
    val scripts: List<Script> = emptyList(),
    val query: String = "",
    val sort: ScriptSort = ScriptSort.MODIFIED,
    val selectedId: Long? = null,
    val settings: AppSettings = AppSettings(),
    val message: String? = null,
    val folders: List<FolderSummary> = emptyList(),
    val filter: ScriptFilter = ScriptFilter.All,
    val favoriteCount: Int = 0,
    val unfiledCount: Int = 0
) {
    val currentFolder: ScriptFolder?
        get() = (filter as? ScriptFilter.InFolder)?.let { f -> folders.firstOrNull { it.folder.id == f.id }?.folder }

    fun folderName(id: Long?): String? = id?.let { target -> folders.firstOrNull { it.folder.id == target }?.folder?.name }
}

private data class Filters(
    val query: String = "",
    val sort: ScriptSort = ScriptSort.MODIFIED,
    val filter: ScriptFilter = ScriptFilter.All,
    val message: String? = null
)

class ScriptsViewModel(
    private val scripts: ScriptRepository,
    private val settings: SettingsRepository,
    private val files: ScriptFileIo
) : ViewModel() {

    private val filters = MutableStateFlow(Filters())

    val state: StateFlow<ScriptsUiState> = combine(
        scripts.observeAll(),
        scripts.observeFolders(),
        settings.settings,
        filters
    ) { all, folderList, prefs, f ->
        val folderIds = folderList.map { it.id }.toSet()
        val filter = (f.filter as? ScriptFilter.InFolder)?.takeIf { it.id !in folderIds }?.let { ScriptFilter.All } ?: f.filter
        ScriptsUiState(
            loading = false,
            total = all.size,
            scripts = ScriptListing.filterAndSort(all, f.query, f.sort, filter, folderIds),
            query = f.query,
            sort = f.sort,
            selectedId = prefs.selectedScriptId,
            settings = prefs,
            message = f.message,
            folders = ScriptListing.summaries(folderList, all),
            filter = filter,
            favoriteCount = all.count { it.favorite },
            unfiledCount = all.count { it.folderId == null || it.folderId !in folderIds }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScriptsUiState())

    fun setQuery(query: String) = filters.update { it.copy(query = query) }

    fun setSort(sort: ScriptSort) = filters.update { it.copy(sort = sort) }

    fun setFilter(filter: ScriptFilter) = filters.update { it.copy(filter = filter) }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val folder = scripts.createFolder(name)
            filters.update { it.copy(filter = ScriptFilter.InFolder(folder.id)) }
        }
    }

    fun renameFolder(folder: ScriptFolder, name: String) {
        viewModelScope.launch { scripts.renameFolder(folder.id, name) }
    }

    fun deleteFolder(folder: ScriptFolder) {
        viewModelScope.launch {
            scripts.deleteFolder(folder.id)
            filters.update { it.copy(filter = ScriptFilter.All) }
            say("Deleted folder \"${folder.name}\". Its scripts were kept.")
        }
    }

    fun moveScript(script: Script, folderId: Long?) {
        viewModelScope.launch { scripts.moveToFolder(script.id, folderId) }
    }

    fun dismissMessage() = filters.update { it.copy(message = null) }

    private fun say(text: String) = filters.update { it.copy(message = text) }

    fun create(name: String, layout: KeyboardLayout, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val folderId = (state.value.filter as? ScriptFilter.InFolder)?.id
            val created = scripts.create(
                name,
                layout,
                state.value.settings.defaultTypingDelayMs,
                "REM ${ScriptListing.sanitizeName(name)}\n",
                folderId
            )
            settings.setSelectedScript(created.id)
            onCreated(created.id)
        }
    }

    fun use(id: Long) {
        viewModelScope.launch { settings.setSelectedScript(id) }
    }

    fun toggleFavorite(script: Script) {
        viewModelScope.launch { scripts.setFavorite(script.id, !script.favorite) }
    }

    fun rename(script: Script, name: String) {
        viewModelScope.launch { scripts.rename(script.id, name) }
    }

    fun duplicate(script: Script) {
        viewModelScope.launch {
            scripts.duplicate(script.id)?.let { say("Created \"${it.name}\"") }
        }
    }

    fun delete(script: Script) {
        viewModelScope.launch {
            scripts.delete(script.id)
            if (state.value.selectedId == script.id) settings.setSelectedScript(null)
            say("Deleted \"${script.name}\"")
        }
    }

    fun import(uri: Uri, onImported: (Long) -> Unit) {
        viewModelScope.launch {
            try {
                val (fileName, text) = files.read(uri)
                val prefs = state.value.settings
                val folderId = (state.value.filter as? ScriptFilter.InFolder)?.id
                val script = scripts.import(text, fileName, prefs.defaultLayout, prefs.defaultTypingDelayMs, folderId)
                settings.setSelectedScript(script.id)
                onImported(script.id)
            } catch (e: ScriptFileException) {
                say("Import failed: ${e.message}")
            } catch (e: IOException) {
                say("Import failed: ${e.message}")
            } catch (e: SecurityException) {
                say("Import failed: access to the file was denied")
            }
        }
    }

    fun export(uri: Uri, script: Script) {
        viewModelScope.launch {
            try {
                files.write(uri, scripts.export(script))
                say("Exported \"${script.name}\"")
            } catch (e: IOException) {
                say("Export failed: ${e.message}")
            }
        }
    }

    fun share(script: Script, chooserTitle: String, onIntent: (Intent) -> Unit) {
        viewModelScope.launch {
            try {
                onIntent(files.shareIntent(script.name, scripts.export(script), chooserTitle))
            } catch (e: IOException) {
                say("Share failed: ${e.message}")
            }
        }
    }
}
