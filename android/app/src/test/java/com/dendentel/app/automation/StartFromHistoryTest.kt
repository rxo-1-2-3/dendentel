package com.dendentel.app.automation

import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartFromHistoryTest {
    private fun t(id: Long, number: String, excluded: String? = null) =
        AutomationPolicy.Target(contactId = id, name = "N$id", company = "", number = number, excludedReason = excluded)

    private val manual = GroupEntity(id = 1, name = "手動")
    private val oldBatch = GroupEntity(id = 2, name = "旧 0001〜0100", importBatchId = "b1")
    private val newBatch = GroupEntity(id = 5, name = "新 0001〜0100", importBatchId = "b2")
    private val groups = listOf(manual, oldBatch, newBatch)

    @Test fun usesGroupOfTheCallWhenPersonIsStillInIt() {
        val members = listOf(GroupMember(2, -10), GroupMember(5, -20), GroupMember(1, -10))
        val c = StartFromHistory.chooseGroup(listOf(-10L, -20L), members, groups, eventGroupId = 2)!!
        assertEquals(2L, c.group.id)
        assertEquals(-10L, c.contactId)
    }

    @Test fun oldListDeletedFindsNewListBySameNumber() {
        // 前のリストの連絡先 -10 は消えている。同じ番号の新しい連絡先 -20 が新しいリストにいる
        val members = listOf(GroupMember(5, -20), GroupMember(1, -20))
        val c = StartFromHistory.chooseGroup(listOf(-10L, -20L), members, groups, eventGroupId = 2)!!
        assertEquals(5L, c.group.id)
        assertEquals(-20L, c.contactId)
    }

    @Test fun noGroupGivesNull() {
        assertNull(StartFromHistory.chooseGroup(listOf(-10L), listOf(GroupMember(5, -99)), groups, null))
        assertNull(StartFromHistory.chooseGroup(emptyList(), listOf(GroupMember(5, -99)), groups, null))
    }

    @Test fun nextAfterSkipsExcludedAndWorksWhenPersonItselfIsExcluded() {
        val built = listOf(
            t(-1, "0901"),
            t(-2, "09011112222", excluded = "直近 7 日以内に連絡済み"), // 履歴の人（今電話したので除外）
            t(-3, "0903", excluded = "連絡許可なし"),
            t(-4, "0904"),
        )
        val r = StartFromHistory.nextAfter(built, -2, "09011112222")
        assertEquals(-4L, r.next?.contactId)
        assertTrue(r.anchorFound)
    }

    @Test fun nextAfterFindsPersonByNumberWhenIdDiffers() {
        val built = listOf(t(-1, "0901"), t(-2, "090-1111-2222"), t(-3, "0903"))
        assertEquals(-3L, StartFromHistory.nextAfter(built, -99, "09011112222").next?.contactId)
    }

    @Test fun lastPersonHasNoNextAndMissingPersonIsReported() {
        val built = listOf(t(-1, "0901"), t(-2, "0902"))
        val last = StartFromHistory.nextAfter(built, -2, "")
        assertNull(last.next)
        assertTrue(last.anchorFound)
        val missing = StartFromHistory.nextAfter(built, -9, "0999")
        assertNull(missing.next)
        assertFalse(missing.anchorFound)
    }

    @Test fun emptyAnchorStartsFromFirstIncluded() {
        val built = listOf(t(-1, "0901", excluded = "x"), t(-2, "0902"))
        assertEquals(-2L, StartFromHistory.nextAfter(built, null, "").next?.contactId)
    }
}
