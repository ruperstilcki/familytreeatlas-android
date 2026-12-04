package app.familytreeatlas.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.familytreeatlas.R
import app.familytreeatlas.core.geo.LatLng
import app.familytreeatlas.core.geo.formatCoordinates
import app.familytreeatlas.core.geo.parseCoordinates
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.ParentSide
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.isLiving
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.ui.EditPersonRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.DateField
import app.familytreeatlas.ui.common.DateFieldState
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.PlaceField
import app.familytreeatlas.ui.common.openInGoogleMaps
import app.familytreeatlas.ui.common.point
import app.familytreeatlas.ui.common.rememberLabels
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class EditPersonViewModel(private val repo: TreeRepository, val route: EditPersonRoute, private val labels: Labels) : ViewModel() {
    var given by mutableStateOf("")
    var surname by mutableStateOf("")
    var birthSurname by mutableStateOf("")
    var nickname by mutableStateOf("")
    var sex by mutableStateOf(Sex.U)
    var birthDate by mutableStateOf(DateFieldState(null, labels))
    var birthPlace by mutableStateOf("")

    /** "Deceased" as shown: at first what the tree says (SPEC §5.2), then the user's choice. */
    var deceased by mutableStateOf(false)
        private set

    /** Whether the user changed [deceased]. If not, a person shown as living is left to the automatic rule. */
    private var deceasedChosen = false
    var deathDate by mutableStateOf(DateFieldState(null, labels))

    /**
     * The grave (shown when grave locations are on in the settings): cemetery and coordinates.
     * Unchecking [grave] hides a stored grave; it comes back when checked again (SPEC §5.2).
     */
    var grave by mutableStateOf(false)
    var cemetery by mutableStateOf("")
    var graveCoordinates by mutableStateOf("")
    private var initialPoint: LatLng? = null
    private var initialCoordinates = ""

    val file = MutableStateFlow<TreeFile?>(null)
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            val f = repo.current(route.treeId) ?: return@launch
            file.value = f
            val index = TreeIndex(f)
            val p = route.personId?.let { index.person(it) }
            if (p != null) {
                given = p.givenNames.orEmpty(); surname = p.surname.orEmpty(); birthSurname = p.birthSurname.orEmpty()
                nickname = p.nickname.orEmpty(); sex = p.sex
                deceased = !isLiving(p, index.events(p.id), currentYear())
                index.formEvent(p.id, EventType.BIRTH)?.let { e ->
                    birthDate = DateFieldState(e.date, labels)
                    birthPlace = e.placeId?.let { index.places[it]?.name }.orEmpty()
                }
                index.formEvent(p.id, EventType.DEATH)?.let { e -> deathDate = DateFieldState(e.date, labels) }
                index.formEvent(p.id, EventType.BURIAL)?.placeId?.let { index.places[it] }?.let { place ->
                    grave = !p.graveHidden
                    cemetery = place.name
                    initialPoint = place.point
                    initialCoordinates = place.point?.let(::formatCoordinates).orEmpty()
                    graveCoordinates = initialCoordinates
                }
            } else if (route.relation != null) {
                // A new child, parent, brother or sister usually shares the surname; a half-sibling
                // on the mother's side has the other father's, and a kum is from another family.
                val relative = index.person(route.relativeId)
                val sameSurname = when (route.relation) {
                    EditPersonRoute.SPOUSE, EditPersonRoute.GODPARENT, EditPersonRoute.WEDDING_WITNESS -> false
                    EditPersonRoute.HALF_SIBLING -> route.side != EditPersonRoute.MOTHER
                    else -> true
                }
                if (sameSurname) surname = relative?.surname.orEmpty()
                if (route.relation == EditPersonRoute.SPOUSE) sex = when (relative?.sex) { Sex.M -> Sex.F; Sex.F -> Sex.M; else -> Sex.U }
                route.sex?.let { s -> Sex.entries.firstOrNull { it.name == s } }?.let { sex = it }
            }
        }
    }

    fun relativeName(): Person? = file.value?.let { TreeIndex(it).person(route.relativeId) }

    fun choose(deceased: Boolean) {
        this.deceased = deceased
        deceasedChosen = true
    }

    /** The grave's coordinates: as stored while the field is unchanged, else read from the field. */
    val gravePoint: LatLng?
        get() = if (graveCoordinates.trim() == initialCoordinates) initialPoint else parseCoordinates(graveCoordinates)

    /** Why the grave cannot be saved, as a string resource, or `null`. */
    fun graveProblem(graveLocations: Boolean): Int? = when {
        !graveLocations || !deceased || !grave -> null
        graveCoordinates.isNotBlank() && gravePoint == null ->
            if (SHORT_LINK.containsMatchIn(graveCoordinates)) R.string.grave_short_link else R.string.grave_coordinates_invalid
        gravePoint != null && cemetery.isBlank() -> R.string.grave_cemetery_missing
        else -> null
    }

    /** Saves the form; [graveLocations] says whether the grave was on it. */
    fun save(graveLocations: Boolean, onDone: () -> Unit) = viewModelScope.launch {
        if (graveProblem(graveLocations) != null) return@launch
        runCatching {
            val f = repo.current(route.treeId) ?: return@launch
            val editor = repo.editor(route.treeId) ?: return@launch
            val index = TreeIndex(f)
            val existing = route.personId?.let { index.person(it) }
            var draft = existing?.copy(
                givenNames = given.trim().ifEmpty { null }, surname = surname.trim().ifEmpty { null },
                birthSurname = birthSurname.trim().ifEmpty { null }, nickname = nickname.trim().ifEmpty { null },
                sex = sex,
            ) ?: editor.person(given, surname, sex, birthSurname, nickname)
            val id = draft.id

            // Events first: whether the person counts as living depends on them.
            val events = mutableListOf<Record>()
            events += upsertEvent(index.formEvent(id, EventType.BIRTH), id, EventType.BIRTH, birthDate.date, birthPlace, f, editor)
            if (deceased) {
                events += setDeathDate(index.formEvent(id, EventType.DEATH), id, deathDate.date, editor)
                if (graveLocations) {
                    val burial = index.formEvent(id, EventType.BURIAL)
                    // Unchecked, a stored grave is only hidden: nothing is deleted.
                    if (grave) events += upsertGrave(burial, id, cemetery, gravePoint, f.withRecords(events), editor)
                    draft = draft.copy(graveHidden = !grave && burial?.placeId != null)
                }
            }
            // Marked as living, the person keeps death and burial; they are not shown until "deceased" is
            // checked again. The user's choice is kept; "deceased" left as the tree said stays true too.
            val wanted = when {
                deceasedChosen -> deceased
                deceased -> true
                else -> null
            }
            val (living, death) = livingStatus(draft, wanted, events, f, editor, currentYear())
            events += death
            val person = draft.copy(living = living)

            val records = mutableListOf<Record>()
            if (existing != null) {
                if (person != existing) records += editor.touch(person)
            } else {
                records += when (route.relation) {
                    EditPersonRoute.PARENT -> editor.addParent(route.relativeId!!, person)
                    EditPersonRoute.SPOUSE -> editor.addSpouse(route.relativeId!!, person)
                    EditPersonRoute.CHILD -> editor.addChild(route.relativeId!!, person, route.familyId)
                    EditPersonRoute.SIBLING -> editor.addSibling(route.relativeId!!, person)
                    EditPersonRoute.HALF_SIBLING -> editor.addHalfSibling(
                        route.relativeId!!, person,
                        if (route.side == EditPersonRoute.MOTHER) ParentSide.MOTHER else ParentSide.FATHER,
                        route.familyId,
                    )
                    EditPersonRoute.GODPARENT -> editor.addAssociation(route.relativeId!!, person, AssociationRole.GODPARENT)
                    EditPersonRoute.WEDDING_WITNESS -> editor.addAssociation(route.familyId!!, person, AssociationRole.WEDDING_WITNESS)
                    else -> listOf(person)
                }
            }
            records += events
            repo.save(route.treeId, records)
            if (f.tree.homePersonId == null) repo.setHomePerson(route.treeId, person.id)
        }.onSuccess { onDone() }.onFailure { error.value = it.message }
    }

    private companion object {
        /** Google Maps short links hold no coordinates. */
        val SHORT_LINK = Regex("""(maps\.app\.goo\.gl|goo\.gl/maps)/""", RegexOption.IGNORE_CASE)

        fun currentYear() = Calendar.getInstance().get(Calendar.YEAR)

        /** The event of [type] the form edits: the main one, not an alternative kept by a merge. */
        fun TreeIndex.formEvent(personId: String, type: EventType): Event? =
            events(personId).firstOrNull { it.type == type && !it.isAlternative }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPersonScreen(onDone: () -> Unit) {
    val labels = rememberLabels()
    val vm = appViewModel { c, handle -> EditPersonViewModel(c.repository, handle.toRoute<EditPersonRoute>(), labels) }
    val file by vm.file.collectAsState()
    val error by vm.error.collectAsState()
    val relative = file?.let { vm.relativeName() }
    val title = when (vm.route.relation) {
        EditPersonRoute.PARENT -> stringResource(R.string.person_new_parent, labels.name(relative))
        EditPersonRoute.SPOUSE -> stringResource(R.string.person_new_spouse, labels.name(relative))
        EditPersonRoute.CHILD -> stringResource(R.string.person_new_child, labels.name(relative))
        EditPersonRoute.SIBLING, EditPersonRoute.HALF_SIBLING -> stringResource(R.string.person_new_sibling, labels.name(relative))
        EditPersonRoute.GODPARENT -> stringResource(R.string.person_new_godparent, labels.name(relative))
        EditPersonRoute.WEDDING_WITNESS -> stringResource(R.string.person_new_wedding_witness, labels.name(relative))
        else -> stringResource(if (vm.route.personId == null) R.string.person_new else R.string.person_edit)
    }
    val places = file?.places?.filter { !it.deleted }.orEmpty()
    val graveLocations = labels.graves
    val graveProblem = vm.graveProblem(graveLocations)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            OutlinedTextField(vm.given, { vm.given = it }, label = { Text(stringResource(R.string.person_given_names)) }, singleLine = true, keyboardOptions = words, modifier = Modifier.fillMaxWidth().testTag("given"))
            OutlinedTextField(vm.surname, { vm.surname = it }, label = { Text(stringResource(R.string.person_surname)) }, singleLine = true, keyboardOptions = words, modifier = Modifier.fillMaxWidth().testTag("surname"))
            OutlinedTextField(vm.birthSurname, { vm.birthSurname = it }, label = { Text(stringResource(R.string.person_birth_surname)) }, singleLine = true, keyboardOptions = words, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(vm.nickname, { vm.nickname = it }, label = { Text(stringResource(R.string.person_nickname)) }, singleLine = true, keyboardOptions = words, modifier = Modifier.fillMaxWidth())

            Text(stringResource(R.string.person_sex), style = MaterialTheme.typography.labelLarge)
            val sexes = listOf(Sex.M, Sex.F, Sex.X, Sex.U)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                sexes.forEachIndexed { i, s ->
                    SegmentedButton(vm.sex == s, { vm.sex = s }, SegmentedButtonDefaults.itemShape(i, sexes.size), label = { Text(labels.sex(s), maxLines = 1) })
                }
            }

            Text(stringResource(R.string.person_birth), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            DateField(stringResource(R.string.date), vm.birthDate, Modifier.testTag("birthDate"))
            PlaceField(vm.birthPlace, { vm.birthPlace = it }, places, labels)

            CheckboxRow(stringResource(R.string.person_deceased), vm.deceased, vm::choose, Modifier.padding(top = 8.dp).testTag("deceased"))
            if (vm.deceased) {
                DateField(stringResource(R.string.person_death_date), vm.deathDate, Modifier.testTag("deathDate"))
                if (graveLocations) GraveFields(vm, places, labels)
            }

            error?.let { Text(stringResource(R.string.error_generic, it), color = MaterialTheme.colorScheme.error) }
            Button(onClick = { vm.save(graveLocations, onDone) }, enabled = file != null && graveProblem == null, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("save")) {
                Text(stringResource(R.string.save))
            }
        }
    }
}

