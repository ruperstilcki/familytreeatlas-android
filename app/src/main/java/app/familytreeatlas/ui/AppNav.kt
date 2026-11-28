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
import app.familytreeatlas.ui.person.EditPersonScreen
import app.familytreeatlas.ui.person.PersonScreen
import app.familytreeatlas.ui.search.SearchScreen
import app.familytreeatlas.ui.settings.SettingsScreen
import app.familytreeatlas.ui.tree.TreeScreen
import app.familytreeatlas.ui.trees.TreesScreen
import kotlinx.serialization.Serializable

@Serializable
object TreesRoute

/** The tree chart; [focusId] centres it on a person instead of the home person. */
@Serializable
data class TreeRoute(val treeId: String, val focusId: String? = null)

@Serializable
data class PersonRoute(val treeId: String, val personId: String)

/**
 * Person form. Without [personId] it creates a person; with [relation] (`parent`, `spouse`,
 * `child`) the new person is attached to [relativeId] (and, for a child, to [familyId]).
 */
@Serializable
data class EditPersonRoute(
    val treeId: String,
    val personId: String? = null,
    val relation: String? = null,
    val relativeId: String? = null,
    val familyId: String? = null,
) {
    companion object {
        const val PARENT = "parent"
        const val SPOUSE = "spouse"
        const val CHILD = "child"
    }
}

@Serializable
data class SearchRoute(val treeId: String)

@Serializable
object SettingsRoute

/** A ViewModel built from the app's container and the screen's saved state (route arguments). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer, SavedStateHandle) -> VM): VM =
    viewModel { create((this[APPLICATION_KEY] as FamilyTreeAtlasApp).container, createSavedStateHandle()) }

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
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
    }
}
