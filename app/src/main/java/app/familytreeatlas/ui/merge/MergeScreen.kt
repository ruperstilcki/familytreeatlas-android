package app.familytreeatlas.ui.merge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.familytreeatlas.AppContainer
import app.familytreeatlas.R
import app.familytreeatlas.core.merge.Choice
import app.familytreeatlas.core.merge.ConsistencyWarning
import app.familytreeatlas.core.merge.Difference
import app.familytreeatlas.core.merge.EventDifference
import app.familytreeatlas.core.merge.FieldDifference
import app.familytreeatlas.core.merge.MatchReason
import app.familytreeatlas.core.merge.MergeResult
import app.familytreeatlas.core.merge.MergeSession
import app.familytreeatlas.core.merge.PersonField
import app.familytreeatlas.core.merge.Suggestion
import app.familytreeatlas.core.merge.WarningType
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.text.searchPersons
import app.familytreeatlas.ui.MergeRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.DatedText
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.SectionTitle
import app.familytreeatlas.ui.common.rememberLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface MergeStatus {
    data object Loading : MergeStatus
    data object Ready : MergeStatus
    data object Working : MergeStatus
    data class Done(val result: MergeResult) : MergeStatus
    data class Failed(val message: String) : MergeStatus
}

/** A difference with the choice currently made for it. */
data class DiffView(val diff: Difference, val choice: Choice)

data class MatchedView(val theirId: String, val myId: String, val reason: MatchReason?, val diffs: List<DiffView>)

/**
 * What the screen shows of the session, recomputed (off the main thread) after every decision.
 * The screen reads only this and the two trees' indexes, which never change.
 */
data class MergeView(
    val current: Suggestion? = null,
    val currentDiffs: List<DiffView> = emptyList(),
    val remaining: Int = 0,
    val matched: List<MatchedView> = emptyList(),
    val unmatched: List<Person> = emptyList(),
    val known: Int = 0,
)

class MergeViewModel(private val c: AppContainer, val treeId: String, key: String) : ViewModel() {
    var status by mutableStateOf<MergeStatus>(MergeStatus.Loading)
        private set
    var view by mutableStateOf(MergeView())
        private set
    /** Compose state, so the screen shows the session as soon as it is ready. */
    var session by mutableStateOf<MergeSession?>(null)
        private set
    private val theirs = c.pendingTrees.remove(key)

    /** The session is not thread-safe: every change and every read for [view] holds this. */
    private val lock = kotlinx.coroutines.sync.Mutex()

    init {
        viewModelScope.launch {
            runCatching {
                val mine = c.repository.current(treeId) ?: error("Tree not found")
                val t = theirs ?: error("The received file is no longer available; open it again")
                session = withContext(Dispatchers.Default) { MergeSession(mine, t, c.settings.userId) }
                refresh()
                status = MergeStatus.Ready
            }.onFailure { status = MergeStatus.Failed(it.message ?: it.toString()) }
        }
    }

    private fun build(s: MergeSession): MergeView {
        val suggestions = s.suggestions()
        val current = suggestions.firstOrNull()
        fun views(theirId: String, myId: String) = s.differences(theirId, myId).map { DiffView(it, s.choice(theirId, it)) }
        return MergeView(
            current = current,
            currentDiffs = current?.let { views(it.theirId, it.myId) }.orEmpty(),
            remaining = suggestions.size,
            matched = s.matches.map { (t, m) -> MatchedView(t, m, s.reason(t), views(t, m)) },
            unmatched = s.unmatched,
            known = s.matches.count { s.reason(it.key) != MatchReason.USER },
        )
    }

    private suspend fun refresh() {
        val s = session ?: return
        view = withContext(Dispatchers.Default) { lock.withLock { build(s) } }
    }

    private fun act(block: MergeSession.() -> Unit) = viewModelScope.launch {
        val s = session ?: return@launch
        view = withContext(Dispatchers.Default) { lock.withLock { s.block(); build(s) } }
    }

