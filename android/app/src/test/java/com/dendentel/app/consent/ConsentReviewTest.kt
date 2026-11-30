package com.dendentel.app.consent

import com.dendentel.app.contacts.Contact
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta
import org.junit.Assert.assertEquals
import org.junit.Test

/** 架空のデータのみ使用。 */
class ConsentReviewTest {
    private val contacts = listOf(
        Contact(1, "未確認 太郎", listOf("090-0000-0001"), "架空商事"),
        Contact(2, "許可 花子", listOf("090-0000-0002")),
        Contact(3, "拒否 次郎", listOf("090-0000-0003")),
        Contact(4, "番号なし 三郎", emptyList()),
        Contact(5, "設定なし 四郎", listOf("03-0000-0005")),
    )
    private val metas = mapOf(
        1L to ContactMeta(1, consent = Consent.UNKNOWN),
        2L to ContactMeta(2, consent = Consent.ALLOWED),
        3L to ContactMeta(3, consent = Consent.DENIED),
    )

    @Test
    fun onlyUnknownWithNumbers() {
        assertEquals(listOf(1L, 5L), ConsentReview.candidates(contacts, metas).map { it.id })
        assertEquals(2, ConsentReview.unknownCount(contacts, metas))
    }

    @Test
    fun filtersByQueryAndGroup() {
        assertEquals(listOf(1L), ConsentReview.candidates(contacts, metas, query = "架空").map { it.id })
        assertEquals(listOf(5L), ConsentReview.candidates(contacts, metas, groupMemberIds = setOf(3L, 5L)).map { it.id })
    }

    @Test
    fun scalesTo5000() {
        val many = (1..5000L).map { Contact(it, "架空$it", listOf("070-9000-%04d".format(it % 10000))) }
        assertEquals(5000, ConsentReview.unknownCount(many, emptyMap()))
    }
}
