package app.familytreeatlas.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RecordJsonTest {
    @Test
    fun everyRecordRoundTrips() {
        val tree = sampleTree()
        val records = tree.records.toList()
        val decoded = records.map { RecordJson.decode(RecordJson.kind(it), RecordJson.encode(it)) }
        assertEquals(records, decoded)
        assertEquals(tree, RecordJson.assemble(tree.header, decoded.shuffled()).let { t ->
            // assemble keeps the given order inside each kind; sort back for comparison
            t.copy(
                persons = tree.persons.map { p -> t.persons.first { it.id == p.id } },
                events = tree.events.map { e -> t.events.first { it.id == e.id } },
                associations = tree.associations.map { a -> t.associations.first { it.id == a.id } },
            )
        })
    }

    @Test
    fun unknownKindFails() {
        assertFailsWith<IllegalArgumentException> { RecordJson.decode("source", "{}") }
    }
}
