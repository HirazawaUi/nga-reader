package com.ngareader.data.nga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagePolicyTest {
    @Test
    fun totalPagesUsesCeiling() {
        assertEquals(12037, PagePolicy.totalPages(240_740L, 20))
        assertEquals(12037, PagePolicy.totalPages(240_740L, 20))
        assertEquals(6455, PagePolicy.totalPages(129_100L, 20))
        assertNull(PagePolicy.totalPages(null, 20))
        assertNull(PagePolicy.totalPages(0L, 20))
        assertNull(PagePolicy.totalPages(100L, 0))
    }

    @Test
    fun staleResponseTokenCannotOverwriteLatest() {
        val gate = LatestRequestGate()
        val first = gate.begin()
        val second = gate.begin()
        assertEquals(false, gate.isLatest(first))
        assertEquals(true, gate.isLatest(second))
    }

    @Test
    fun pageValidationAllowsTenThousandAndTenThousandOne() {
        assertNull(PagePolicy.validate(1))
        assertNull(PagePolicy.validate(10_000))
        assertNull(PagePolicy.validate(10_001))
        assertEquals(true, PagePolicy.validate(0) != null)
        assertEquals(true, PagePolicy.validate(1_000_001) != null)
    }
}
