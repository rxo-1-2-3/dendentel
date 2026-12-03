package com.dendentel.app.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallerLookupTest {
    private val list = listOf(
        Contact(-1, "架空 一郎", listOf("090-0000-0001"), company = "サンプル社", inApp = true, emails = listOf("ichiro@example.com")),
        Contact(-2, "架空 二郎", listOf("03-0000-0002", "080-0000-0003"), inApp = true),
    )

    @Test
    fun findsByNormalizedNumber() {
        assertEquals("架空 一郎", CallerLookup.find(list, "09000000001")?.displayName)
        assertEquals("架空 一郎", CallerLookup.find(list, "+819000000001")?.displayName)
        assertEquals("架空 二郎", CallerLookup.find(list, "080 0000 0003")?.displayName)
    }

    @Test
    fun noMatchOrHiddenNumber() {
        assertNull(CallerLookup.find(list, "09099999999"))
        assertNull(CallerLookup.find(list, null))
        assertNull(CallerLookup.find(list, ""))
    }
}
