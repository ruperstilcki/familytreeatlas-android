package app.familytreeatlas.ui.trees

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.familytreeatlas.R
import app.familytreeatlas.core.gedcom.GedcomCharset
import app.familytreeatlas.io.Imported
import app.familytreeatlas.io.Inspection
import app.familytreeatlas.io.TreeImporter
import app.familytreeatlas.io.importMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data object Working : ImportState
    data class ChooseCharset(val inspection: Inspection.Gedcom) : ImportState
    data class Done(val result: Imported) : ImportState
    data class Failed(val message: String) : ImportState
    data class Unsupported(val name: String) : ImportState
}

class ImportViewModel(private val importer: TreeImporter) : ViewModel() {
    val state = MutableStateFlow<ImportState>(ImportState.Idle)

    fun start(uri: Uri) = run {
        when (val i = importer.inspect(uri)) {
            is Inspection.Fta -> ImportState.Done(importer.importFta(i))
            is Inspection.Gedcom -> if (i.charset == null) ImportState.ChooseCharset(i) else ImportState.Done(importer.importGedcom(i, null))
            is Inspection.Unsupported -> ImportState.Unsupported(i.name)
        }
    }

    fun choose(i: Inspection.Gedcom, charset: GedcomCharset) = run { ImportState.Done(importer.importGedcom(i, charset)) }

    fun dismiss() { state.value = ImportState.Idle }

    private fun run(block: suspend () -> ImportState) = viewModelScope.launch {
        state.value = ImportState.Working
        state.value = runCatching { block() }.getOrElse { ImportState.Failed(it.importMessage()) }
    }
}

/** Dialogs for the import in progress: encoding choice, result, error. */
@Composable
fun ImportDialogs(state: ImportState, vm: ImportViewModel, onOpen: (String) -> Unit) {
    when (state) {
        ImportState.Idle -> Unit
        ImportState.Working -> AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.import_working))
                }
            },
            confirmButton = {},
        )
        is ImportState.ChooseCharset -> CharsetDialog(state.inspection, onChoose = { vm.choose(state.inspection, it) }, onDismiss = vm::dismiss)
        is ImportState.Done -> AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                Column {
                    Text(pluralStringResource(R.plurals.import_done, state.result.persons, state.result.persons))
                    if (state.result.warnings.isNotEmpty()) Text(stringResource(R.string.import_warnings, state.result.warnings.size))
                }
            },
            confirmButton = { TextButton(onClick = { vm.dismiss(); onOpen(state.result.treeId) }) { Text(stringResource(R.string.import_open)) } },
            dismissButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
        is ImportState.Failed -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(R.string.import_failed, state.message)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
        is ImportState.Unsupported -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(R.string.import_unsupported, state.name)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
    }
}

/** Asks which old encoding an unlabelled GEDCOM uses, showing a few names in each (SPEC §8.1). */
@Composable
fun CharsetDialog(inspection: Inspection.Gedcom, onChoose: (GedcomCharset) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column {
                Text(stringResource(R.string.import_choose_encoding))
                listOf(
                    GedcomCharset.CP1250 to R.string.import_encoding_latin,
                    GedcomCharset.CP1251 to R.string.import_encoding_cyrillic,
                ).forEach { (cs, label) ->
                    OutlinedCard(Modifier.fillMaxWidth().padding(top = 12.dp).clickable { onChoose(cs) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                            inspection.previews[cs].orEmpty().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
