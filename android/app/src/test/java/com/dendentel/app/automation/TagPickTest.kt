package com.dendentel.app.automation

import com.dendentel.app.data.CallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通話中のタグ選び（D-046）の単体テスト。 */
class TagPickTest {

    @Test
    fun picksOneTag() {
        assertEquals(CallResult.APPOINTMENT, TagPick.next("", CallResult.APPOINTMENT))
    }

    @Test
    fun switchingReplacesTheTagInsteadOfAddingOne() {
        // ラジオなので、常に 1 つだけ
        assertEquals(CallResult.NO_ANSWER, TagPick.next(CallResult.APPOINTMENT, CallResult.NO_ANSWER))
    }

    @Test
    fun tappingTheSameTagAgainClearsIt() {
        // 押し間違いをその場で取り消せる
        assertEquals("", TagPick.next(CallResult.APPOINTMENT, CallResult.APPOINTMENT))
    }

    @Test
    fun onlyKnownTagsAreAccepted() {
        CallResult.CHOICES.forEach { assertTrue(it, TagPick.known(it)) }
        assertFalse(TagPick.known(""))
        assertFalse(TagPick.known("NOT_A_TAG"))
    }

    @Test
    fun theShortlistIsMadeOfRealTagsAndFitsTheOverlay() {
        assertEquals(8, CallResult.SHORTLIST.size)
        CallResult.SHORTLIST.forEach { assertTrue(it, it in CallResult.CHOICES) }
        // 最初に出すぶんは「不明（停止）」を含めない（押した瞬間に止まる結果を手前に置かない）
        assertFalse(CallResult.UNKNOWN in CallResult.SHORTLIST)
    }
}
