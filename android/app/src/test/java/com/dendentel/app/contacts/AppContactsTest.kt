package com.dendentel.app.contacts

import com.dendentel.app.data.AppContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** アプリ内の連絡先（D-016）の ID と画面用の変換。架空のデータのみ。 */
class AppContactsTest {

    @Test
    fun idsAreNegativeAndReversible() {
        assertEquals(-5L, AppContacts.contactId(5))
        assertEquals(5L, AppContacts.rowId(-5))
        assertTrue(AppContacts.isApp(-1))
        assertFalse(AppContacts.isApp(1))
    }

    @Test
    fun toContactSplitsPhonesAndDropsDuplicates() {
        val c = AppContacts.toContact(
            AppContact(id = 7, batchId = "b", name = "架空太郎", company = "架空商事", phones = "070-9000-0001\n 07090000001 \n\n080-9000-0002")
        )
        assertEquals(-7L, c.id)
        assertEquals("架空太郎", c.displayName)
        assertEquals("架空商事", c.company)
        assertEquals(listOf("070-9000-0001", "080-9000-0002"), c.phoneNumbers)
        assertTrue(c.inApp)
    }

    @Test
    fun toContactKeepsEmails() {
        val c = AppContacts.toContact(AppContact(id = 3, batchId = "b", name = "架空", emails = "a@example.com\n\nA@example.com\nb@example.com"))
        assertEquals(listOf("a@example.com", "b@example.com"), c.emails)
    }
}
