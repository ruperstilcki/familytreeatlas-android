package app.familytreeatlas.ui.tree

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.familytreeatlas.R
import app.familytreeatlas.core.chart.ChartScope
import app.familytreeatlas.core.layout.Branch
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.io.ExportFormat
import app.familytreeatlas.io.ExportOptions
import app.familytreeatlas.io.ExportResult
import app.familytreeatlas.io.PosterLayout
import app.familytreeatlas.io.TreeExporter
import app.familytreeatlas.ui.common.Labels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface ExportStatus {
    data object Idle : ExportStatus
    data object Choosing : ExportStatus
    data object Sending : ExportStatus
    data class Share(val file: java.io.File, val mimeType: String) : ExportStatus
    data class ChartOptions(val format: ExportFormat) : ExportStatus
    data object Working : ExportStatus
    data class Done(val format: ExportFormat, val result: ExportResult) : ExportStatus
    data class Failed(val message: String) : ExportStatus
}

/** What part of the tree a chart shows; the person is the one in the middle of the tree view. */
enum class ScopeKind { WHOLE, ANCESTORS, DESCENDANTS, GENERATIONS, FATHER_LINE, MOTHER_LINE }

class ExportViewModel(private val repo: TreeRepository, private val exporter: TreeExporter, val treeId: String) : ViewModel() {
    val status = MutableStateFlow<ExportStatus>(ExportStatus.Idle)
    val tree = repo.tree(treeId)

    var hideLiving by mutableStateOf(false)
    var scopeKind by mutableStateOf(ScopeKind.WHOLE)
    /** 0 means all generations. */
    var generations by mutableIntStateOf(0)
    var poster by mutableStateOf(PosterLayout.SINGLE)
    var personId: String? = null
        private set

    fun open(focusPersonId: String?) {
        personId = focusPersonId
        if (focusPersonId == null) scopeKind = ScopeKind.WHOLE
        status.value = ExportStatus.Choosing
    }

    fun chartOptions(format: ExportFormat) { status.value = ExportStatus.ChartOptions(format) }

    fun openSend() { status.value = ExportStatus.Sending }

    /** "Send tree": writes the file and hands it to the share sheet (SPEC §10, variant A). */
    fun send(format: ExportFormat, labels: Labels) = viewModelScope.launch {
        status.value = ExportStatus.Working
        status.value = runCatching {
            val file: TreeFile = repo.current(treeId) ?: error("Tree not found")
            val out = exporter.shareFile(file, format, labels, ExportOptions(hideLiving = hideLiving))
            // .ged has no registered type; most apps send any file as a document this way.
            ExportStatus.Share(out, if (format == ExportFormat.FTA) "application/zip" else "application/octet-stream")
        }.getOrElse { ExportStatus.Failed(it.message ?: it.toString()) }
    }
    fun dismiss() { status.value = ExportStatus.Idle }

    fun fileName(format: ExportFormat): String = tree.value?.let { exporter.fileName(it, format) } ?: ("tree" + format.extension)

    fun scope(): ChartScope {
        val p = personId ?: return ChartScope.WholeTree
        val n = generations.takeIf { it > 0 }
        return when (scopeKind) {
            ScopeKind.WHOLE -> ChartScope.WholeTree
            ScopeKind.ANCESTORS -> ChartScope.Ancestors(p, n)
            ScopeKind.DESCENDANTS -> ChartScope.Descendants(p, n)
            ScopeKind.GENERATIONS -> ChartScope.Generations(p, n ?: 3)
            ScopeKind.FATHER_LINE -> ChartScope.BranchOf(p, Branch.FIRST_PARENT, n)
            ScopeKind.MOTHER_LINE -> ChartScope.BranchOf(p, Branch.SECOND_PARENT, n)
        }
    }

    fun export(format: ExportFormat, uri: Uri, labels: Labels) = viewModelScope.launch {
        status.value = ExportStatus.Working
        status.value = runCatching {
            val file: TreeFile = repo.current(treeId) ?: error("Tree not found")
            val options = ExportOptions(hideLiving = hideLiving, scope = scope(), poster = poster)
            ExportStatus.Done(format, exporter.export(file, format, uri, labels, options))
        }.getOrElse { ExportStatus.Failed(it.message ?: it.toString()) }
    }
}

