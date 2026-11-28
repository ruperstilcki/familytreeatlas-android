package app.familytreeatlas.ui.tree

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.familytreeatlas.R
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.io.ExportFormat
import app.familytreeatlas.io.TreeExporter
import app.familytreeatlas.ui.common.Labels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface ExportStatus {
    data object Idle : ExportStatus
    data object Choosing : ExportStatus
    data object Working : ExportStatus
    data object Done : ExportStatus
    data class Failed(val message: String) : ExportStatus
}

class ExportViewModel(private val repo: TreeRepository, private val exporter: TreeExporter, val treeId: String) : ViewModel() {
    val status = MutableStateFlow<ExportStatus>(ExportStatus.Idle)
    val tree = repo.tree(treeId)

    fun open() { status.value = ExportStatus.Choosing }
    fun dismiss() { status.value = ExportStatus.Idle }

    fun fileName(format: ExportFormat): String = tree.value?.let { exporter.fileName(it, format) } ?: ("tree" + format.extension)

    fun export(format: ExportFormat, uri: Uri, labels: Labels) = viewModelScope.launch {
        status.value = ExportStatus.Working
        status.value = runCatching {
            val file: TreeFile = repo.current(treeId) ?: error("Tree not found")
            exporter.export(file, format, uri, labels)
            ExportStatus.Done
        }.getOrElse { ExportStatus.Failed(it.message ?: it.toString()) }
    }
}

/** The export dialog and the system "save as" screens, one per format (each has its own type). */
@Composable
fun ExportDialogs(vm: ExportViewModel, labels: Labels) {
    val status by vm.status.collectAsState()
    val launchers = ExportFormat.entries.associateWith { format ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
            if (uri != null) vm.export(format, uri, labels) else vm.dismiss()
        }
    }
    val options = listOf(
        Triple(ExportFormat.GEDCOM, R.string.export_gedcom, R.string.export_gedcom_hint),
        Triple(ExportFormat.FTA, R.string.export_fta, R.string.export_fta_hint),
        Triple(ExportFormat.CSV, R.string.export_csv, R.string.export_csv_hint),
    )
    when (val s = status) {
        ExportStatus.Idle, ExportStatus.Working -> Unit
        ExportStatus.Choosing -> AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text(stringResource(R.string.export_title)) },
            text = {
                Column {
                    options.forEach { (format, title, hint) ->
                        ListItem(
                            headlineContent = { Text(stringResource(title)) },
                            supportingContent = { Text(stringResource(hint)) },
                            modifier = Modifier.clickable { launchers.getValue(format).launch(vm.fileName(format)) },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        ExportStatus.Done -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(R.string.export_done)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
        is ExportStatus.Failed -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(R.string.export_failed, s.message)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
    }
}
