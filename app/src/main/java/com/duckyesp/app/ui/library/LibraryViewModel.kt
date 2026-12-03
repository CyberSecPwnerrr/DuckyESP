package com.duckyesp.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.github.GithubClient
import com.duckyesp.app.data.github.GithubException
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.github.GithubRepoRef
import com.duckyesp.app.domain.github.GithubScriptEntry
import com.duckyesp.app.domain.script.ScriptParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportedScript(val id: Long, val name: String, val problems: Int)

data class LibraryUiState(
    val input: String = DEFAULT_REPO,
    val loading: Boolean = false,
    val repoLabel: String? = null,
    val entries: List<GithubScriptEntry> = emptyList(),
    val query: String = "",
    val truncated: Boolean = false,
    val downloading: Set<String> = emptySet(),
    val saved: Set<String> = emptySet(),
    val message: String? = null,
    val imported: ImportedScript? = null
) {
    companion object {
        const val DEFAULT_REPO = "hak5/usbrubberducky-payloads"
    }
}

class LibraryViewModel(
    private val github: GithubClient,
    private val scripts: ScriptRepository,
    private val settings: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var currentRef: GithubRepoRef? = null
    private var currentBranch: String = ""

    fun setInput(value: String) = _state.update { it.copy(input = value) }

    fun setQuery(value: String) = _state.update { it.copy(query = value) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun dismissImported() = _state.update { it.copy(imported = null) }

    fun load() {
        if (_state.value.loading) return
        val ref = GithubRepoRef.parse(_state.value.input)
        if (ref == null) {
            _state.update { it.copy(message = "Enter a repository like owner/repo or a github.com link") }
            return
        }
        _state.update { it.copy(loading = true, entries = emptyList(), saved = emptySet(), query = "") }
        viewModelScope.launch {
            try {
                val listing = github.listScripts(ref)
                currentRef = ref
                currentBranch = listing.branch
                _state.update {
                    it.copy(
                        loading = false,
                        repoLabel = "${ref.slug} (${listing.branch})",
                        entries = listing.entries,
                        truncated = listing.truncated,
                        message = if (listing.entries.isEmpty()) "No script files found in that repository" else null
                    )
                }
            } catch (e: GithubException) {
                _state.update { it.copy(loading = false, message = e.message) }
            }
        }
    }

    fun download(entry: GithubScriptEntry) {
        val ref = currentRef ?: return
        if (entry.path in _state.value.downloading) return
        _state.update { it.copy(downloading = it.downloading + entry.path) }
        viewModelScope.launch {
            try {
                val content = github.download(ref, currentBranch, entry.path)
                val prefs = settings.settings.first()
                val problems = ScriptParser.parse(content, prefs.defaultLayout).issues.size
                val script = scripts.create(entry.name, prefs.defaultLayout, prefs.defaultTypingDelayMs, content)
                _state.update {
                    it.copy(
                        downloading = it.downloading - entry.path,
                        saved = it.saved + entry.path,
                        imported = ImportedScript(script.id, script.name, problems)
                    )
                }
            } catch (e: GithubException) {
                _state.update { it.copy(downloading = it.downloading - entry.path, message = e.message) }
            }
        }
    }
}
