package com.dendentel.app.messaging

import com.dendentel.app.data.MessageEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonMessagesTest {
    private fun m(id: Long, at: Long, number: String, contactId: Long? = null, body: String = "本文$id") = MessageEvent(
        id = id, messageId = "m$id", contactId = contactId, contactName = "A", number = number,
        plannedMethod = "SMS", actualMethod = "SMS", status = "SENT", createdAt = at, body = body,
    )

    @Test fun listsEachMessageToTheSamePersonNewestFirstWithCount() {
        val all = listOf(
            m(1, 100, "090-1111-2222"),
            m(2, 300, "+819011112222"),
            m(3, 200, "09033334444"),
            m(4, 400, "09011112222"),
        )
        val r = PersonMessages.of(all, all[0])
        assertEquals(listOf(4L, 2L, 1L), r.map { it.event.id })
        assertEquals(listOf(3, 2, 1), r.map { it.nth })
    }

    @Test fun matchesByContactIdAndEmail() {
        val all = listOf(
            m(1, 100, "09011112222", contactId = 7),
            m(2, 200, "Taro@Example.com", contactId = 7),
            m(3, 300, "taro@example.com"),
            m(4, 400, "09099998888", contactId = 8),
        )
        assertEquals(listOf(2L, 1L), PersonMessages.of(all, all[0]).map { it.event.id })
        assertEquals(listOf(3L, 2L), PersonMessages.of(all, all[2]).map { it.event.id })
    }
}
