package app.familytreeatlas.ui.person

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.familytreeatlas.R
import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.Family
import app.familytreeatlas.core.model.ParentSide
import app.familytreeatlas.core.model.Person
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.model.SiblingKind
import app.familytreeatlas.core.model.TreeIndex
import app.familytreeatlas.ui.common.Labels

/** Whose kum is being added: [ownerId] is the person, or the couple's family for a wedding witness. */
data class KumTarget(val ownerId: String, val role: AssociationRole)

/** A dialog with one tappable row per option. */
@Composable
private fun ChoiceDialog(title: String, options: List<Pair<String, () -> Unit>>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (text, onClick) -> ListItem(headlineContent = { Text(text) }, modifier = Modifier.clickable(onClick = onClick)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Brother or sister, or a half-sibling on the father's or the mother's side ([side] is null for a full sibling). */
@Composable
fun SiblingKindDialog(labels: Labels, onChoose: (side: ParentSide?, sex: Sex) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        for ((kind, side) in listOf(SiblingKind.FULL to null, SiblingKind.HALF_FATHER to ParentSide.FATHER, SiblingKind.HALF_MOTHER to ParentSide.MOTHER)) {
            for (sex in listOf(Sex.M, Sex.F)) add(labels.sibling(kind, sex) to { onChoose(side, sex) })
        }
    }
    ChoiceDialog(stringResource(R.string.sibling_choose), options, onDismiss)
}

/** Kršteni kum of [person], or venčani kum of one of their [couples]. */
@Composable
fun KumKindDialog(person: Person, couples: List<Family>, index: TreeIndex, labels: Labels, onChoose: (KumTarget) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        add(stringResource(R.string.kum_baptism, labels.name(person)) to { onChoose(KumTarget(person.id, AssociationRole.GODPARENT)) })
        for (f in couples) {
            val couple = coupleName(f, index, labels)
            add(stringResource(R.string.kum_wedding, couple) to { onChoose(KumTarget(f.id, AssociationRole.WEDDING_WITNESS)) })
        }
    }
    ChoiceDialog(stringResource(R.string.kum_choose_kind), options, onDismiss)
}

/** A new person as kum, or someone already in the tree. */
@Composable
fun KumWhoDialog(onNew: () -> Unit, onFromTree: () -> Unit, onDismiss: () -> Unit) {
    ChoiceDialog(
        stringResource(R.string.kum_choose_person),
        listOf(stringResource(R.string.kum_new_person) to onNew, stringResource(R.string.kum_from_tree) to onFromTree),
        onDismiss,
    )
}

/** "Ana and Pera", or one name when the couple has one known partner. */
@Composable
fun coupleName(f: Family, index: TreeIndex, labels: Labels): String {
    val partners = listOfNotNull(index.person(f.partner1Id), index.person(f.partner2Id))
    return if (partners.size == 2) stringResource(R.string.couple_names, labels.name(partners[0]), labels.name(partners[1]))
    else labels.name(partners.firstOrNull())
}
