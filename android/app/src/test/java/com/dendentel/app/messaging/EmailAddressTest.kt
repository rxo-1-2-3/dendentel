package com.dendentel.app.messaging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailAddressTest {
    @Test
    fun validatesSimpleAddresses() {
        assertTrue(EmailAddress.isValid("taro@example.com"))
        assertTrue(EmailAddress.isValid(" taro.yamada+1@sub.example.co.jp "))
        assertFalse(EmailAddress.isValid(""))
        assertFalse(EmailAddress.isValid("taro@"))
        assertFalse(EmailAddress.isValid("taro example.com"))
        assertFalse(EmailAddress.isValid("a@b"))
        assertFalse(EmailAddress.isValid("a@example.com, b@example.com"))
    }
}
