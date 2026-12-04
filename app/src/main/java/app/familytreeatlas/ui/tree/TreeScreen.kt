package app.familytreeatlas.ui.tree

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.familytreeatlas.ui.common.ConfirmDialog
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.familytreeatlas.R
import app.familytreeatlas.core.layout.LayoutMode
import app.familytreeatlas.core.layout.LayoutStyle
import app.familytreeatlas.core.layout.TreeLayout
import app.familytreeatlas.core.layout.TreeLayouts
import app.familytreeatlas.core.layout.connection
import app.familytreeatlas.core.kinship.Connection
import app.familytreeatlas.core.kinship.Connections
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.ui.EditPersonRoute
import app.familytreeatlas.ui.TreeRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.PickPersonDialog
import app.familytreeatlas.ui.common.rememberLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Box size on screen and in exports: three short lines of text. */
val TREE_STYLE: LayoutStyle = app.familytreeatlas.core.chart.ChartText.STYLE

data class TreeUiState(
    val treeId: String,
    val name: String,
    val index: TreeIndex,
    val rootId: String?,
    val homeId: String?,
    val layout: TreeLayout,
    val mode: LayoutMode,
    val generations: Int,
    val canAddParent: Boolean,
    /** The connection between chosen people, shown instead of the tree (SPEC §6); null shows the tree. */
    val connection: Connection? = null,
)

