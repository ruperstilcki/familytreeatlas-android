package app.familytreeatlas.ui.person

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Media
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.data.PhotoStorage
import app.familytreeatlas.data.TreeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PersonUiState(val file: TreeFile, val index: TreeIndex, val personId: String) {
    val person get() = index.person(personId)
    val isHome get() = file.tree.homePersonId == personId
    val canAddParent get() = TreeEditor(file, null).canAddParent(personId)
}

class PersonViewModel(
    private val repo: TreeRepository,
    val photos: PhotoStorage,
    val treeId: String,
    val personId: String,
) : ViewModel() {
    val state: StateFlow<PersonUiState?> = repo.tree(treeId)
        .map { f -> f?.let { PersonUiState(it, TreeIndex(it), personId) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val error = MutableStateFlow<String?>(null)

    /** Runs an edit against the current tree and saves what it returns. */
    private fun edit(block: suspend (TreeEditor, TreeFile) -> List<Record>) = viewModelScope.launch {
        runCatching {
            val file = repo.current(treeId) ?: return@launch
            val editor = repo.editor(treeId) ?: return@launch
            repo.save(treeId, block(editor, file))
        }.onFailure { error.value = it.message ?: it.toString() }
    }

    fun setHome() = viewModelScope.launch { repo.setHomePerson(treeId, personId) }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        val file = repo.current(treeId) ?: return@launch
        val editor = repo.editor(treeId) ?: return@launch
        repo.save(treeId, editor.deletePerson(personId))
        if (file.tree.homePersonId == personId) repo.setHomePerson(treeId, null)
        onDone()
    }

    /** Saves an event from the event dialog; a `null` [placeText] keeps the place (a hidden grave). */
    fun saveEvent(
        existing: Event?, ownerId: String, type: EventType, customType: String, date: GenDate?,
        placeText: String?, description: String,
    ) = edit { editor, file ->
        val (placeId, newPlace) = if (placeText == null) existing?.placeId to null else resolvePlace(placeText, file, editor, existing?.placeId)
        val custom = customType.trim().ifEmpty { null }?.takeIf { type == EventType.CUSTOM }
        val text = description.trim().ifEmpty { null }
        val event = if (existing == null) {
            editor.event(ownerId, type, date, placeId, text, custom)
        } else {
            editor.touch(existing.copy(type = type, customType = custom, date = date, placeId = placeId, description = text))
        }
        // A death or burial says the person died: one marked as living no longer is (SPEC §5.2).
        val person = TreeIndex(file).person(ownerId)?.takeIf { it.living == true && (type == EventType.DEATH || type == EventType.BURIAL) }
        listOfNotNull(newPlace, event, person?.let { editor.touch(it.copy(living = null)) })
    }

    fun deleteRecord(record: Record) = edit { editor, _ -> listOf(editor.deleted(record)) }

    /** Makes a person already in the tree a kum of [ownerId] (this person, or one of their couples). */
    fun addKum(ownerId: String, kumId: String, role: AssociationRole) = edit { editor, _ -> editor.linkAssociation(ownerId, kumId, role) }

    /** Saves a note from the note dialog; [date] is optional (SPEC §5.1). Clearing the text deletes the note. */
    fun saveNote(existing: Note?, text: String, date: GenDate?) = edit { editor, _ ->
        when {
            text.isBlank() && existing != null -> listOf(editor.deleted(existing))
            text.isBlank() -> emptyList()
            existing == null -> listOf(editor.note(personId, text, date))
            existing.text == text.trim() && existing.date == date -> emptyList()
            else -> listOf(editor.touch(existing.copy(text = text.trim(), date = date)))
        }
    }

    fun saveFamily(family: Family, type: FamilyType, marriage: Event?, date: GenDate?, placeText: String) =
        edit { editor, file ->
            val out = mutableListOf<Record>()
            if (family.type != type) out += editor.touch(family.copy(type = type))
            out += upsertEvent(marriage, family.id, EventType.MARRIAGE, date, placeText, file, editor)
            out
        }

    fun addPhoto(uri: Uri) = edit { editor, file ->
        val stored = photos.import(uri)
        val existing = file.media.firstOrNull { !it.deleted && it.sha256 == stored.sha256 }
        val person = TreeIndex(file).person(personId) ?: return@edit emptyList()
        val media = when {
            existing == null -> editor.media(stored.fileName, stored.mimeType, stored.sha256, stored.width, stored.height, listOf(personId))
            personId in existing.personIds -> return@edit emptyList()
            else -> editor.touch(existing.copy(personIds = existing.personIds + personId))
        }
        val out = mutableListOf<Record>(media)
        if (person.primaryPhotoId == null) out += editor.touch(person.copy(primaryPhotoId = media.id))
        out
    }

    fun setPrimaryPhoto(media: Media) = edit { editor, file ->
        val person = TreeIndex(file).person(personId) ?: return@edit emptyList()
        listOf(editor.touch(person.copy(primaryPhotoId = media.id)))
    }

    /** Untags the person; a photo nobody is tagged in any more is deleted. */
    fun removePhoto(media: Media) = edit { editor, file ->
        val out = mutableListOf<Record>()
        val left = media.personIds - personId
        out += if (left.isEmpty()) editor.deleted(media) else editor.touch(media.copy(personIds = left))
        val person = TreeIndex(file).person(personId)
        if (person?.primaryPhotoId == media.id) out += editor.touch(person.copy(primaryPhotoId = null))
        out
    }
}
