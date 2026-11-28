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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.familytreeatlas.R
import app.familytreeatlas.core.model.DateCalendar
import app.familytreeatlas.core.model.Event
import app.familytreeatlas.core.model.EventOwner
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.FamilyType
import app.familytreeatlas.core.model.Note
import app.familytreeatlas.core.model.Place
import app.familytreeatlas.ui.common.DateField
import app.familytreeatlas.ui.common.Labels
import app.familytreeatlas.ui.common.PlaceField

/** Add or edit an event of a person. */
@Composable
fun EventDialog(
    event: Event?,
    places: Collection<Place>,
    placeName: (String?) -> String,
    labels: Labels,
    onSave: (type: EventType, customType: String, date: String, julian: Boolean, place: String, description: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(event?.type ?: EventType.RESIDENCE) }
    var custom by remember { mutableStateOf(event?.customType.orEmpty()) }
    var date by remember { mutableStateOf(event?.date.inputText()) }
    var julian by remember { mutableStateOf(event?.date?.calendar == DateCalendar.JULIAN) }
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
                DateField(stringResource(R.string.date), date, { date = it }, julian, { julian = it }, labels)
                PlaceField(place, { place = it }, places, labels)
                OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.event_description)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = type != EventType.CUSTOM || custom.isNotBlank(),
                onClick = { onSave(type, custom, date, julian, place, description); onDismiss() },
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
    onSave: (type: FamilyType, date: String, julian: Boolean, place: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var t by remember { mutableStateOf(type) }
    var date by remember { mutableStateOf(marriage?.date.inputText()) }
    var julian by remember { mutableStateOf(marriage?.date?.calendar == DateCalendar.JULIAN) }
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
                DateField(stringResource(R.string.date), date, { date = it }, julian, { julian = it }, labels)
                PlaceField(place, { place = it }, places, labels)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(t, date, julian, place); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun NoteDialog(note: Note?, onSave: (String) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(note?.text.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (note == null) R.string.note_add else R.string.note_edit)) },
        text = {
            OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.note_hint)) }, minLines = 4, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(text); onDismiss() }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text(stringResource(R.string.delete)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