    fun accept(s: Suggestion) = act { accept(s.theirId, s.myId) }
    fun reject(s: Suggestion) = act { reject(s.theirId, s.myId) }
    fun skip(s: Suggestion) = act { skip(s.theirId) }
    fun link(theirId: String, myId: String) = act { accept(theirId, myId) }
    fun unlink(theirId: String) = act { unlink(theirId) }
    fun choose(theirId: String, key: String, choice: Choice) = act { choose(theirId, key, choice) }

    fun apply() = viewModelScope.launch {
        val s = session ?: return@launch
        status = MergeStatus.Working
        status = runCatching {
            val result = withContext(Dispatchers.Default) { lock.withLock { s.apply() } }
            c.repository.applyMerge(treeId, result, s.theirs.tree.name)
            MergeStatus.Done(result)
        }.getOrElse { MergeStatus.Failed(it.message ?: it.toString()) }
    }

    fun undo(onDone: () -> Unit) = viewModelScope.launch { c.repository.undoMerge(treeId); onDone() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeScreen(onBack: () -> Unit, onOpenTree: (String) -> Unit) {
    val vm = appViewModel { c, handle ->
        val route = handle.toRoute<MergeRoute>()
        MergeViewModel(c, route.treeId, route.key)
    }
    val labels = rememberLabels()
    var picking by remember { mutableStateOf<Person?>(null) }
    val session = vm.session

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.merge_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
        bottomBar = {
            if (vm.status == MergeStatus.Ready && session != null) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
                        Button(onClick = vm::apply, modifier = Modifier.fillMaxWidth().testTag("apply")) { Text(stringResource(R.string.merge_apply)) }
                        Text(
                            stringResource(R.string.merge_apply_hint, vm.view.unmatched.size, vm.view.matched.size),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                        )
                    }
                }
            }
        },
    ) { padding ->
        when (val status = vm.status) {
            MergeStatus.Loading, MergeStatus.Working -> Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(stringResource(if (status == MergeStatus.Loading) R.string.merge_reading else R.string.merge_working), modifier = Modifier.padding(16.dp))
            }
            is MergeStatus.Failed -> Text(stringResource(R.string.merge_failed, status.message), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(padding).padding(16.dp))
            is MergeStatus.Done -> Done(status.result, session, labels, Modifier.padding(padding), onOpen = { onOpenTree(vm.treeId) }, onUndo = { vm.undo { onOpenTree(vm.treeId) } })
            MergeStatus.Ready -> if (session != null) {
                val v = vm.view
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    item {
                        Text(
                            stringResource(
                                R.string.merge_summary, session.theirs.tree.name,
                                androidx.compose.ui.res.pluralStringResource(R.plurals.person_count, session.theirPersons.size, session.theirPersons.size),
                                // Known + to decide + new adds up to their persons (one suggestion per person).
                                v.known, v.remaining, v.unmatched.size - v.remaining,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    item {
                        val next = v.current
                        if (next == null) {
                            Text(stringResource(R.string.merge_no_more), modifier = Modifier.padding(horizontal = 16.dp))
                        } else {
                            PairCard(next, v.currentDiffs, session, labels, remaining = v.remaining, vm = vm)
                        }
                    }
                    if (v.matched.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.merge_matched)) }
                        items(v.matched, key = { "m-${it.theirId}" }) { m -> MatchedRow(m, session, labels, vm) }
                    }
                    if (v.unmatched.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.merge_new)) }
                        items(v.unmatched, key = { "n-${it.id}" }) { p ->
                            ListItem(
                                headlineContent = { Text(labels.name(p)) },
                                supportingContent = { labels.lifeSpan(session.their, p.id).takeIf { it.isNotEmpty() }?.let { Text(it) } },
                                trailingContent = { TextButton(onClick = { picking = p }) { Text(stringResource(R.string.merge_is_same_as)) } },
                            )
                        }
                    }
                    item { Spacer(Modifier.padding(24.dp)) }
                }
            }
        }
    }

    val p = picking
    if (p != null && session != null) {
        val taken = vm.view.matched.mapTo(HashSet()) { it.myId }
        PickPersonDialog(p, session, taken, labels, onPick = { vm.link(p.id, it); picking = null }, onDismiss = { picking = null })
    }
}

