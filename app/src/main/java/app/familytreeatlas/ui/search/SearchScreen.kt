package app.familytreeatlas.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import app.familytreeatlas.R
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.text.searchPersons
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.ui.SearchRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.rememberLabels

class SearchViewModel(repo: TreeRepository, val treeId: String) : ViewModel() {
    val tree = repo.tree(treeId)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onPerson: (treeId: String, personId: String) -> Unit) {
    val vm = appViewModel { c, handle -> SearchViewModel(c.repository, handle.toRoute<SearchRoute>().treeId) }
    val file by vm.tree.collectAsState()
    val labels = rememberLabels()
    var query by rememberSaveable { mutableStateOf("") }
    val index = remember(file) { file?.let { TreeIndex(it) } }
    val results = remember(file, query) { file?.let { searchPersons(it.persons, query) }.orEmpty() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.search)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus).testTag("query"),
            )
            if (query.isNotBlank() && results.isEmpty()) {
                Text(stringResource(R.string.search_none), modifier = Modifier.padding(16.dp))
            }
            LazyColumn {
                items(results, key = { it.id }) { p ->
                    ListItem(
                        headlineContent = { Text(labels.name(p)) },
                        supportingContent = {
                            val span = index?.let { labels.lifeSpan(it, p.id) }.orEmpty()
                            val extra = listOfNotNull(p.birthSurname?.let { stringResource(R.string.person_born_as, it) }, p.nickname?.let { "„$it“" }, span.ifEmpty { null })
                            if (extra.isNotEmpty()) Text(extra.joinToString(" · "))
                        },
                        modifier = Modifier.clickable { onPerson(vm.treeId, p.id) },
                    )
                }
            }
        }
    }
}
