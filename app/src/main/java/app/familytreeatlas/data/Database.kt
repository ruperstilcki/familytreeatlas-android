package app.familytreeatlas.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * A tree. [json] holds the tree header (`tree.json` without records: name, home person,
 * contributors), so new header fields need no database migration.
 */
@Entity(tableName = "trees")
data class TreeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val json: String,
    /** Last change to anything in the tree, for sorting the tree list. */
    val updatedAt: String,
)

/**
 * One record of a tree, stored as its `tree.json` form ([app.familytreeatlas.core.model.RecordJson]).
 * Keyed by tree and ID, because the same file imported twice gives two trees with equal IDs.
 */
@Entity(
    tableName = "records",
    primaryKeys = ["treeId", "id"],
    indices = [Index("treeId")],
    foreignKeys = [ForeignKey(entity = TreeEntity::class, parentColumns = ["id"], childColumns = ["treeId"], onDelete = ForeignKey.CASCADE)],
)
data class RecordEntity(
    val treeId: String,
    val id: String,
    val kind: String,
    val json: String,
    val updatedAt: String,
    val deleted: Boolean,
)

data class TreeSummary(val id: String, val name: String, val updatedAt: String, val personCount: Int)

@Dao
interface TreeDao {
    @Query(
        """SELECT t.id, t.name, t.updatedAt,
           (SELECT COUNT(*) FROM records r WHERE r.treeId = t.id AND r.kind = 'person' AND r.deleted = 0) AS personCount
           FROM trees t ORDER BY t.updatedAt DESC""",
    )
    fun observeTrees(): Flow<List<TreeSummary>>

    @Query("SELECT * FROM trees WHERE id = :id")
    suspend fun tree(id: String): TreeEntity?

    @Query("SELECT * FROM records WHERE treeId = :treeId")
    suspend fun records(treeId: String): List<RecordEntity>

    @Upsert
    suspend fun upsertTree(tree: TreeEntity)

    @Upsert
    suspend fun upsertRecords(records: List<RecordEntity>)

    @Query("DELETE FROM trees WHERE id = :id")
    suspend fun deleteTree(id: String)

    @Transaction
    suspend fun save(tree: TreeEntity, records: List<RecordEntity>) {
        upsertTree(tree)
        if (records.isNotEmpty()) upsertRecords(records)
    }
}

@Database(entities = [TreeEntity::class, RecordEntity::class], version = 1, exportSchema = true)
abstract class AtlasDatabase : RoomDatabase() {
    abstract fun treeDao(): TreeDao

    companion object {
        fun create(context: Context): AtlasDatabase =
            Room.databaseBuilder(context, AtlasDatabase::class.java, "atlas.db").build()
    }
}
