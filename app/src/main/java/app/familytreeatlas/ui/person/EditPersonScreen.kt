package app.familytreeatlas.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.familytreeatlas.R
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.core.model.withRecords
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.ui.EditPersonRoute
import app.familytreeatlas.ui.appViewModel
import app.familytreeatlas.ui.common.DateField
import app.familytreeatlas.ui.common.PlaceField
import app.familytreeatlas.ui.common.rememberLabels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class EditPersonViewModel(private val repo: TreeRepository, val route: EditPersonRoute) : ViewModel() {
    var given by mutableStateOf("")
    var surname by mutableStateOf("")
    var birthSurname by mutableStateOf("")
    var nickname by mutableStateOf("")
    var sex by mutableStateOf(Sex.U)
    var living by mutableStateOf<Boolean?>(null)
    var birthDate by mutableStateOf("")
    var birthJulian by mutableStateOf(false)
    var birthPlace by mutableStateOf("")
    var deathDate by mutableStateOf("")
    var deathJulian by mutableStateOf(false)
    var deathPlace by mutableStateOf("")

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
                nickname = p.nickname.orEmpty(); sex = p.sex; living = p.living
                index.birth(p.id)?.takeIf { it.type == EventType.BIRTH }?.let { e ->
                    birthDate = e.date.inputText(); birthJulian = e.date?.calendar == DateCalendar.JULIAN
                    birthPlace = e.placeId?.let { index.places[it]?.name }.orEmpty()
                }
                index.death(p.id)?.takeIf { it.type == EventType.DEATH }?.let { e ->
                    deathDate = e.date.inputText(); deathJulian = e.date?.calendar == DateCalendar.JULIAN
                    deathPlace = e.placeId?.let { index.places[it]?.name }.orEmpty()
                }
            } else if (route.relation != null) {
                // A new child or parent usually shares the surname.
                val relative = index.person(route.relativeId)
                if (route.relation != EditPersonRoute.SPOUSE) surname = relative?.surname.orEmpty()
                if (route.relation == EditPersonRoute.SPOUSE) sex = when (relative?.sex) { Sex.M -> Sex.F; Sex.F -> Sex.M; else -> Sex.U }
            }
        }
    }

    fun relativeName(): Person? = file.value?.let { TreeIndex(it).person(route.relativeId) }

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        runCatching {
            val f = repo.current(route.treeId) ?: return@launch
            val editor = repo.editor(route.treeId) ?: return@launch
            val index = TreeIndex(f)
            val existing = route.personId?.let { index.person(it) }
            val records = mutableListOf<Record>()
            val person: Person
            if (existing != null) {
                person = existing.copy(
                    givenNames = given.trim().ifEmpty { null }, surname = surname.trim().ifEmpty { null },
                    birthSurname = birthSurname.trim().ifEmpty { null }, nickname = nickname.trim().ifEmpty { null },
                    sex = sex, living = living,
                )
                if (person != existing) records += editor.touch(person)
            } else {
                person = editor.person(given, surname, sex, birthSurname, nickname).copy(living = living)
                records += when (route.relation) {
                    EditPersonRoute.PARENT -> editor.addParent(route.relativeId!!, person)
                    EditPersonRoute.SPOUSE -> editor.addSpouse(route.relativeId!!, person)
                    EditPersonRoute.CHILD -> editor.addChild(route.relativeId!!, person, route.familyId)
                    else -> listOf(person)
                }
            }
            // A place created for birth must be found again for death in the same save.
            var working = f.withRecords(records)
            records += upsertEvent(index.events(person.id).firstOrNull { it.type == EventType.BIRTH && !it.isAlternative }, person.id, EventType.BIRTH, birthDate, birthJulian, birthPlace, working, editor)
            working = f.withRecords(records)
            records += upsertEvent(index.events(person.id).firstOrNull { it.type == EventType.DEATH && !it.isAlternative }, person.id, EventType.DEATH, deathDate, deathJulian, deathPlace, working, editor)

            repo.save(route.treeId, records)
            if (f.tree.homePersonId == null) repo.setHomePerson(route.treeId, person.id)
        }.onSuccess { onDone() }.onFailure { error.value = it.message }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPersonScreen(onDone: () -> Unit) {
    val vm = appViewModel { c, handle -> EditPersonViewModel(c.repository, handle.toRoute<EditPersonRoute>()) }
    val file by vm.file.collectAsState()
    val error by vm.error.collectAsState()
    val labels = rememberLabels()
    val relative = file?.let { vm.relativeName() }
    val title = when (vm.route.relation) {
        EditPersonRoute.PARENT -> stringResource(R.string.person_new_parent, labels.name(relative))
        EditPersonRoute.SPOUSE -> stringResource(R.string.person_new_spouse, labels.name(relative))
        EditPersonRoute.CHILD -> stringResource(R.string.person_new_child, labels.name(relative))
        else -> stringResource(if (vm.route.personId == null) R.string.person_new else R.string.person_edit)
    }
    val places = file?.places?.filter { !it.deleted }.orEmpty()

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
            DateField(stringResource(R.string.date), vm.birthDate, { vm.birthDate = it }, vm.birthJulian, { vm.birthJulian = it }, labels, Modifier.testTag("birthDate"))
            PlaceField(vm.birthPlace, { vm.birthPlace = it }, places, labels)

            Text(stringResource(R.string.person_death), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            DateField(stringResource(R.string.date), vm.deathDate, { vm.deathDate = it }, vm.deathJulian, { vm.deathJulian = it }, labels)
            PlaceField(vm.deathPlace, { vm.deathPlace = it }, places, labels)

            Text(stringResource(R.string.person_living_status), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            val livingChoices = listOf(null to R.string.living_auto, true to R.string.living_yes, false to R.string.living_no)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                livingChoices.forEachIndexed { i, (value, label) ->
                    SegmentedButton(vm.living == value, { vm.living = value }, SegmentedButtonDefaults.itemShape(i, livingChoices.size), label = { Text(stringResource(label), maxLines = 1) })
                }
            }

            error?.let { Text(stringResource(R.string.error_generic, it), color = MaterialTheme.colorScheme.error) }
            Button(onClick = { vm.save(onDone) }, enabled = file != null, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("save")) {
                Text(stringResource(R.string.save))
            }
        }
    }
}
