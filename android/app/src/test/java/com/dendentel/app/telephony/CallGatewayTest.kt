package com.dendentel.app.telephony

import org.junit.Assert.assertEquals
import org.junit.Test

class CallGatewayTest {
    @Test
    fun dialStringKeepsOnlyDigitsAndLeadingPlus() {
        assertEquals("09012345678", CallGateway.dialString("090-1234-5678"))
        assertEquals("0312345678", CallGateway.dialString(" (03) 1234 5678 "))
        assertEquals("+819012345678", CallGateway.dialString("+81 90-1234-5678"))
        assertEquals("", CallGateway.dialString("  "))
    }
}
