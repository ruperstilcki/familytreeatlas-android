package app.familytreeatlas.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.familytreeatlas.AppContainer
import app.familytreeatlas.FamilyTreeAtlasApp
import app.familytreeatlas.ui.merge.IncomingScreen
import app.familytreeatlas.ui.merge.MergeScreen
import app.familytreeatlas.ui.person.EditPersonScreen
import app.familytreeatlas.ui.person.PersonScreen
import app.familytreeatlas.ui.search.SearchScreen
import app.familytreeatlas.ui.settings.SettingsScreen
import app.familytreeatlas.ui.tree.TreeScreen
import app.familytreeatlas.ui.trees.TreesScreen
import kotlinx.serialization.Serializable

@Serializable
object TreesRoute

/**
 * The tree chart; [focusId] centres it on a person instead of the home person. With
 * [connectWith] it opens the connection between [focusId] and that person (SPEC §6).
 */
@Serializable
data class TreeRoute(val treeId: String, val focusId: String? = null, val connectWith: String? = null)

@Serializable
data class PersonRoute(val treeId: String, val personId: String)

/**
 * Person form. Without [personId] it creates a person; with [relation] the new person is
 * attached to [relativeId]:
 * - [PARENT], [SPOUSE], [CHILD] (in [familyId], when given), [SIBLING];
 * - [HALF_SIBLING] on [side] ([FATHER] or [MOTHER]), in [familyId] of that parent or a new family;
 * - [GODPARENT] of [relativeId], [WEDDING_WITNESS] of the couple [familyId].
 *
 * [sex] (`M`, `F`) is chosen in advance, e.g. for "sister".
 */
@Serializable
data class EditPersonRoute(
    val treeId: String,
    val personId: String? = null,
    val relation: String? = null,
    val relativeId: String? = null,
    val familyId: String? = null,
    val sex: String? = null,
    val side: String? = null,
) {
    companion object {
        const val PARENT = "parent"
        const val SPOUSE = "spouse"
        const val CHILD = "child"
        const val SIBLING = "sibling"
        const val HALF_SIBLING = "halfSibling"
        const val GODPARENT = "godparent"
        const val WEDDING_WITNESS = "weddingWitness"

        const val FATHER = "father"
        const val MOTHER = "mother"
    }
}

@Serializable
data class SearchRoute(val treeId: String)

@Serializable
object SettingsRoute

/** A received or picked file; with [treeId] it is merged into that tree right away. */
@Serializable
data class IncomingRoute(val uri: String, val treeId: String? = null)

/** Merging a received tree (waiting in the container under [key]) into [treeId]. */
@Serializable
data class MergeRoute(val treeId: String, val key: String)

/** A ViewModel built from the app's container and the screen's saved state (route arguments). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer, SavedStateHandle) -> VM): VM =
    viewModel { create((this[APPLICATION_KEY] as FamilyTreeAtlasApp).container, createSavedStateHandle()) }

@Composable
fun AppNavHost(incoming: android.net.Uri? = null, onIncomingHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    // A tree file opened from another app (Viber, WhatsApp, mail…): SPEC §10.
    androidx.compose.runtime.LaunchedEffect(incoming) {
        if (incoming != null) {
            nav.navigate(IncomingRoute(incoming.toString()))
            onIncomingHandled()
        }
    }
    NavHost(nav, startDestination = TreesRoute) {
        composable<TreesRoute> {
            TreesScreen(
                onOpen = { nav.navigate(TreeRoute(it)) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<TreeRoute> {
            TreeScreen(
                onBack = { nav.popBackStack() },
                onPerson = { treeId, personId -> nav.navigate(PersonRoute(treeId, personId)) },
                onEdit = { nav.navigate(it) },
                onSearch = { nav.navigate(SearchRoute(it)) },
                onMergeFile = { treeId, uri -> nav.navigate(IncomingRoute(uri.toString(), treeId)) },
            )
        }
        composable<PersonRoute> {
            PersonScreen(
                onBack = { nav.popBackStack() },
                onPerson = { treeId, personId -> nav.navigate(PersonRoute(treeId, personId)) },
                onEdit = { nav.navigate(it) },
                onShowInTree = { treeId, personId ->
                    nav.navigate(TreeRoute(treeId, personId)) { popUpTo<TreeRoute> { inclusive = true } }
                },
                onShowConnection = { treeId, personId, otherId ->
                    nav.navigate(TreeRoute(treeId, personId, connectWith = otherId)) { popUpTo<TreeRoute> { inclusive = true } }
                },
            )
        }
        composable<EditPersonRoute> { EditPersonScreen(onDone = { nav.popBackStack() }) }
        composable<SearchRoute> {
            SearchScreen(
                onBack = { nav.popBackStack() },
                onPerson = { treeId, personId -> nav.navigate(PersonRoute(treeId, personId)) },
            )
        }
        composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable<IncomingRoute> {
            IncomingScreen(
                onBack = { nav.popBackStack() },
                onOpenTree = { nav.navigate(TreeRoute(it)) { popUpTo<IncomingRoute> { inclusive = true } } },
                onMerge = { treeId, key -> nav.navigate(MergeRoute(treeId, key)) { popUpTo<IncomingRoute> { inclusive = true } } },
            )
        }
        composable<MergeRoute> {
            MergeScreen(
                onBack = { nav.popBackStack() },
                onOpenTree = { treeId ->
                    nav.navigate(TreeRoute(treeId)) {
                        popUpTo<MergeRoute> { inclusive = true }
                        popUpTo<TreeRoute> { inclusive = true }
                    }
                },
            )
        }
    }
}
