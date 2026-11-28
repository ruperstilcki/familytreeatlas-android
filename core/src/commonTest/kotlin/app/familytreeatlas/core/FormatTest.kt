package app.familytreeatlas.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FormatTest {
    @Test
    fun readsEveryVersionUpToCurrent() {
        for (v in 1..FORMAT_VERSION) assertTrue(canReadFormat(v), "version $v")
    }

    @Test
    fun rejectsInvalidAndNewerVersions() {
        assertFalse(canReadFormat(0))
        assertFalse(canReadFormat(-1))
        assertFalse(canReadFormat(FORMAT_VERSION + 1))
    }

    @Test
    fun exportedVersionMatchesConstant() {
        assertEquals(FORMAT_VERSION, formatVersion())
    }
}
