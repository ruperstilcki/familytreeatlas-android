package app.familytreeatlas

import android.app.Application
import android.content.Context
import app.familytreeatlas.data.AtlasDatabase
import app.familytreeatlas.data.PhotoStorage
import app.familytreeatlas.data.Settings
import app.familytreeatlas.data.TreeRepository
import app.familytreeatlas.io.TreeExporter
import app.familytreeatlas.io.TreeImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class FamilyTreeAtlasApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** The app's long-lived objects, created once (manual dependency injection). */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = Settings(context)
    val database = AtlasDatabase.create(context)
    val repository = TreeRepository(database.treeDao(), settings, scope, java.io.File(context.filesDir, "backups"))
    val photos = PhotoStorage(context)
    val importer = TreeImporter(context, repository, photos, settings)
    val exporter = TreeExporter(context, photos, settings)

    /** Trees read from a received file, waiting for the merge screen (by a one-time key). */
    val pendingTrees = java.util.concurrent.ConcurrentHashMap<String, app.familytreeatlas.core.model.TreeFile>()
}
