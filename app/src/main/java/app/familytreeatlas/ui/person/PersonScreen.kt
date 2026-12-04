package app.familytreeatlas.ui.person

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.navigation.toRoute
import app.familytreeatlas.R
import app.familytreeatlas.core.model.Association
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Media
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.ParentSide
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.ui.EditPersonRoute
import app.familytreeatlas.ui.PersonRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.CalendarNote
import app.familytreeatlas.ui.common.ConfirmDialog
import app.familytreeatlas.ui.common.DatedText
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.PhotoThumbnail
import app.familytreeatlas.ui.common.PickPersonDialog
import app.familytreeatlas.ui.common.SectionTitle
import app.familytreeatlas.ui.common.openInGoogleMaps
import app.familytreeatlas.ui.common.point
import app.familytreeatlas.ui.common.rememberLabels
import app.familytreeatlas.ui.tree.ChooseFamilyDialog
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonScreen(
    onBack: () -> Unit,
    onPerson: (treeId: String, personId: String) -> Unit,
    onEdit: (EditPersonRoute) -> Unit,
    onShowInTree: (treeId: String, personId: String) -> Unit,
    onShowConnection: (treeId: String, personId: String, otherId: String) -> Unit,
) {
    val vm = appViewModel { c, handle ->
        val route = handle.toRoute<PersonRoute>()
        PersonViewModel(c.repository, c.photos, route.treeId, route.personId)
    }
    val state by vm.state.collectAsState()
    val error by vm.error.collectAsState()
    val labels = rememberLabels()
    val s = state
    val person = s?.person

    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<Event?>(null) }
    var addingEvent by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<Note?>(null) }
    var addingNote by remember { mutableStateOf(false) }
    var editingFamily by remember { mutableStateOf<Family?>(null) }
    var choosingFamily by remember { mutableStateOf(false) }
    var addingSibling by remember { mutableStateOf(false) }
    var halfSibling by remember { mutableStateOf<Pair<ParentSide, Sex>?>(null) }
    var addingKum by remember { mutableStateOf(false) }
    var kumTarget by remember { mutableStateOf<KumTarget?>(null) }
    var pickingKum by remember { mutableStateOf<KumTarget?>(null) }
    var removingKum by remember { mutableStateOf<Pair<Association, String>?>(null) }
    var pickingConnection by remember { mutableStateOf(false) }
    var photoMenu by remember { mutableStateOf<Media?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::addPhoto) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = cameraPath
        if (ok && path != null) vm.addPhoto(android.net.Uri.fromFile(File(path)))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(labels.name(person), maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (person != null) {
                        IconButton(onClick = { onEdit(EditPersonRoute(vm.treeId, person.id)) }) { Icon(Icons.Default.Edit, stringResource(R.string.edit)) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (s.isHome) R.string.person_is_home else R.string.person_set_home)) },
                                    leadingIcon = { Icon(if (s.isHome) Icons.Default.Home else Icons.Outlined.Home, null) },
                                    enabled = !s.isHome,
                                    onClick = { menu = false; vm.setHome() },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.person_show_in_tree)) },
                                    leadingIcon = { Icon(Icons.Default.AccountTree, null) },
                                    onClick = { menu = false; onShowInTree(vm.treeId, person.id) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.person_connection)) },
                                    leadingIcon = { Icon(Icons.Default.Hub, null) },
                                    onClick = { menu = false; pickingConnection = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.person_delete)) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null) },
                                    onClick = { menu = false; deleting = true },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (s == null || person == null) return@Scaffold
        val index = s.index

        /** Opens the form for a brother or sister ([side] null), or a half-sibling in [familyId] (null: a new family). */
        fun addSibling(side: ParentSide?, sex: Sex, familyId: String? = null) = onEdit(
            EditPersonRoute(
                vm.treeId, relation = if (side == null) EditPersonRoute.SIBLING else EditPersonRoute.HALF_SIBLING,
                relativeId = person.id, familyId = familyId, sex = sex.name,
                side = side?.let { if (it == ParentSide.FATHER) EditPersonRoute.FATHER else EditPersonRoute.MOTHER },
            ),
        )

        /** The shared parent's families other than the person's own: where a half-sibling may belong. */
        fun otherFamilies(side: ParentSide): List<Family> {
            val parent = index.parentOn(person.id, side) ?: return emptyList()
            val own = index.parentLinks(person.id).mapTo(HashSet()) { it.familyId }
            return index.familiesAsPartner(parent.id).filter { it.id !in own }
        }
        val couples = index.familiesAsPartner(person.id).filter { index.spouse(it, person.id) != null }

        /** Rows for kumovi; the trailing button removes the kumstvo, not the person. */
        fun LazyListScope.kumRows(associations: List<Association>) = associations.forEach { a ->
            val kum = index.person(a.associateId) ?: return@forEach
            item(key = "kum-${a.id}") {
                RelativeRow(kum, labels.kum(a.role, kum.sex), labels, s, onClick = { onPerson(vm.treeId, kum.id) }, trailing = {
                    IconButton(onClick = { removingKum = a to labels.name(kum) }) { Icon(Icons.Default.Close, stringResource(R.string.kum_remove)) }
                })
            }
        }

        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { Header(person, s, labels, vm) }
            error?.let { item { Text(stringResource(R.string.error_generic, it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }

            // Relatives
            item { SectionTitle(stringResource(R.string.relatives)) }
            val (p1, p2) = index.parents(person.id)
            listOfNotNull(p1, p2).forEachIndexed { i, parent ->
                item(key = "parent-${parent.id}") {
                    RelativeRow(parent, if (i == 0) stringResource(R.string.parents) else null, labels, s, onClick = { onPerson(vm.treeId, parent.id) })
                }
            }
            index.siblings(person.id).forEach { sibling ->
                item(key = "sibling-${sibling.person.id}") {
                    RelativeRow(sibling.person, labels.sibling(sibling.kind, sibling.person.sex), labels, s, onClick = { onPerson(vm.treeId, sibling.person.id) })
                }
            }
            kumRows(index.associations(person.id))
            index.familiesAsPartner(person.id).forEach { family ->
                val spouse = index.spouse(family, person.id)
                val marriage = index.events(family.id).firstOrNull { it.type == EventType.MARRIAGE }
                if (spouse != null) item(key = "spouse-${family.id}") {
                    val label = listOf(labels.familyType(family.type), marriage?.let { stringResource(R.string.family_married_on, labels.dateAndPlace(it, index)) })
                        .filterNotNull().joinToString(" · ")
                    RelativeRow(spouse, label, labels, s, relationDate = marriage?.date, onClick = { onPerson(vm.treeId, spouse.id) }, trailing = {
                        IconButton(onClick = { editingFamily = family }) { Icon(Icons.Default.Favorite, stringResource(R.string.family_edit)) }
                    })
                }
                kumRows(index.associations(family.id))
                index.children(family.id).forEachIndexed { i, child ->
                    item(key = "child-${family.id}-${child.id}") {
                        RelativeRow(child, if (i == 0) stringResource(R.string.children) else null, labels, s, onClick = { onPerson(vm.treeId, child.id) })
                    }
                }
            }
            // Kumčad: whose kum this person is.
            index.associationsOf(person.id).forEach { a ->
                val couple = index.families[a.ownerId]
                val shown = index.person(a.ownerId) ?: couple?.let { index.person(it.partner1Id) ?: index.person(it.partner2Id) } ?: return@forEach
                item(key = "kumce-${a.id}") {
                    val name = couple?.let { coupleName(it, index, labels) } ?: labels.name(shown)
                    val relation = stringResource(if (a.role == AssociationRole.GODPARENT) R.string.godchild else R.string.wedding_witness_of)
                    RelativeRow(shown, relation, labels, s, name = name.takeIf { couple != null }, onClick = { onPerson(vm.treeId, shown.id) }, trailing = {
                        IconButton(onClick = { removingKum = a to name }) { Icon(Icons.Default.Close, stringResource(R.string.kum_remove)) }
                    })
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.canAddParent) AssistChip(
                        onClick = { onEdit(EditPersonRoute(vm.treeId, relation = EditPersonRoute.PARENT, relativeId = person.id)) },
                        label = { Text(stringResource(R.string.add_parent)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                    AssistChip(
                        onClick = { onEdit(EditPersonRoute(vm.treeId, relation = EditPersonRoute.SPOUSE, relativeId = person.id)) },
                        label = { Text(stringResource(R.string.add_spouse)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                    AssistChip(
                        onClick = {
                            if (index.familiesAsPartner(person.id).size > 1) choosingFamily = true
                            else onEdit(EditPersonRoute(vm.treeId, relation = EditPersonRoute.CHILD, relativeId = person.id))
                        },
                        label = { Text(stringResource(R.string.add_child)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                    AssistChip(
                        onClick = { addingSibling = true },
                        label = { Text(stringResource(R.string.add_sibling)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                    AssistChip(
                        onClick = { if (couples.isEmpty()) kumTarget = KumTarget(person.id, AssociationRole.GODPARENT) else addingKum = true },
                        label = { Text(stringResource(R.string.add_kum)) }, leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                }
            }

            // Events
            item { SectionTitle(stringResource(R.string.events)) }
            items(index.shownEvents(person.id), key = { "event-${it.id}" }) { e ->
                val type = labels.eventType(e) + if (e.isAlternative) " (${stringResource(R.string.event_alternative)})" else ""
                ListItem(
                    headlineContent = { Text(type) },
                    supportingContent = {
                        val dateAndPlace = labels.dateAndPlace(e, index)
                        val description = e.description.orEmpty()
                        if (dateAndPlace.isNotEmpty() || description.isNotEmpty()) Column {
                            if (dateAndPlace.isNotEmpty()) DatedText(dateAndPlace, e.date, labels)
                            if (description.isNotEmpty()) Text(description)
                        }
                    },
                    modifier = Modifier.clickable { editingEvent = e },
                )
            }
            item { TextButton(onClick = { addingEvent = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Default.Add, null); Text(stringResource(R.string.event_add)) } }

            // Photos
            item { SectionTitle(stringResource(R.string.photos)) }
            item {
                val photos = index.photos(person.id)
                if (photos.isNotEmpty()) {
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(photos, key = { it.id }) { m ->
                            PhotoThumbnail(vm.photos.file(m), 96.dp, m.caption, Modifier.clickable { photoMenu = m })
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Default.PhotoLibrary, null); Text(" " + stringResource(R.string.photo_gallery))
                    }
                    TextButton(onClick = {
                        val (file, uri) = vm.photos.cameraTarget()
                        cameraPath = file.path
                        takePhoto.launch(uri)
                    }) { Icon(Icons.Default.PhotoCamera, null); Text(" " + stringResource(R.string.photo_camera)) }
                }
            }

            // Notes
            item { SectionTitle(stringResource(R.string.notes)) }
            items(index.notes(person.id), key = { "note-${it.id}" }) { n -> NoteRow(n, labels, onClick = { editingNote = n }) }
            item { TextButton(onClick = { addingNote = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Icon(Icons.Default.Add, null); Text(stringResource(R.string.note_add)) } }
            item { Box(Modifier.padding(32.dp)) }
        }

        val places = s.file.places.filter { !it.deleted }
        val placeName = { id: String? -> id?.let { index.places[it]?.name }.orEmpty() }
        if (addingEvent || editingEvent != null) {
            val e = editingEvent
            EventDialog(
                event = e, places = places, placeName = placeName, labels = labels, showsGrave = labels.showsGrave(person),
                onSave = { type, custom, date, place, description -> vm.saveEvent(e, person.id, type, custom, date, place, description) },
                onDelete = e?.let { { vm.deleteRecord(it) } },
                onDismiss = { addingEvent = false; editingEvent = null },
            )
        }
        if (addingNote || editingNote != null) {
            val n = editingNote
            NoteDialog(n, labels, onSave = { text, date -> vm.saveNote(n, text, date) }, onDelete = n?.let { { vm.deleteRecord(it) } }, onDismiss = { addingNote = false; editingNote = null })
        }
        editingFamily?.let { f ->
            val marriage = index.events(f.id).firstOrNull { it.type == EventType.MARRIAGE }
            FamilyDialog(
                f.type, marriage, places, placeName, labels,
                onSave = { type, date, place -> vm.saveFamily(f, type, marriage, date, place) },
                onDismiss = { editingFamily = null },
            )
        }
        if (choosingFamily) {
            ChooseFamilyDialog(
                index.familiesAsPartner(person.id), person.id, index, labels,
                onChoose = { f -> choosingFamily = false; onEdit(EditPersonRoute(vm.treeId, relation = EditPersonRoute.CHILD, relativeId = person.id, familyId = f.id)) },
                onDismiss = { choosingFamily = false },
            )
        }
        if (addingSibling) {
            SiblingKindDialog(
                labels,
                onChoose = { side, sex ->
                    addingSibling = false
                    if (side == null || otherFamilies(side).isEmpty()) addSibling(side, sex) else halfSibling = side to sex
                },
                onDismiss = { addingSibling = false },
            )
        }
        halfSibling?.let { (side, sex) ->
            val parent = index.parentOn(person.id, side)
            if (parent != null) ChooseFamilyDialog(
                otherFamilies(side), parent.id, index, labels,
                onChoose = { f -> halfSibling = null; addSibling(side, sex, f.id) },
                onDismiss = { halfSibling = null },
                newFamily = stringResource(if (side == ParentSide.FATHER) R.string.family_new_mother else R.string.family_new_father),
                onNew = { halfSibling = null; addSibling(side, sex) },
            )
        }
        if (addingKum) {
            KumKindDialog(person, couples, index, labels, onChoose = { addingKum = false; kumTarget = it }, onDismiss = { addingKum = false })
        }
        kumTarget?.let { t ->
            KumWhoDialog(
                onNew = {
                    kumTarget = null
                    onEdit(
                        if (t.role == AssociationRole.GODPARENT) EditPersonRoute(vm.treeId, relation = EditPersonRoute.GODPARENT, relativeId = person.id)
                        else EditPersonRoute(vm.treeId, relation = EditPersonRoute.WEDDING_WITNESS, relativeId = person.id, familyId = t.ownerId),
                    )
                },
                onFromTree = { kumTarget = null; pickingKum = t },
                onDismiss = { kumTarget = null },
            )
        }
        pickingKum?.let { t ->
            // Not the godchild or the couple themselves, and not someone who is already their kum.
            val couple = index.families[t.ownerId]
            val exclude = setOf(t.ownerId) + listOfNotNull(couple?.partner1Id, couple?.partner2Id) +
                index.associations(t.ownerId).filter { it.role == t.role }.map { it.associateId }
            PickPersonDialog(
                stringResource(R.string.kum_pick), index, labels,
                onPick = { vm.addKum(t.ownerId, it, t.role); pickingKum = null },
                onDismiss = { pickingKum = null },
                exclude = exclude,
            )
        }
        if (pickingConnection) {
            PickPersonDialog(
                stringResource(R.string.tree_connection_pick), index, labels,
                onPick = { pickingConnection = false; onShowConnection(vm.treeId, person.id, it) },
                onDismiss = { pickingConnection = false },
                exclude = setOf(person.id),
            )
        }
        removingKum?.let { (a, name) ->
            ConfirmDialog(
                text = stringResource(R.string.kum_remove_confirm, name),
                confirm = stringResource(R.string.kum_remove),
                onConfirm = { vm.deleteRecord(a) },
                onDismiss = { removingKum = null },
            )
        }
        photoMenu?.let { m ->
            AlertDialog(
                onDismissRequest = { photoMenu = null },
                text = {
                    Column {
                        PhotoThumbnail(vm.photos.file(m), 240.dp, m.caption, Modifier.align(Alignment.CenterHorizontally))
                    }
                },
                confirmButton = { TextButton(onClick = { vm.setPrimaryPhoto(m); photoMenu = null }) { Text(stringResource(R.string.photo_set_primary)) } },
                dismissButton = { TextButton(onClick = { vm.removePhoto(m); photoMenu = null }) { Text(stringResource(R.string.photo_remove)) } },
            )
        }
        if (deleting) {
            ConfirmDialog(
                text = stringResource(R.string.person_delete_confirm, labels.name(person)),
                confirm = stringResource(R.string.delete),
                onConfirm = { vm.delete(onBack) },
                onDismiss = { deleting = false },
            )
        }
    }
}

/** A note as a bullet; one with a date starts with it, so the notes read as a chronicle ("1937 – Napravio kuću"). */
@Composable
private fun NoteRow(note: Note, labels: Labels, onClick: () -> Unit) {
    val date = labels.date(note.date)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("•", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(
                buildAnnotatedString {
                    if (date.isNotEmpty()) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(date) }
                        append(" – ")
                    }
                    append(note.text)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            labels.calendarNote(note.date)?.let { CalendarNote(it) }
        }
    }
}

@Composable
private fun Header(person: Person, s: PersonUiState, labels: Labels, vm: PersonViewModel) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        s.index.primaryPhoto(person.id)?.let { PhotoThumbnail(vm.photos.file(it), 88.dp, null, Modifier.padding(end = 16.dp)) }
        Column {
            Text(labels.name(person), style = MaterialTheme.typography.headlineSmall)
            val extra = listOfNotNull(
                person.nickname?.let { "„$it“" },
                person.birthSurname?.let { stringResource(R.string.person_born_as, it) },
            ).joinToString(" · ")
            if (extra.isNotEmpty()) Text(extra, style = MaterialTheme.typography.bodyMedium)
            val birth = s.index.birth(person.id)
            val death = s.index.death(person.id)
            if (birth != null) DatedText("∗ " + labels.dateAndPlace(birth, s.index), birth.date, labels, style = MaterialTheme.typography.bodyMedium)
            if (death != null) DatedText("† " + labels.dateAndPlace(death, s.index), death.date, labels, style = MaterialTheme.typography.bodyMedium)
            if (labels.showsGrave(person)) Grave(person, s, labels)
            if (s.isHome) Text(stringResource(R.string.person_is_home), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    HorizontalDivider()
}

/** "Grave: Novo groblje, Beograd"; a tap shows it in Google Maps (SPEC §5.2). */
@Composable
private fun Grave(person: Person, s: PersonUiState, labels: Labels) {
    val place = s.index.burial(person.id)?.placeId?.let { s.index.places[it] } ?: return
    val context = LocalContext.current
    val text = labels.place(place)
    val open = stringResource(R.string.grave_show_on_map)
    Row(
        Modifier.clickable(onClickLabel = open) { openInGoogleMaps(context, place.point, text) }.testTag("graveRow"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.grave_at, text), style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.Default.Map, open, Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** A relative: [relation] above the name and the life span below; [name] replaces both (e.g. a couple). */
@Composable
private fun RelativeRow(
    person: Person,
    relation: String?,
    labels: Labels,
    s: PersonUiState,
    relationDate: GenDate? = null,
    name: String? = null,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
    ListItem(
        overlineContent = relation?.let { { DatedText(it, relationDate, labels) } },
        headlineContent = { Text(name ?: labels.name(person)) },
        supportingContent = { if (name == null) labels.lifeSpan(s.index, person.id).takeIf { it.isNotEmpty() }?.let { Text(it) } },
        trailingContent = trailing,
        modifier = Modifier.clickable(onClick = onClick),
    )
}