/** One suggestion: the two persons side by side, what differs (as if accepted), and the decision. */
@Composable
private fun PairCard(s: Suggestion, preview: List<DiffView>, session: MergeSession, labels: Labels, remaining: Int, vm: MergeViewModel) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag("pair")) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.merge_question), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.merge_similarity, s.score) + (if (s.relatives > 0) " · " + stringResource(R.string.merge_relatives, s.relatives) else "") +
                    " · " + stringResource(R.string.merge_remaining, remaining),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.padding(top = 8.dp)) {
                PersonSummary(stringResource(R.string.merge_mine), session.my, s.myId, labels, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PersonSummary(stringResource(R.string.merge_theirs), session.their, s.theirId, labels, Modifier.weight(1f))
            }
            if (preview.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                preview.forEach { d -> DifferenceRow(s.theirId, d, session, labels, vm) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.accept(s) }, modifier = Modifier.weight(1f).testTag("same")) { Text(stringResource(R.string.merge_same)) }
                OutlinedButton(onClick = { vm.reject(s) }, modifier = Modifier.weight(1f).testTag("notSame")) { Text(stringResource(R.string.merge_not_same)) }
            }
            TextButton(onClick = { vm.skip(s) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.merge_skip)) }
        }
    }
}

@Composable
private fun PersonSummary(title: String, index: TreeIndex, id: String, labels: Labels, modifier: Modifier) {
    val p = index.person(id)
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(labels.name(p), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        p?.birthSurname?.let { Text(stringResource(R.string.person_born_as, it), style = MaterialTheme.typography.bodySmall) }
        index.birth(id)?.let { DatedText("∗ " + labels.dateAndPlace(it, index), it.date, labels, style = MaterialTheme.typography.bodySmall) }
        index.death(id)?.let { DatedText("† " + labels.dateAndPlace(it, index), it.date, labels, style = MaterialTheme.typography.bodySmall) }
        val (a, b) = index.parents(id)
        listOfNotNull(a, b).takeIf { it.isNotEmpty() }?.let { ps ->
            Text(stringResource(R.string.parents) + ": " + ps.joinToString(", ") { labels.name(it) }, style = MaterialTheme.typography.bodySmall)
        }
        index.familiesAsPartner(id).mapNotNull { index.spouse(it, id) }.takeIf { it.isNotEmpty() }?.let { ss ->
            Text(stringResource(R.string.book_partner) + ": " + ss.joinToString(", ") { labels.name(it) }, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One differing field: mine / theirs (/ both for life events). */
@Composable
private fun DifferenceRow(theirId: String, view: DiffView, session: MergeSession, labels: Labels, vm: MergeViewModel) {
    val d = view.diff
    // Dates of the two events, for the calendar reminder under each.
    val (myDate, theirDate) = (d as? EventDifference)?.let { it.mine?.date to it.theirs.date } ?: (null to null)
    val (title, mine, theirs) = when (d) {
        is FieldDifference -> Triple(
            stringResource(
                when (d.field) {
                    PersonField.GIVEN_NAMES -> R.string.person_given_names
                    PersonField.SURNAME -> R.string.person_surname
                    PersonField.BIRTH_SURNAME -> R.string.person_birth_surname
                    PersonField.NICKNAME -> R.string.person_nickname
                    PersonField.SEX -> R.string.person_sex
                },
            ),
            d.mine?.let { if (d.field == PersonField.SEX) labels.sex(Sex.valueOf(it)) else it },
            if (d.field == PersonField.SEX) labels.sex(Sex.valueOf(d.theirs)) else d.theirs,
        )
        is EventDifference -> Triple(
            labels.eventType(d.type),
            d.mine?.let { labels.dateAndPlace(it, session.my, allPlaces = true) },
            labels.dateAndPlace(d.theirs, session.their, allPlaces = true),
        )
    }
    val empty = stringResource(R.string.merge_empty)
    val current = view.choice
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        val options = buildList {
            add(Triple(Choice.MINE, stringResource(R.string.merge_choice_mine) + ": " + (mine?.ifEmpty { null } ?: empty), myDate))
            add(Triple(Choice.THEIRS, stringResource(R.string.merge_choice_theirs) + ": " + theirs.ifEmpty { empty }, theirDate))
            if (d.canKeepBoth) add(Triple(Choice.BOTH, stringResource(R.string.merge_choice_both), null))
        }
        // One row per option: values such as dates and places are too long for side-by-side buttons.
        options.forEach { (choice, label, date) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().selectable(selected = current == choice, role = Role.RadioButton) { vm.choose(theirId, d.key, choice) },
            ) {
                RadioButton(selected = current == choice, onClick = null)
                DatedText(label, date, labels, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp))
            }
        }
    }
}

@Composable
private fun MatchedRow(m: MatchedView, session: MergeSession, labels: Labels, vm: MergeViewModel) {
    var open by remember { mutableStateOf(false) }
    val (theirId, myId, reason, diffs) = m
    Column {
        ListItem(
            headlineContent = { Text(labels.name(session.my.person(myId))) },
            supportingContent = {
                val theirName = labels.name(session.their.person(theirId))
                Text(if (theirName != labels.name(session.my.person(myId))) "= $theirName" else labels.lifeSpan(session.my, myId))
            },
            trailingContent = {
                if (reason == MatchReason.USER) TextButton(onClick = { vm.unlink(theirId) }) { Text(stringResource(R.string.merge_separate)) }
            },
            modifier = Modifier.clickable(enabled = diffs.isNotEmpty()) { open = !open },
            overlineContent = if (diffs.isNotEmpty()) ({ Text("${diffs.size} ≠") }) else null,
        )
        if (open) Column(Modifier.padding(horizontal = 16.dp)) { diffs.forEach { DifferenceRow(theirId, it, session, labels, vm) } }
    }
}

/** "Same as…": the user names the matching person in their own tree (an anchor, SPEC §9.2). */
@Composable
private fun PickPersonDialog(their: Person, session: MergeSession, taken: Set<String>, labels: Labels, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf(listOfNotNull(their.givenNames, their.surname).joinToString(" ")) }
    val results = remember(query) { searchPersons(session.my.persons.values, query, limit = 30).filter { it.id !in taken } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.merge_pick, labels.name(their))) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(results, key = { it.id }) { p ->
                        ListItem(
                            headlineContent = { Text(labels.name(p)) },
                            supportingContent = { labels.lifeSpan(session.my, p.id).takeIf { it.isNotEmpty() }?.let { Text(it) } },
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

@Composable
private fun Done(result: MergeResult, session: MergeSession?, labels: Labels, modifier: Modifier, onOpen: () -> Unit, onUndo: () -> Unit) {
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.merge_done), style = MaterialTheme.typography.headlineSmall) }
        item { Text(stringResource(R.string.merge_done_text, result.report.personsAdded, result.report.personsMerged)) }
        if (result.warnings.isNotEmpty() && session != null) {
            item { Text(stringResource(R.string.merge_check), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
            items(result.warnings) { w -> Text("• " + warningText(w, session, labels), style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                Button(onClick = onOpen, modifier = Modifier.testTag("open")) { Text(stringResource(R.string.merge_open)) }
                FilledTonalButton(onClick = onUndo) { Text(stringResource(R.string.merge_undo)) }
            }
        }
    }
}

@Composable
private fun warningText(w: ConsistencyWarning, session: MergeSession, labels: Labels): String {
    // Names from either tree: the person may have come from theirs.
    fun name(id: String?) = id?.let { session.my.person(it) ?: session.their.person(it) }.let { labels.name(it) }
    val res = when (w.type) {
        WarningType.TWO_FATHERS -> R.string.warning_two_fathers
        WarningType.TWO_MOTHERS -> R.string.warning_two_mothers
        WarningType.BORN_BEFORE_PARENT -> R.string.warning_born_before_parent
        WarningType.PARENT_TOO_YOUNG -> R.string.warning_parent_too_young
        WarningType.BORN_AFTER_MOTHER_DIED -> R.string.warning_born_after_mother_died
        WarningType.BORN_AFTER_FATHER_DIED -> R.string.warning_born_after_father_died
        WarningType.DEATH_BEFORE_BIRTH -> R.string.warning_death_before_birth
        WarningType.OWN_ANCESTOR -> R.string.warning_own_ancestor
    }
    return stringResource(res, name(w.personId), name(w.otherId))
}
