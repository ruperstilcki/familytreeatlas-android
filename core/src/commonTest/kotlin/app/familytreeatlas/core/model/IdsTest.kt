package app.familytreeatlas.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IdsTest {
    private val uuidV4 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val canonical = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    @Test
    fun newIdIsLowercaseUuidV4() {
        repeat(100) { assertTrue(uuidV4.matches(newId())) }
    }

    @Test
    fun newIdsAreUnique() {
        assertEquals(1000, List(1000) { newId() }.toSet().size)
    }

    // Expected values computed independently with Python's datetime.
    @Test
    fun formatsKnownTimestamps() {
        assertEquals("1970-01-01T00:00:00.000Z", formatTimestamp(0))
        assertEquals("1969-12-31T23:59:59.999Z", formatTimestamp(-1))
        assertEquals("2000-02-29T00:00:00.000Z", formatTimestamp(951_782_400_000))
        assertEquals("2026-11-28T10:25:00.123Z", formatTimestamp(1_795_861_500_123))
        assertEquals("1900-03-01T00:00:00.000Z", formatTimestamp(-2_203_891_200_000))
        assertEquals("9999-12-31T23:59:59.999Z", formatTimestamp(253_402_300_799_999))
        assertEquals("0001-01-01T00:00:00.000Z", formatTimestamp(-62_135_596_800_000))
    }

    @Test
    fun stringOrderMatchesTimeOrder() {
        val times = listOf(-62_135_596_800_000, -1, 0, 1, 999, 1_000, 951_782_400_000, 1_795_861_500_123)
        assertEquals(times.map(::formatTimestamp), times.map(::formatTimestamp).sorted())
    }

    @Test
    fun nowIsCanonical() {
        val now = nowTimestamp()
        assertTrue(canonical.matches(now), now)
        assertTrue(now > "2026-01-01T00:00:00.000Z", now)
    }
}
