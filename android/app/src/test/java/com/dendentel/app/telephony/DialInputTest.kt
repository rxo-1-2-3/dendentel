package com.dendentel.app.telephony

import org.junit.Assert.assertEquals
import org.junit.Test

class DialInputTest {
    @Test
    fun pressAndBackspace() {
        var n = ""
        "0900000".forEach { n = DialInput.press(n, it) }
        assertEquals("0900000", n)
        assertEquals("090000", DialInput.backspace(n))
        assertEquals("+", DialInput.press("", '+'))
        assertEquals("09", DialInput.press("09", '+')) // + は先頭だけ
        assertEquals("09", DialInput.press("09", 'a'))
        assertEquals("*21#", "*21#".fold("") { acc, c -> DialInput.press(acc, c) })
        val full = "1".repeat(DialInput.MAX)
        assertEquals(full, DialInput.press(full, '2'))
    }

    @Test
    fun cleanPasted() {
        assertEquals("+819000000001", DialInput.clean(" +81 90-0000-0001 "))
        assertEquals("0312345678", DialInput.clean("(03) 1234-5678"))
    }

    @Test
    fun pretty() {
        assertEquals("090-1234-5678", DialInput.pretty("09012345678"))
        assertEquals("03-1234-5678", DialInput.pretty("0312345678"))
        assertEquals("0120-123-456", DialInput.pretty("0120123456"))
        assertEquals("0451234567", DialInput.pretty("0451234567"))
        assertEquals("+819012345678", DialInput.pretty("+819012345678"))
    }
}
