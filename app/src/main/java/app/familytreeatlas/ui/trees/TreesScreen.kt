package app.familytreeatlas.ui.trees

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.familytreeatlas.R
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.data.TreeSummary
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.ConfirmDialog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TreesViewModel(private val repo: TreeRepository) : ViewModel() {
    val trees = repo.trees().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun create(name: String, onCreated: (String) -> Unit) = viewModelScope.launch { onCreated(repo.createTree(name)) }
    fun rename(id: String, name: String) = viewModelScope.launch { repo.current(id); repo.renameTree(id, name) }
    fun delete(id: String) = viewModelScope.launch { repo.deleteTree(id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreesScreen(onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val vm = appViewModel { c, _ -> TreesViewModel(c.repository) }
    val importVm = appViewModel { c, _ -> ImportViewModel(c.importer) }
    val importState by importVm.state.collectAsState()
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(importVm::start) }
    val trees by vm.trees.collectAsState()
    var naming by remember { mutableStateOf<TreeSummary?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TreeSummary?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trees_title)) },
                actions = {
                    IconButton(onClick = { pickFile.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FileOpen, stringResource(R.string.import_tree)) }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        floatingActionButton = {
            if (!trees.isNullOrEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text(stringResource(R.string.tree_create)) },
                )
            }
        },
    ) { padding ->
        val list = trees
        when {
            list == null -> Unit
            list.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Default.AccountTree, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.trees_empty), textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                Button(onClick = { creating = true }) { Text(stringResource(R.string.tree_create)) }
                TextButton(onClick = { pickFile.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.import_tree)) }
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(list, key = { it.id }) { tree ->
                    var menu by remember { mutableStateOf(false) }
                    ListItem(
                        headlineContent = { Text(tree.name) },
                        supportingContent = { Text(pluralStringResource(R.plurals.person_count, tree.personCount, tree.personCount)) },
                        leadingContent = { Icon(Icons.Default.AccountTree, null) },
                        trailingContent = {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.tree_rename)) }, onClick = { menu = false; naming = tree })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.tree_delete)) }, onClick = { menu = false; deleting = tree })
                                }
                            }
                        },
                        modifier = Modifier.clickable { onOpen(tree.id) },
                    )
                }
            }
        }
    }

    ImportDialogs(importState, importVm, onOpen)

    if (creating) {
        val default = stringResource(R.string.tree_default_name)
        NameDialog(stringResource(R.string.tree_create), default, onDismiss = { creating = false }) { name ->
            vm.create(name, onOpen)
        }
    }
    naming?.let { tree ->
        NameDialog(stringResource(R.string.tree_rename), tree.name, onDismiss = { naming = null }) { vm.rename(tree.id, it) }
    }
    deleting?.let { tree ->
        ConfirmDialog(
            text = stringResource(R.string.tree_delete_confirm, tree.name),
            confirm = stringResource(R.string.delete),
            onConfirm = { vm.delete(tree.id) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text(stringResource(R.string.tree_name)) }, modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
