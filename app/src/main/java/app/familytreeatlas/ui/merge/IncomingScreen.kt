package app.familytreeatlas.ui.merge

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.familytreeatlas.AppContainer
import app.familytreeatlas.R
import app.familytreeatlas.core.gedcom.GedcomCharset
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.newId
import app.familytreeatlas.io.Inspection
import app.familytreeatlas.io.importMessage
import app.familytreeatlas.ui.IncomingRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.trees.CharsetDialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface IncomingState {
    data object Reading : IncomingState
    data class ChooseCharset(val inspection: Inspection.Gedcom) : IncomingState
    data class Ready(val tree: TreeFile) : IncomingState
    data class Failed(val message: String) : IncomingState
}

/** What to do with a tree someone sent (SPEC §10): import it, or merge it into one of mine. */
class IncomingViewModel(private val c: AppContainer, uri: Uri, val targetTreeId: String?) : ViewModel() {
    val state = MutableStateFlow<IncomingState>(IncomingState.Reading)
    val trees = c.repository.trees().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            state.value = runCatching {
                when (val i = c.importer.inspect(uri)) {
                    is Inspection.Unsupported -> IncomingState.Failed(i.name)
                    is Inspection.Gedcom -> if (i.charset == null) IncomingState.ChooseCharset(i) else IncomingState.Ready(c.importer.read(i).tree)
                    is Inspection.Fta -> IncomingState.Ready(c.importer.read(i).tree)
                }
            }.getOrElse { IncomingState.Failed(it.importMessage()) }
        }
    }

    fun choose(i: Inspection.Gedcom, charset: GedcomCharset) = viewModelScope.launch {
        state.value = IncomingState.Reading
        state.value = runCatching { IncomingState.Ready(c.importer.read(i, charset).tree) }.getOrElse { IncomingState.Failed(it.importMessage()) }
    }

    fun importNew(tree: TreeFile, onDone: (String) -> Unit) = viewModelScope.launch { onDone(c.repository.importTree(tree)) }

    /** Hands the read tree to the merge screen; returns the key it waits under. */
    fun prepareMerge(tree: TreeFile): String = newId().also { c.pendingTrees[it] = tree }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingScreen(
    onBack: () -> Unit,
    onOpenTree: (String) -> Unit,
    onMerge: (treeId: String, key: String) -> Unit,
) {
    val vm = appViewModel { c, handle ->
        val route = handle.toRoute<IncomingRoute>()
        IncomingViewModel(c, Uri.parse(route.uri), route.treeId)
    }
    val state by vm.state.collectAsState()
    val trees by vm.trees.collectAsState()

    // From the tree menu ("Merge with a file…") the target is known: go straight to merging.
    val ready = state as? IncomingState.Ready
    LaunchedEffect(ready) {
        if (ready != null && vm.targetTreeId != null) onMerge(vm.targetTreeId, vm.prepareMerge(ready.tree))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.incoming_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                IncomingState.Reading -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.merge_reading), modifier = Modifier.padding(16.dp))
                }
                is IncomingState.ChooseCharset -> CharsetDialog(s.inspection, onChoose = { vm.choose(s.inspection, it) }, onDismiss = onBack)
                is IncomingState.Failed -> Text(stringResource(R.string.import_failed, s.message), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                is IncomingState.Ready -> if (vm.targetTreeId == null) {
                    val persons = s.tree.persons.count { !it.deleted }
                    Text(
                        stringResource(R.string.incoming_info, s.tree.tree.name, androidx.compose.ui.res.pluralStringResource(R.plurals.person_count, persons, persons)),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                    LazyColumn {
                        item {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.incoming_import)) },
                                leadingContent = { Icon(Icons.Default.FileOpen, null) },
                                modifier = Modifier.clickable { vm.importNew(s.tree, onOpenTree) },
                            )
                        }
                        items(trees, key = { it.id }) { t ->
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.incoming_merge, t.name)) },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.MergeType, null) },
                                modifier = Modifier.clickable { onMerge(t.id, vm.prepareMerge(s.tree)) },
                            )
                        }
                    }
                }
            }
        }
    }
}