/** The export dialogs and the system "save as" screens, one per format (each has its own type). */
@Composable
fun ExportDialogs(vm: ExportViewModel, labels: Labels) {
    val status by vm.status.collectAsState()
    val file by vm.tree.collectAsState()
    val launchers = ExportFormat.entries.associateWith { format ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
            if (uri != null) vm.export(format, uri, labels) else vm.dismiss()
        }
    }
    val save = { f: ExportFormat -> launchers.getValue(f).launch(vm.fileName(f)) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val shareTitle = stringResource(R.string.send_tree)
    when (val s = status) {
        ExportStatus.Idle -> Unit
        ExportStatus.Sending -> AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text(stringResource(R.string.send_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.export_hide_living)) },
                        supportingContent = { Text(stringResource(R.string.export_hide_living_hint)) },
                        trailingContent = { Switch(checked = vm.hideLiving, onCheckedChange = { vm.hideLiving = it }) },
                    )
                    Option(R.string.export_fta, R.string.send_fta_hint) { vm.send(ExportFormat.FTA, labels) }
                    Option(R.string.export_gedcom, R.string.send_gedcom_hint) { vm.send(ExportFormat.GEDCOM, labels) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        is ExportStatus.Share -> androidx.compose.runtime.LaunchedEffect(s) {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", s.file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = s.mimeType
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, s.file.name)
                clipData = android.content.ClipData.newRawUri(s.file.name, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(android.content.Intent.createChooser(send, shareTitle))
            vm.dismiss()
        }
        ExportStatus.Choosing -> AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text(stringResource(R.string.export_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.export_hide_living)) },
                        supportingContent = { Text(stringResource(R.string.export_hide_living_hint)) },
                        trailingContent = { Switch(checked = vm.hideLiving, onCheckedChange = { vm.hideLiving = it }) },
                    )
                    Heading(R.string.export_section_data)
                    Option(R.string.export_gedcom, R.string.export_gedcom_hint) { save(ExportFormat.GEDCOM) }
                    Option(R.string.export_fta, R.string.export_fta_hint) { save(ExportFormat.FTA) }
                    Option(R.string.export_csv, R.string.export_csv_hint) { save(ExportFormat.CSV) }
                    Heading(R.string.export_section_charts)
                    Option(R.string.export_pdf_poster, R.string.export_pdf_poster_hint) { vm.chartOptions(ExportFormat.PDF_POSTER) }
                    Option(R.string.export_pdf_book, R.string.export_pdf_book_hint) { vm.chartOptions(ExportFormat.PDF_BOOK) }
                    Option(R.string.export_svg, R.string.export_svg_hint) { vm.chartOptions(ExportFormat.SVG) }
                    Option(R.string.export_png, R.string.export_png_hint) { vm.chartOptions(ExportFormat.PNG) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        is ExportStatus.ChartOptions -> AlertDialog(
            onDismissRequest = vm::dismiss,
            title = { Text(stringResource(R.string.chart_options)) },
            text = {
                val name = vm.personId?.let { id -> file?.let { labels.name(TreeIndex(it).person(id)) } }.orEmpty()
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val kinds = buildList {
                        add(ScopeKind.WHOLE to stringResource(R.string.scope_whole))
                        if (vm.personId != null) {
                            add(ScopeKind.ANCESTORS to stringResource(R.string.scope_ancestors, name))
                            add(ScopeKind.DESCENDANTS to stringResource(R.string.scope_descendants, name))
                            add(ScopeKind.GENERATIONS to stringResource(R.string.scope_generations, name))
                            add(ScopeKind.FATHER_LINE to stringResource(R.string.scope_branch_first, name))
                            add(ScopeKind.MOTHER_LINE to stringResource(R.string.scope_branch_second, name))
                        }
                    }
                    kinds.forEach { (kind, label) -> Choice(label, vm.scopeKind == kind) { vm.scopeKind = kind } }
                    if (vm.scopeKind != ScopeKind.WHOLE) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp)) {
                            Text(stringResource(R.string.chart_generations), modifier = Modifier.weight(1f))
                            val min = if (vm.scopeKind == ScopeKind.GENERATIONS) 1 else 0
                            IconButton(onClick = { vm.generations = (vm.generations - 1).coerceAtLeast(min) }) { Icon(Icons.Default.Remove, null) }
                            Text(if (vm.generations == 0) stringResource(R.string.chart_generations_all) else "${vm.generations}")
                            IconButton(onClick = { vm.generations = (vm.generations + 1).coerceAtMost(30) }) { Icon(Icons.Default.Add, null) }
                        }
                    }
                    if (s.format == ExportFormat.PDF_POSTER) {
                        Heading(R.string.poster_layout)
                        listOf(PosterLayout.SINGLE to R.string.poster_single, PosterLayout.A4 to R.string.poster_a4, PosterLayout.A3 to R.string.poster_a3)
                            .forEach { (layout, label) -> Choice(stringResource(label), vm.poster == layout) { vm.poster = layout } }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { save(s.format) }) { Text(stringResource(R.string.export_save)) } },
            dismissButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
        ExportStatus.Working -> AlertDialog(onDismissRequest = {}, text = { CircularProgressIndicator() }, confirmButton = {})
        is ExportStatus.Done -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = {
                val r = s.result
                Text(
                    when {
                        s.format == ExportFormat.PNG && !r.pngSharp -> stringResource(R.string.export_png_small)
                        s.format == ExportFormat.PDF_POSTER && r.posterScale < 1.0 ->
                            stringResource(R.string.export_poster_scaled, (r.posterScale * 100).toInt())
                        r.pages != null -> pluralStringResource(R.plurals.export_pages, r.pages, r.pages)
                        else -> stringResource(R.string.export_done)
                    },
                )
            },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
        is ExportStatus.Failed -> AlertDialog(
            onDismissRequest = vm::dismiss,
            text = { Text(stringResource(R.string.export_failed, s.message)) },
            confirmButton = { TextButton(onClick = vm::dismiss) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun Heading(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Option(title: Int, hint: Int, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(stringResource(title)) }, supportingContent = { Text(stringResource(hint)) }, modifier = Modifier.clickable(onClick = onClick))
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, onClick = onClick),
    )
}
