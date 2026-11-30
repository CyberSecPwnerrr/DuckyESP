package com.duckyesp.app.ui.editor

import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.files.ScriptFileIo
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.editor.EditorSnapshot
import com.duckyesp.app.domain.editor.TextSearch
import com.duckyesp.app.domain.editor.UndoRedoStack
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.script.ParsedScript
import com.duckyesp.app.domain.script.ScriptLimits
import com.duckyesp.app.domain.script.ScriptParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class SearchState(
    val query: String = "",
    val replacement: String = "",
    val matches: List<IntRange> = emptyList(),
    val current: Int = -1
)

data class EditorUiState(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val name: String = "",
    val layout: KeyboardLayout = KeyboardLayout.EN,
    val typingDelayMs: Int = ScriptLimits.DEFAULT_TYPING_DELAY_MS,
    val value: TextFieldValue = TextFieldValue(""),
    val parsed: ParsedScript? = null,
    val dirty: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val search: SearchState? = null,
    val settings: AppSettings = AppSettings(),
    val byteCount: Int = 0,
    val message: String? = null
)

class EditorViewModel(
    private val scriptId: Long,
    private val scripts: ScriptRepository,
    private val settings: SettingsRepository,
    private val files: ScriptFileIo
) : ViewModel() {

    private val flow = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = flow.asStateFlow()

    private var original: Script? = null
    private var undo = UndoRedoStack(EditorSnapshot("", 0, 0))
    private var parseJob: Job? = null

    init {
        viewModelScope.launch {
            val prefs = settings.settings.first()
            val script = scripts.get(scriptId)
            if (script == null) {
                flow.update { it.copy(loading = false, missing = true, settings = prefs) }
                return@launch
            }
            original = script
            undo = UndoRedoStack(EditorSnapshot(script.content, 0, 0))
            flow.value = EditorUiState(
                loading = false,
                name = script.name,
                layout = script.layout,
                typingDelayMs = script.typingDelayMs,
                value = TextFieldValue(script.content),
                parsed = ScriptParser.parse(script.content, script.layout),
                settings = prefs,
                byteCount = script.byteCount
            )
        }
        viewModelScope.launch {
            settings.settings.collect { prefs -> flow.update { it.copy(settings = prefs) } }
        }
    }

    private fun isDirty(s: EditorUiState): Boolean {
        val o = original ?: return false
        return s.value.text != o.content || s.name != o.name || s.layout != o.layout || s.typingDelayMs != o.typingDelayMs
    }

    private fun reparseSoon() {
        parseJob?.cancel()
        parseJob = viewModelScope.launch {
            delay(250)
            val s = flow.value
            val parsed = ScriptParser.parse(s.value.text, s.layout)
            flow.update { it.copy(parsed = parsed) }
        }
    }

    private fun refreshSearch(text: String, search: SearchState?): SearchState? {
        if (search == null) return null
        val matches = TextSearch.findAll(text, search.query)
        val current = if (matches.isEmpty()) -1 else search.current.coerceIn(0, matches.lastIndex)
        return search.copy(matches = matches, current = current)
    }

    fun onValueChange(value: TextFieldValue) {
        val old = flow.value
        if (value.text.length > ScriptLimits.MAX_BYTES * 2) return
        undo.record(EditorSnapshot(value.text, value.selection.start, value.selection.end), System.currentTimeMillis())
        flow.update {
            val next = it.copy(
                value = value,
                byteCount = if (value.text == old.value.text) it.byteCount else value.text.toByteArray(Charsets.UTF_8).size,
                canUndo = undo.canUndo,
                canRedo = undo.canRedo,
                search = if (value.text == old.value.text) it.search else refreshSearch(value.text, it.search)
            )
            next.copy(dirty = isDirty(next))
        }
        if (value.text != old.value.text) reparseSoon()
    }

    private fun applySnapshot(snapshot: EditorSnapshot) {
        flow.update {
            val next = it.copy(
                value = TextFieldValue(snapshot.text, TextRange(snapshot.selectionStart, snapshot.selectionEnd)),
                byteCount = snapshot.text.toByteArray(Charsets.UTF_8).size,
                canUndo = undo.canUndo,
                canRedo = undo.canRedo,
                search = refreshSearch(snapshot.text, it.search)
            )
            next.copy(dirty = isDirty(next))
        }
        reparseSoon()
    }

    fun undo() {
        undo.undo()?.let(::applySnapshot)
    }

    fun redo() {
        undo.redo()?.let(::applySnapshot)
    }

    fun setName(name: String) {
        flow.update {
            val next = it.copy(name = name.take(60))
            next.copy(dirty = isDirty(next))
        }
    }

    fun setLayout(layout: KeyboardLayout) {
        flow.update {
            val next = it.copy(layout = layout)
            next.copy(dirty = isDirty(next))
        }
        reparseSoon()
    }

    fun setTypingDelay(ms: Int) {
        flow.update {
            val next = it.copy(typingDelayMs = ms.coerceIn(0, ScriptLimits.MAX_TYPING_DELAY_MS))
            next.copy(dirty = isDirty(next))
        }
    }

    fun insertAtCursor(text: String) {
        val v = flow.value.value
        val start = v.selection.min
        val end = v.selection.max
        val updated = v.text.substring(0, start) + text + v.text.substring(end)
        onValueChange(TextFieldValue(updated, TextRange(start + text.length)))
    }

    fun toggleSearch() {
        flow.update { it.copy(search = if (it.search == null) SearchState() else null) }
    }

    fun setSearchQuery(query: String) {
        flow.update { s ->
            val base = (s.search ?: SearchState()).copy(query = query, current = 0)
            s.copy(search = refreshSearch(s.value.text, base))
        }
        selectCurrentMatch()
    }

    fun setReplacement(text: String) {
        flow.update { s -> s.copy(search = s.search?.copy(replacement = text)) }
    }

    fun findNext(forward: Boolean) {
        val s = flow.value
        val search = s.search ?: return
        if (search.matches.isEmpty()) return
        val next = if (forward) (search.current + 1) % search.matches.size
        else (search.current - 1 + search.matches.size) % search.matches.size
        flow.update { it.copy(search = search.copy(current = next)) }
        selectCurrentMatch()
    }

    private fun selectCurrentMatch() {
        val s = flow.value
        val search = s.search ?: return
        val range = search.matches.getOrNull(search.current) ?: return
        flow.update { it.copy(value = it.value.copy(selection = TextRange(range.first, range.last + 1))) }
    }

    fun replaceCurrent() {
        val s = flow.value
        val search = s.search ?: return
        val range = search.matches.getOrNull(search.current) ?: return
        val text = TextSearch.replaceRange(s.value.text, range, search.replacement)
        val cursor = range.first + search.replacement.length
        onValueChange(TextFieldValue(text, TextRange(cursor)))
    }

    fun replaceAll() {
        val s = flow.value
        val search = s.search ?: return
        if (search.query.isEmpty()) return
        val (text, count) = TextSearch.replaceAll(s.value.text, search.query, search.replacement)
        if (count == 0) return
        onValueChange(TextFieldValue(text, TextRange(0)))
        flow.update { it.copy(message = "Replaced $count occurrence${if (count == 1) "" else "s"}") }
    }

    fun save() {
        val s = flow.value
        val base = original ?: return
        val tooLarge = s.value.text.toByteArray(Charsets.UTF_8).size > ScriptLimits.MAX_BYTES
        viewModelScope.launch {
            val saved = scripts.save(
                base.copy(
                    name = s.name,
                    content = s.value.text,
                    layout = s.layout,
                    typingDelayMs = s.typingDelayMs
                )
            )
            original = saved
            flow.update {
                val next = it.copy(name = saved.name, typingDelayMs = saved.typingDelayMs, message = if (tooLarge) "Saved, but larger than ${ScriptLimits.MAX_BYTES / 1024} KB so the device will reject it" else "Saved")
                next.copy(dirty = isDirty(next))
            }
        }
    }

    fun exportTo(uri: Uri) {
        val s = flow.value
        val base = original ?: return
        viewModelScope.launch {
            try {
                val snapshot = base.copy(name = s.name, content = s.value.text, layout = s.layout, typingDelayMs = s.typingDelayMs)
                files.write(uri, scripts.export(snapshot))
                flow.update { it.copy(message = "Exported") }
            } catch (e: IOException) {
                flow.update { it.copy(message = "Export failed: ${e.message}") }
            }
        }
    }

    fun dismissMessage() {
        flow.update { it.copy(message = null) }
    }
}
