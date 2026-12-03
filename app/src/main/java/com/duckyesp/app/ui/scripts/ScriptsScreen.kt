package com.duckyesp.app.ui.scripts

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duckyesp.app.R
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.FolderSummary
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.model.ScriptFilter
import com.duckyesp.app.domain.model.ScriptFolder
import com.duckyesp.app.domain.model.ScriptSort
import com.duckyesp.app.domain.script.ScriptFileFormat
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.components.ConfirmDialog
import com.duckyesp.app.ui.components.EmptyState
import com.duckyesp.app.ui.components.Format
import com.duckyesp.app.ui.components.LoadingBox

@Composable
fun ScriptsScreen(onOpenEditor: (Long) -> Unit, onOpenLibrary: () -> Unit) {
    val vm: ScriptsViewModel = viewModel(factory = LocalViewModelFactory.current)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var showCreate by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Script?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<ScriptFolder?>(null) }
    var deletingFolder by remember { mutableStateOf<ScriptFolder?>(null) }
    var moving by remember { mutableStateOf<Script?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri, onOpenEditor)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val script = pendingExport
        pendingExport = null
        if (uri != null && script != null) vm.export(uri, script)
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.dismissMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New script") }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Scripts", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) vm.setQuery("")
                }) {
                    Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, contentDescription = "Search")
                }
                IconButton(onClick = onOpenLibrary) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = "Download scripts from GitHub")
                }
                IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Filled.FileOpen, contentDescription = "Import")
                }
                Column {
                    IconButton(onClick = { sortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        ScriptSort.entries.forEach { sort ->
                            DropdownMenuItem(
                                text = { Text(sort.label) },
                                leadingIcon = {
                                    if (state.sort == sort) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = {
                                    vm.setSort(sort)
                                    sortMenu = false
                                }
                            )
                        }
                    }
                }
            }
            if (searching) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    singleLine = true,
                    placeholder = { Text("Search name or content") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
                )
            }
            if (state.total > 0 || state.folders.isNotEmpty()) {
                FilterRow(
                    state = state,
                    onFilter = vm::setFilter,
                    onNewFolder = { showNewFolder = true }
                )
                state.currentFolder?.let { folder ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = { renamingFolder = folder }) { Text("Rename folder") }
                        TextButton(onClick = { deletingFolder = folder }) {
                            Text("Delete folder", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            when {
                state.loading -> LoadingBox()
                state.total == 0 -> EmptyState(
                    icon = Icons.Filled.Code,
                    title = "No scripts yet",
                    message = "Create a script or import a .${ScriptFileFormat.EXTENSION} or text file.",
                    actionLabel = "New script",
                    onAction = { showCreate = true }
                )
                state.scripts.isEmpty() && state.query.isBlank() -> EmptyState(
                    icon = if (state.filter == ScriptFilter.Favorites) Icons.Filled.Star else Icons.Filled.Folder,
                    title = when (state.filter) {
                        ScriptFilter.Favorites -> "No favorites yet"
                        ScriptFilter.Unfiled -> "Everything is in a folder"
                        else -> "This folder is empty"
                    },
                    message = when (state.filter) {
                        ScriptFilter.Favorites -> "Tap the star on a script to keep it here."
                        ScriptFilter.Unfiled -> "Scripts that are not in a folder show up here."
                        else -> "Create a script here or move one in from its menu."
                    }
                )
                state.scripts.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Search,
                    title = "No matches",
                    message = "Nothing matches \"${state.query}\"."
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.scripts, key = { it.id }) { script ->
                        ScriptRow(
                            script = script,
                            folderName = if (state.filter == ScriptFilter.All) state.folderName(script.folderId) else null,
                            selected = script.id == state.selectedId,
                            onOpen = { onOpenEditor(script.id) },
                            onUse = { vm.use(script.id) },
                            onFavorite = { vm.toggleFavorite(script) },
                            onDuplicate = { vm.duplicate(script) },
                            onShare = {
                                vm.share(script, context.getString(R.string.share_chooser_title)) { intent ->
                                    context.startActivity(intent)
                                }
                            },
                            onExport = {
                                pendingExport = script
                                exportLauncher.launch(ScriptFileFormat.fileNameFor(script.name))
                            },
                            onRename = { vm.rename(script, it) },
                            onMove = { moving = script },
                            onDelete = { vm.delete(script) }
                        )
                    }
                }
            }
        }
    }

    if (showNewFolder) {
        NameDialog(
            title = "New folder",
            initial = "",
            confirmLabel = "Create",
            onConfirm = {
                showNewFolder = false
                vm.createFolder(it)
            },
            onDismiss = { showNewFolder = false }
        )
    }
    renamingFolder?.let { folder ->
        NameDialog(
            title = "Rename folder",
            initial = folder.name,
            confirmLabel = "Rename",
            onConfirm = {
                renamingFolder = null
                vm.renameFolder(folder, it)
            },
            onDismiss = { renamingFolder = null }
        )
    }
    deletingFolder?.let { folder ->
        ConfirmDialog(
            title = "Delete folder?",
            message = "\"${folder.name}\" is removed. The scripts inside are kept and move out of the folder.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deletingFolder = null
                vm.deleteFolder(folder)
            },
            onDismiss = { deletingFolder = null }
        )
    }
    moving?.let { script ->
        MoveDialog(
            script = script,
            folders = state.folders,
            onMove = {
                moving = null
                vm.moveScript(script, it)
            },
            onDismiss = { moving = null }
        )
    }

    if (showCreate) {
        CreateDialog(
            defaultLayout = state.settings.defaultLayout,
            onCreate = { name, layout ->
                showCreate = false
                vm.create(name, layout, onOpenEditor)
            },
            onDismiss = { showCreate = false }
        )
    }
}

