package app.familytreeatlas.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.familytreeatlas.R
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.text.searchPersons

/**
 * Picks a person of [index] by name (Cyrillic, Latin and without diacritics alike), leaving out
 * [exclude]. The search starts with [query].
 */
@Composable
fun PickPersonDialog(
    title: String,
    index: TreeIndex,
    labels: Labels,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    query: String = "",
    exclude: Set<String> = emptySet(),
) {
    var text by remember { mutableStateOf(query) }
    val results = remember(text) { searchPersons(index.persons.values, text, limit = 30).filter { it.id !in exclude } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("pickQuery"))
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(results, key = { it.id }) { p ->
                        ListItem(
                            headlineContent = { Text(labels.name(p)) },
                            supportingContent = { labels.lifeSpan(index, p.id).takeIf { it.isNotEmpty() }?.let { Text(it) } },
                            modifier = Modifier.clickable { onPick(p.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