class TreeViewModel(
    private val repo: TreeRepository,
    val treeId: String,
    focusId: String?,
    connectWith: String? = null,
) : ViewModel() {
    private val focus = MutableStateFlow(focusId)
    private val mode = MutableStateFlow(LayoutMode.HOURGLASS)
    private val generations = MutableStateFlow(3)

    /** People chosen for the connection, in order; null while the tree is shown. */
    private val connect = MutableStateFlow(if (focusId != null && connectWith != null) listOf(focusId, connectWith) else null)

    val state: StateFlow<TreeUiState?> = combine(repo.tree(treeId), focus, mode, generations, connect) { file, focusId, mode, gens, chosen ->
        if (file == null) return@combine null
        val index = TreeIndex(file)
        val rootId = focusId?.takeIf { it in index.persons }
            ?: file.tree.homePersonId?.takeIf { it in index.persons }
            ?: file.persons.firstOrNull { !it.deleted }?.id
        val connection = chosen?.let { Connections.find(index, it) }
        val layout = when {
            connection != null -> TreeLayouts.connection(index, connection, TREE_STYLE)
            rootId != null -> TreeLayouts.layout(index, rootId, mode, gens, gens, TREE_STYLE)
            else -> TreeLayout.EMPTY
        }
        TreeUiState(
            treeId, file.tree.name, index, rootId, file.tree.homePersonId, layout, mode, gens,
            canAddParent = rootId != null && TreeEditor(file, null).canAddParent(rootId),
            connection = connection,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun focus(personId: String?) { focus.value = personId }

    /** Shows the connection between [personIds] instead of the tree. */
    fun startConnection(personIds: List<String>) { connect.value = personIds.distinct() }

    fun addToConnection(personId: String) { connect.value = (connect.value.orEmpty() + personId).distinct() }

    fun removeFromConnection(personId: String) { connect.update { it?.minus(personId) } }

    /** Back to the tree. */
    fun closeConnection() { connect.value = null }

    /** The source of the last merge, while it can be undone (SPEC §9.4). */
    fun lastMerge(): String? = repo.lastMerge(treeId)

    fun undoMerge(onDone: () -> Unit) = viewModelScope.launch { repo.undoMerge(treeId); onDone() }
    fun setMode(m: LayoutMode) { mode.value = m }
    fun setGenerations(n: Int) { generations.value = n.coerceIn(1, 10) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreeScreen(
    onBack: () -> Unit,
    onPerson: (treeId: String, personId: String) -> Unit,
    onEdit: (EditPersonRoute) -> Unit,
    onSearch: (treeId: String) -> Unit,
    onMergeFile: (treeId: String, uri: android.net.Uri) -> Unit,
) {
    val vm = appViewModel { c, handle ->
        val route = handle.toRoute<TreeRoute>()
        TreeViewModel(c.repository, route.treeId, route.focusId, route.connectWith)
    }
    val state by vm.state.collectAsState()
    val exportVm = appViewModel { c, _ -> ExportViewModel(c.repository, c.exporter, vm.treeId) }
    var menu by remember { mutableStateOf(false) }
    var undoing by remember { mutableStateOf<String?>(null) }
    var undone by remember { mutableStateOf(false) }
    val pickMergeFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { onMergeFile(vm.treeId, it) } }
    val labels = rememberLabels()
    var centerRequests by remember { mutableIntStateOf(0) }
    var choosingFamily by remember { mutableStateOf(false) }
    var pickingConnection by remember { mutableStateOf(false) }
    // The person a tap on a connection chip centres; null fits the whole connection.
    var connectionCenter by remember { mutableStateOf<String?>(null) }
    val s = state
    val connection = s?.connection

    BackHandler(enabled = connection != null) { vm.closeConnection() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { onSearch(vm.treeId) }) { Icon(Icons.Default.Search, stringResource(R.string.search)) }
                    if (connection == null && s?.rootId != null) {
                        IconButton(onClick = { connectionCenter = null; vm.startConnection(listOf(s.rootId)) }) {
                            Icon(Icons.Default.Hub, stringResource(R.string.tree_connection_show))
                        }
                    }
                    IconButton(onClick = { vm.closeConnection(); vm.focus(null); centerRequests++ }) { Icon(Icons.Default.Home, stringResource(R.string.tree_go_home)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.send_tree)) },
                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                onClick = { menu = false; exportVm.openSend() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.merge_with_file)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.MergeType, null) },
                                onClick = { menu = false; pickMergeFile.launch(arrayOf("*/*")) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.export_tree)) },
                                leadingIcon = { Icon(Icons.Default.SaveAlt, null) },
                                onClick = { menu = false; exportVm.open(s?.rootId) },
                            )
                            vm.lastMerge()?.let { source ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.merge_undo)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null) },
                                    onClick = { menu = false; undoing = source },
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (s != null && connection != null) {
                ConnectionCard(
                    s, connection, labels,
                    onAdd = { pickingConnection = true },
                    onRemove = { connectionCenter = null; vm.removeFromConnection(it) },
                    onCenter = { connectionCenter = it; centerRequests++ },
                    onClose = vm::closeConnection,
                )
            } else if (s?.rootId != null) {
                RootCard(
                    s, labels,
                    onProfile = { onPerson(s.treeId, s.rootId) },
                    onAddParent = { onEdit(EditPersonRoute(s.treeId, relation = EditPersonRoute.PARENT, relativeId = s.rootId)) },
                    onAddSpouse = { onEdit(EditPersonRoute(s.treeId, relation = EditPersonRoute.SPOUSE, relativeId = s.rootId)) },
                    onAddChild = {
                        if (s.index.familiesAsPartner(s.rootId).size > 1) choosingFamily = true
                        else onEdit(EditPersonRoute(s.treeId, relation = EditPersonRoute.CHILD, relativeId = s.rootId))
                    },
                    onMode = vm::setMode,
                    onGenerations = vm::setGenerations,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                s == null -> Unit
                s.rootId == null -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.tree_empty))
                    Spacer(Modifier.padding(8.dp))
                    Button(onClick = { onEdit(EditPersonRoute(vm.treeId)) }) { Text(stringResource(R.string.tree_add_first)) }
                }
                connection != null -> TreeCanvas(
                    layout = s.layout,
                    index = s.index,
                    rootId = connectionCenter?.takeIf { it in connection.personIds },
                    labels = labels,
                    centerKey = listOf(connection.selected, connectionCenter, centerRequests),
                    onTap = { id -> onPerson(s.treeId, id) },
                    highlightIds = connection.selected.toSet(),
                    onLongPress = { id -> connectionCenter = null; vm.addToConnection(id) },
                    modifier = Modifier.fillMaxSize(),
                )
                else -> TreeCanvas(
                    layout = s.layout,
                    index = s.index,
                    rootId = s.rootId,
                    labels = labels,
                    centerKey = Triple(s.rootId, s.mode, centerRequests),
                    onTap = { id -> if (id == s.rootId) onPerson(s.treeId, id) else vm.focus(id) },
                    onLongPress = { id -> connectionCenter = null; vm.startConnection(listOf(s.rootId, id)) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    ExportDialogs(exportVm, labels)

    undoing?.let { source ->
        ConfirmDialog(
            text = stringResource(R.string.merge_undo_confirm, source),
            confirm = stringResource(R.string.merge_undo),
            onConfirm = { vm.undoMerge { undone = true } },
            onDismiss = { undoing = null },
        )
    }
    if (undone) {
        AlertDialog(
            onDismissRequest = { undone = false },
            text = { Text(stringResource(R.string.merge_undone)) },
            confirmButton = { TextButton(onClick = { undone = false }) { Text(stringResource(R.string.ok)) } },
        )
    }

    if (pickingConnection && s != null && connection != null) {
        PickPersonDialog(
            stringResource(R.string.tree_connection_pick), s.index, labels,
            onPick = { pickingConnection = false; connectionCenter = null; vm.addToConnection(it) },
            onDismiss = { pickingConnection = false },
            exclude = connection.selected.toSet(),
        )
    }

    if (choosingFamily && s?.rootId != null) {
        ChooseFamilyDialog(
            families = s.index.familiesAsPartner(s.rootId), personId = s.rootId, index = s.index, labels = labels,
            onChoose = { f -> choosingFamily = false; onEdit(EditPersonRoute(s.treeId, relation = EditPersonRoute.CHILD, relativeId = s.rootId, familyId = f.id)) },
            onDismiss = { choosingFamily = false },
        )
    }
}

@Composable
private fun RootCard(
    s: TreeUiState,
    labels: Labels,
    onProfile: () -> Unit,
    onAddParent: () -> Unit,
    onAddSpouse: () -> Unit,
    onAddChild: () -> Unit,
    onMode: (LayoutMode) -> Unit,
    onGenerations: (Int) -> Unit,
) {
    val root = s.index.person(s.rootId) ?: return
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(labels.name(root), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val span = labels.lifeSpan(s.index, root.id)
                    if (span.isNotEmpty()) Text(span, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onProfile) {
                    Icon(Icons.Default.Person, null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.tree_open_profile))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.canAddParent) AssistChip(onClick = onAddParent, label = { Text(stringResource(R.string.add_parent)) }, leadingIcon = { Icon(Icons.Default.Add, null) })
                    AssistChip(onClick = onAddSpouse, label = { Text(stringResource(R.string.add_spouse)) }, leadingIcon = { Icon(Icons.Default.Add, null) })
                    AssistChip(onClick = onAddChild, label = { Text(stringResource(R.string.add_child)) }, leadingIcon = { Icon(Icons.Default.Add, null) })
                }
                // Generations shown up and down.
                IconButton(onClick = { onGenerations(s.generations - 1) }) { Icon(Icons.Default.Remove, null) }
                Text("${s.generations}", style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { onGenerations(s.generations + 1) }) { Icon(Icons.Default.Add, stringResource(R.string.tree_generations, s.generations)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = listOf(
                        LayoutMode.ANCESTORS to R.string.mode_ancestors,
                        LayoutMode.HOURGLASS to R.string.mode_hourglass,
                        LayoutMode.DESCENDANTS to R.string.mode_descendants,
                    )
                    modes.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(
                            selected = s.mode == mode,
                            onClick = { onMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                            // No check mark: the three labels need all the width.
                            icon = {},
                            label = {
                                Text(stringResource(label), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The chosen people as chips, a chip to add one more, and the path in words (SPEC §6). A tap on
 * a chip centres that person; the chip's ✕ removes them.
 */
@Composable
private fun ConnectionCard(
    s: TreeUiState,
    connection: Connection,
    labels: Labels,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onCenter: (String) -> Unit,
    onClose: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Hub, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.tree_connection), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.tree_connection_close)) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                connection.selected.forEach { id ->
                    val name = labels.name(s.index.person(id))
                    val connected = id !in connection.unconnected
                    InputChip(
                        selected = connected,
                        onClick = { onCenter(id) },
                        label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = if (connected) null else {
                            { Icon(Icons.Default.LinkOff, null, Modifier.size(InputChipDefaults.IconSize)) }
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                stringResource(R.string.tree_connection_remove, name),
                                Modifier.size(InputChipDefaults.IconSize).clickable { onRemove(id) },
                            )
                        },
                    )
                }
                AssistChip(
                    onClick = onAdd,
                    label = { Text(stringResource(R.string.tree_connection_add)) },
                    leadingIcon = { Icon(Icons.Default.Add, null) },
                )
            }
            val text = when {
                connection.selected.size < 2 -> stringResource(R.string.tree_connection_hint)
                else -> labels.connectionPath(s.index, connection.steps)
            }
            if (text.isNotEmpty()) {
                Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
            if (connection.unconnected.isNotEmpty()) {
                Text(
                    stringResource(R.string.tree_connection_unconnected, connection.unconnected.joinToString(", ") { labels.name(s.index.person(it)) }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Picks one of [personId]'s [families]; with [newFamily], that text offers a new family instead ([onNew]). */
@Composable
fun ChooseFamilyDialog(
    families: List<Family>,
    personId: String,
    index: TreeIndex,
    labels: Labels,
    onChoose: (Family) -> Unit,
    onDismiss: () -> Unit,
    newFamily: String? = null,
    onNew: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_family)) },
        text = {
            Column {
                families.forEach { f ->
                    val spouse = index.spouse(f, personId)
                    ListItem(
                        headlineContent = {
                            Text(if (spouse != null) stringResource(R.string.family_with, labels.name(spouse)) else stringResource(R.string.family_single))
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        trailingContent = { TextButton(onClick = { onChoose(f) }) { Text(stringResource(R.string.ok)) } },
                    )
                }
                if (newFamily != null) {
                    ListItem(
                        headlineContent = { Text(newFamily) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        trailingContent = { TextButton(onClick = onNew) { Text(stringResource(R.string.ok)) } },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
