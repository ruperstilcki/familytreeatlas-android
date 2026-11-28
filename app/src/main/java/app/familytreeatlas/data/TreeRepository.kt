package app.familytreeatlas.data

import app.familytreeatlas.core.model.Contributor
import app.familytreeatlas.core.model.Record
import app.familytreeatlas.core.model.RecordJson
import app.familytreeatlas.core.model.Tree
import app.familytreeatlas.core.model.TreeEditor
import app.familytreeatlas.core.model.TreeFile
import app.familytreeatlas.core.model.TreeJson
import app.familytreeatlas.core.model.header
import app.familytreeatlas.core.model.newId
import app.familytreeatlas.core.model.nowTimestamp
import app.familytreeatlas.core.model.withRecords
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The local database is the source of truth (SPEC §2). An open tree is also kept in memory as a
 * [TreeFile]; every write goes to the database first and then replaces the in-memory copy, so
 * screens see one consistent tree.
 */
class TreeRepository(
    private val dao: TreeDao,
    private val settings: Settings,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()

    /** An open tree: its current state, and the one load from the database everyone waits for. */
    private class Entry(val state: MutableStateFlow<TreeFile?>, val loaded: Deferred<Unit>)

    private val open = HashMap<String, Entry>()

    fun trees(): Flow<List<TreeSummary>> = dao.observeTrees()

    /** The tree, loaded on first use; `null` while loading or if it does not exist. */
    fun tree(treeId: String): StateFlow<TreeFile?> = entry(treeId).state.asStateFlow()

    /** The current in-memory tree, waiting for the first load if needed. */
    suspend fun current(treeId: String): TreeFile? {
        val e = entry(treeId)
        e.loaded.await()
        return e.state.value
    }

    private fun entry(treeId: String): Entry = synchronized(open) {
        open.getOrPut(treeId) {
            val state = MutableStateFlow<TreeFile?>(null)
            // Writes wait for this load, so it can never overwrite a newer state.
            Entry(state, scope.async { state.compareAndSet(null, load(treeId)); Unit })
        }
    }

    /** An editor for the tree as it is now, stamping changes with this user's ID. */
    suspend fun editor(treeId: String): TreeEditor? = current(treeId)?.let { TreeEditor(it, settings.userId) }

    suspend fun createTree(name: String): String {
        val now = nowTimestamp()
        val file = TreeFile(tree = Tree(id = newId(), name = name.trim()), contributors = listOf(me()).filter { it.displayName.isNotEmpty() })
        mutex.withLock {
            dao.save(headerEntity(file, now), emptyList())
            cache(file)
        }
        return file.tree.id
    }

    /** Saves a whole tree as a new local tree (import). IDs inside are kept. */
    suspend fun importTree(file: TreeFile): String = withContext(Dispatchers.Default) {
        val now = nowTimestamp()
        val treeId = if (dao.tree(file.tree.id) == null) file.tree.id else newId()
        val stored = file.copy(tree = file.tree.copy(id = treeId))
        val rows = stored.records.map { entity(treeId, it) }.toList()
        mutex.withLock {
            dao.save(headerEntity(stored, now), rows)
            cache(stored)
        }
        treeId
    }

    /** Saves new or changed records of a tree. */
    suspend fun save(treeId: String, records: List<Record>) {
        if (records.isEmpty()) return
        mutex.withLock {
            val file = current(treeId) ?: error("Tree $treeId is not loaded")
            val updated = file.withRecords(records)
            dao.save(headerEntity(updated, nowTimestamp()), records.map { entity(treeId, it) })
            cache(updated)
        }
    }

    suspend fun renameTree(treeId: String, name: String) = updateHeader(treeId) { it.copy(tree = it.tree.copy(name = name.trim())) }

    suspend fun setHomePerson(treeId: String, personId: String?) = updateHeader(treeId) { it.copy(tree = it.tree.copy(homePersonId = personId)) }

    suspend fun deleteTree(treeId: String) {
        mutex.withLock {
            dao.deleteTree(treeId)
            synchronized(open) { open.remove(treeId) }
        }
    }

    private suspend fun updateHeader(treeId: String, change: (TreeFile) -> TreeFile) {
        mutex.withLock {
            val file = current(treeId) ?: return
            val updated = change(file)
            dao.upsertTree(headerEntity(updated, nowTimestamp()))
            cache(updated)
        }
    }

    private suspend fun load(treeId: String): TreeFile? = withContext(Dispatchers.Default) {
        val tree = dao.tree(treeId) ?: return@withContext null
        val header = TreeJson.decode(tree.json)
        val records = dao.records(treeId).map { RecordJson.decode(it.kind, it.json) }
        RecordJson.assemble(header, records)
    }

    private fun cache(file: TreeFile) {
        synchronized(open) {
            open.getOrPut(file.tree.id) { Entry(MutableStateFlow(null), CompletableDeferred(Unit)) }.state.value = file
        }
    }

    private fun me() = Contributor(settings.userId, settings.displayName)

    private fun headerEntity(file: TreeFile, now: String) =
        TreeEntity(id = file.tree.id, name = file.tree.name, json = TreeJson.encode(file.header), updatedAt = now)

    private fun entity(treeId: String, r: Record) =
        RecordEntity(treeId = treeId, id = r.id, kind = RecordJson.kind(r), json = RecordJson.encode(r), updatedAt = r.updatedAt, deleted = r.deleted)
}
