package com.duckyesp.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ScriptFileFormat
import com.duckyesp.app.domain.script.ScriptParser
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.components.ConfirmDialog
import com.duckyesp.app.ui.components.EmptyState
import com.duckyesp.app.ui.components.Format
import com.duckyesp.app.ui.components.LoadingBox
import com.duckyesp.app.ui.theme.MonoFamily

private class ScriptHighlighter(
    private val enabled: Boolean,
    private val errorLines: Set<Int>,
    private val matches: List<IntRange>,
    private val keyword: Color,
    private val comment: Color,
    private val number: Color,
    private val error: Color,
    private val match: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val source = text.text
        val styled = buildAnnotatedString {
            append(source)
            var lineNumber = 1
            var offset = 0
            while (offset <= source.length) {
                val end = source.indexOf('\n', offset).let { if (it < 0) source.length else it }
                if (enabled) styleLine(source, offset, end)
                if (lineNumber in errorLines && end > offset) {
                    addStyle(SpanStyle(textDecoration = TextDecoration.Underline, background = error.copy(alpha = 0.18f)), offset, end)
                }
                lineNumber++
                offset = end + 1
            }
            matches.forEach { addStyle(SpanStyle(background = match.copy(alpha = 0.45f)), it.first, it.last + 1) }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun AnnotatedString.Builder.styleLine(source: String, start: Int, end: Int) {
        var i = start
        while (i < end && (source[i] == ' ' || source[i] == '\t')) i++
        if (i >= end) return
        var j = i
        while (j < end && source[j] != ' ' && source[j] != '\t') j++
        val word = source.substring(i, j)
        when {
            word == "REM" -> addStyle(SpanStyle(color = comment, fontWeight = FontWeight.Normal), i, end)
            word.startsWith("$") -> addStyle(SpanStyle(color = number), i, end)
            word in ScriptParser.keywords -> {
                addStyle(SpanStyle(color = keyword, fontWeight = FontWeight.Bold), i, j)
                if ((word == "DELAY" || word == "REPEAT") && j < end) addStyle(SpanStyle(color = number), j, end)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(scriptId: Long, onBack: () -> Unit) {
    val factory = LocalViewModelFactory.current
    val vm: EditorViewModel = viewModel(key = "editor-$scriptId", factory = factory.editor(scriptId))
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var leaving by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> if (uri != null) vm.exportTo(uri) }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.dismissMessage()
        }
    }

    val requestBack = { if (state.dirty) leaving = true else onBack() }
    BackHandler(onBack = requestBack)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.dirty) "${state.name} •" else state.name.ifBlank { "Editor" },
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = vm::undo, enabled = state.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = vm::redo, enabled = state.canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(onClick = vm::toggleSearch) { Icon(Icons.Filled.Search, contentDescription = "Find") }
                    IconButton(onClick = {
                        exportLauncher.launch(ScriptFileFormat.fileNameFor(state.name))
                    }) { Icon(Icons.Filled.FileDownload, contentDescription = "Export") }
                    IconButton(onClick = vm::save, enabled = state.dirty) {
                        Icon(Icons.Filled.Save, contentDescription = "Save")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.loading -> LoadingBox(Modifier.padding(padding))
            state.missing -> EmptyState(
                icon = Icons.Filled.Error,
                title = "Script not found",
                message = "This script no longer exists.",
                modifier = Modifier.padding(padding),
                actionLabel = "Back",
                onAction = onBack
            )
            else -> Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
                SettingsStrip(
                    state = state,
                    expanded = showSettings,
                    onToggle = { showSettings = !showSettings },
                    onName = vm::setName,
                    onLayout = vm::setLayout,
                    onDelay = vm::setTypingDelay
                )
                state.search?.let { search ->
                    SearchBar(
                        search = search,
                        onQuery = vm::setSearchQuery,
                        onReplacement = vm::setReplacement,
                        onNext = { vm.findNext(true) },
                        onPrevious = { vm.findNext(false) },
                        onReplace = vm::replaceCurrent,
                        onReplaceAll = vm::replaceAll
                    )
                }
                CodeEditor(state = state, onChange = vm::onValueChange, modifier = Modifier.weight(1f))
                QuickInsert(onInsert = vm::insertAtCursor)
                StatusBar(state)
            }
        }
    }

    if (leaving) {
        ConfirmDialog(
            title = "Discard changes?",
            message = "This script has unsaved changes.",
            confirmLabel = "Discard",
            destructive = true,
            onConfirm = {
                leaving = false
                onBack()
            },
            onDismiss = { leaving = false },
            dismissLabel = "Keep editing"
        )
    }
}