/** A checkbox with its label; the whole row toggles it. */
@Composable
private fun CheckboxRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Grave location (SPEC §5.2): the cemetery, and the grave's coordinates copied from Google Maps. */
@Composable
private fun GraveFields(vm: EditPersonViewModel, places: Collection<Place>, labels: Labels) {
    val context = LocalContext.current
    CheckboxRow(stringResource(R.string.grave_location), vm.grave, { vm.grave = it }, Modifier.testTag("grave"))
    if (!vm.grave) return
    val point = vm.gravePoint
    val problem = vm.graveProblem(graveLocations = true)
    PlaceField(
        vm.cemetery, { vm.cemetery = it }, places, labels, Modifier.testTag("cemetery"),
        label = stringResource(R.string.grave_cemetery),
        error = problem?.takeIf { it == R.string.grave_cemetery_missing }?.let { stringResource(it) },
    )
    val fieldProblem = problem?.takeIf { it != R.string.grave_cemetery_missing }
    OutlinedTextField(
        value = vm.graveCoordinates,
        onValueChange = { vm.graveCoordinates = it },
        label = { Text(stringResource(R.string.grave_coordinates)) },
        placeholder = { Text("44.8125, 20.4612") },
        singleLine = true,
        isError = fieldProblem != null,
        supportingText = {
            val text = point?.let(::formatCoordinates)
            Text(
                when {
                    fieldProblem != null -> stringResource(fieldProblem)
                    // A pasted link or degrees-minutes-seconds: show what was read from it.
                    text != null && text != vm.graveCoordinates.trim() -> stringResource(R.string.date_understood, text)
                    else -> stringResource(R.string.grave_coordinates_hint)
                },
            )
        },
        modifier = Modifier.fillMaxWidth().testTag("graveCoordinates"),
    )
    OutlinedButton(
        onClick = { if (!openInGoogleMaps(context, point, vm.cemetery)) vm.error.value = context.getString(R.string.maps_missing) },
        enabled = point != null || vm.cemetery.isNotBlank(),
    ) {
        Icon(Icons.Default.Map, null)
        Text(stringResource(if (point != null) R.string.grave_show_on_map else R.string.grave_find_on_map), Modifier.padding(start = 8.dp))
    }
}

