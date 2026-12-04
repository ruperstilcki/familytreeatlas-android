package app.familytreeatlas.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventOwner
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.GenDate
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.ui.common.DateField
import app.familytreeatlas.ui.common.DateFieldState
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.PlaceField

/**
 * Add or edit an event of a person. A burial's place is the grave: without [showsGrave] it is not
 * shown, and saving keeps it (`place` is `null`).
 */
@Composable
fun EventDialog(
    event: Event?,
    places: Collection<Place>,
    placeName: (String?) -> String,
    labels: Labels,
    showsGrave: Boolean,
    onSave: (type: EventType, customType: String, date: GenDate?, place: String?, description: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(event?.type ?: EventType.RESIDENCE) }
    var custom by remember { mutableStateOf(event?.customType.orEmpty()) }
    val date = remember { DateFieldState(event?.date, labels) }
    var place by remember { mutableStateOf(placeName(event?.placeId)) }
    var description by remember { mutableStateOf(event?.description.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (event == null) R.string.event_add else R.string.event_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.event_type), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EventType.entries.filter { it.owner != EventOwner.FAMILY }.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(labels.eventType(t)) })
                    }
                }
                if (type == EventType.CUSTOM) {
                    OutlinedTextField(custom, { custom = it }, label = { Text(stringResource(R.string.event_custom_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                DateField(stringResource(R.string.date), date)
                if (type != EventType.BURIAL || showsGrave) PlaceField(place, { place = it }, places, labels)
                OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.event_description)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = type != EventType.CUSTOM || custom.isNotBlank(),
                onClick = { onSave(type, custom, date.date, place.takeIf { type != EventType.BURIAL || showsGrave }, description); onDismiss() },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text(stringResource(R.string.delete)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Type of a partnership and its marriage date and place. */
@Composable
fun FamilyDialog(
    type: FamilyType,
    marriage: Event?,
    places: Collection<Place>,
    placeName: (String?) -> String,
    labels: Labels,
    onSave: (type: FamilyType, date: GenDate?, place: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var t by remember { mutableStateOf(type) }
    val date = remember { DateFieldState(marriage?.date, labels) }
    var place by remember { mutableStateOf(placeName(marriage?.placeId)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.family_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FamilyType.entries.forEach { ft ->
                        FilterChip(selected = t == ft, onClick = { t = ft }, label = { Text(labels.familyType(ft)) })
                    }
                }
                Text(stringResource(R.string.family_marriage), style = MaterialTheme.typography.titleSmall)
                DateField(stringResource(R.string.date), date)
                PlaceField(place, { place = it }, places, labels)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(t, date.date, place); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Add or edit a note. The date is optional: with one, the note is something that happened then
 * ("1937", "oko 1937", "12.5.1941" – "Napravio kuću").
 */
@Composable
fun NoteDialog(note: Note?, labels: Labels, onSave: (text: String, date: GenDate?) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(note?.text.orEmpty()) }
    val date = remember { DateFieldState(note?.date, labels) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (note == null) R.string.note_add else R.string.note_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(stringResource(R.string.note_date), date, Modifier.testTag("noteDate"))
                OutlinedTextField(
                    text, { text = it },
                    label = { Text(stringResource(R.string.note_hint)) },
                    placeholder = { Text(stringResource(R.string.note_placeholder)) },
                    minLines = 4, modifier = Modifier.fillMaxWidth().testTag("noteText"),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text, date.date); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text(stringResource(R.string.delete)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