@Composable
private fun SettingsStrip(
    state: EditorUiState,
    expanded: Boolean,
    onToggle: () -> Unit,
    onName: (String) -> Unit,
    onLayout: (KeyboardLayout) -> Unit,
    onDelay: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KeyboardLayout.entries.forEach {
                    FilterChip(selected = state.layout == it, onClick = { onLayout(it) }, label = { Text(it.label) })
                }
            }
            TextButton(onClick = onToggle) { Text(if (expanded) "Hide options" else "Options") }
        }
        if (expanded) {
            OutlinedTextField(
                value = state.name,
                onValueChange = onName,
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text("Typing delay: ${state.typingDelayMs} ms per key", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = state.typingDelayMs.toFloat(),
                onValueChange = { onDelay(it.toInt()) },
                valueRange = 0f..200f
            )
        }
    }
}

@Composable
private fun SearchBar(
    search: SearchState,
    onQuery: (String) -> Unit,
    onReplacement: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search.query,
                onValueChange = onQuery,
                label = { Text("Find") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
            Text(
                if (search.matches.isEmpty()) "0" else "${search.current + 1}/${search.matches.size}",
                modifier = Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelLarge
            )
            IconButton(onClick = onPrevious, enabled = search.matches.isNotEmpty()) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = "Previous match")
            }
            IconButton(onClick = onNext, enabled = search.matches.isNotEmpty()) {
                Icon(Icons.Filled.ArrowDownward, contentDescription = "Next match")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search.replacement,
                onValueChange = onReplacement,
                label = { Text("Replace with") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onReplace, enabled = search.matches.isNotEmpty()) { Text("Replace") }
            TextButton(onClick = onReplaceAll, enabled = search.matches.isNotEmpty()) { Text("All") }
        }
    }
}

@Composable
private fun CodeEditor(state: EditorUiState, onChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit, modifier: Modifier) {
    val prefs = state.settings
    val fontSize = prefs.editorFontSizeSp.sp
    val lineHeight = (prefs.editorFontSizeSp * 1.5f).sp
    val colors = MaterialTheme.colorScheme
    val errorLines = remember(state.parsed) { state.parsed?.errorLines ?: emptySet() }
    val transformation = remember(prefs.editorSyntaxHighlight, errorLines, state.search?.matches, colors) {
        ScriptHighlighter(
            enabled = prefs.editorSyntaxHighlight,
            errorLines = errorLines,
            matches = state.search?.matches ?: emptyList(),
            keyword = colors.primary,
            comment = colors.outline,
            number = colors.tertiary,
            error = colors.error,
            match = colors.secondary
        )
    }
    val lineCount = state.value.text.count { it == '\n' } + 1
    val vertical = rememberScrollState()
    Row(modifier = modifier.fillMaxSize().verticalScroll(vertical)) {
        if (prefs.editorLineNumbers) {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (n in 1..lineCount) {
                    Text(
                        "$n",
                        style = TextStyle(
                            fontFamily = MonoFamily,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = if (n in errorLines) colors.error else colors.outline
                        )
                    )
                }
            }
        }
        Box(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(8.dp)) {
            BasicTextField(
                value = state.value,
                onValueChange = onChange,
                visualTransformation = transformation,
                textStyle = TextStyle(
                    fontFamily = MonoFamily,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    color = colors.onSurface
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.primary),
                modifier = Modifier.width(2000.dp).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun QuickInsert(onInsert: (String) -> Unit) {
    val snippets = listOf(
        "STRING " to "STRING",
        "STRINGLN " to "STRINGLN",
        "DELAY 500\n" to "DELAY",
        "ENTER\n" to "ENTER",
        "GUI r\n" to "GUI r",
        "REM " to "REM",
        "REPEAT 2\n" to "REPEAT"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        snippets.forEach { (text, label) ->
            AssistChip(onClick = { onInsert(text) }, label = { Text(label, fontFamily = MonoFamily) })
        }
    }
}

@Composable
private fun StatusBar(state: EditorUiState) {
    val parsed = state.parsed
    val valid = parsed?.isValid == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            if (valid) Icons.Filled.CheckCircle else Icons.Filled.Error,
            contentDescription = null,
            tint = if (valid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        val first = parsed?.issues?.firstOrNull()
        Text(
            when {
                parsed == null -> ""
                valid -> "Valid · ${parsed.lineCount} lines · ${Format.bytes(state.byteCount)}"
                else -> "Line ${first?.line}: ${first?.message}" + if (parsed.issues.size > 1) " (+${parsed.issues.size - 1} more)" else ""
            },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            modifier = Modifier.weight(1f)
        )
    }
}
