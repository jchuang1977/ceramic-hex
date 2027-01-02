package com.jchuang1977.ceramichex.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

class MatchIdsTest {
    @Test fun uuidCarriesCompletionTimeAndValidVersionAndVariant() {
        val now = 1798891200123L
        val id = UUID.fromString(MatchIds.create(now))
        assertEquals(7, id.version())
        assertEquals(2, id.variant())
        assertEquals(now, id.mostSignificantBits ushr 16)
    }

    @Test fun separateRunsAtSameTimeHaveDifferentIds() {
        assertNotEquals(MatchIds.create(1798891200123L), MatchIds.create(1798891200123L))
    }
}