@Composable
private fun ScriptRow(
    script: Script,
    folderName: String?,
    selected: Boolean,
    onOpen: () -> Unit,
    onUse: () -> Unit,
    onFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRename: (String) -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(script.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "${if (folderName != null) "$folderName · " else ""}${script.layout.label} · ${script.lineCount} lines · ${Format.bytes(script.byteCount)} · ${Format.relative(script.updatedAt)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (selected) {
                    Text("Selected for running", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (script.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (script.favorite) "Remove favorite" else "Mark favorite",
                    tint = if (script.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Use for running") }, onClick = { menu = false; onUse() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Move to folder") }, onClick = { menu = false; onMove() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Export to file") }, onClick = { menu = false; onExport() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleting = true })
                }
            }
        }
    }
    if (renaming) {
        NameDialog(
            title = "Rename script",
            initial = script.name,
            confirmLabel = "Rename",
            onConfirm = {
                renaming = false
                onRename(it)
            },
            onDismiss = { renaming = false }
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete script?",
            message = "\"${script.name}\" will be permanently deleted from this phone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deleting = false
                onDelete()
            },
            onDismiss = { deleting = false }
        )
    }
}

@Composable
private fun FilterRow(state: ScriptsUiState, onFilter: (ScriptFilter) -> Unit, onNewFolder: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = state.filter == ScriptFilter.All,
            onClick = { onFilter(ScriptFilter.All) },
            label = { Text("All (${state.total})") }
        )
        FilterChip(
            selected = state.filter == ScriptFilter.Favorites,
            onClick = { onFilter(ScriptFilter.Favorites) },
            leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
            label = { Text("Favorites (${state.favoriteCount})") }
        )
        if (state.folders.isNotEmpty()) {
            FilterChip(
                selected = state.filter == ScriptFilter.Unfiled,
                onClick = { onFilter(ScriptFilter.Unfiled) },
                label = { Text("No folder (${state.unfiledCount})") }
            )
        }
        state.folders.forEach { summary ->
            FilterChip(
                selected = state.filter == ScriptFilter.InFolder(summary.folder.id),
                onClick = { onFilter(ScriptFilter.InFolder(summary.folder.id)) },
                leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                label = { Text("${summary.folder.name} (${summary.count})") }
            )
        }
        AssistChip(
            onClick = onNewFolder,
            leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
            label = { Text("New folder") }
        )
    }
}

@Composable
private fun MoveDialog(
    script: Script,
    folders: List<FolderSummary>,
    onMove: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val currentValid = script.folderId?.takeIf { id -> folders.any { it.folder.id == id } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            Column {
                if (folders.isEmpty()) {
                    Text("Create a folder first with the New folder button.")
                }
                MoveOption("No folder", currentValid == null) { onMove(null) }
                folders.forEach { summary ->
                    MoveOption(summary.folder.name, currentValid == summary.folder.id) { onMove(summary.folder.id) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MoveOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                singleLine = true,
                label = { Text("Name") }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CreateDialog(
    defaultLayout: KeyboardLayout,
    onCreate: (String, KeyboardLayout) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(defaultLayout) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New script") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    singleLine = true,
                    label = { Text("Name") }
                )
                Spacer(Modifier.height(16.dp))
                Text("Keyboard layout", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeyboardLayout.entries.forEach {
                        FilterChip(selected = layout == it, onClick = { layout = it }, label = { Text(it.displayName) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name, layout) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
