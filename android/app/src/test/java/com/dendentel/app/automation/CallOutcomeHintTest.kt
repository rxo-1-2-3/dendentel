package com.dendentel.app.automation

import com.dendentel.app.data.CallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通話の長さからの目安（D-033）の単体テスト。
 * 通話中の音声はアプリから取得できないため、長さだけから候補を出す。自動で結果を決めないことも確認する。
 */
class CallOutcomeHintTest {

    @Test
    fun suggestsAnnouncementWhenTheCallEndsRightAfterConnecting() {
        val h = CallOutcomeHint.of(elapsedSec = 12, answeredSec = 4)
        requireNotNull(h)
        assertTrue(h.label, h.label.contains("アナウンス"))
        assertTrue(h.label.contains("現在使われておりません"))
        assertEquals(
            listOf(CallResult.NOT_IN_SERVICE, CallResult.WRONG_NUMBER, CallResult.BUSY, CallResult.VOICEMAIL_DIRECT),
            h.suggest,
        )
    }

    @Test
    fun suggestsNoAnswerWhenNeverConnected() {
        val h = CallOutcomeHint.of(elapsedSec = 15, answeredSec = null)
        requireNotNull(h)
        assertTrue(h.label.contains("相手が出る前"))
        assertTrue(h.suggest.contains(CallResult.NO_ANSWER))
    }

    @Test
    fun suggestsShortCallBetweenAnnounceAndNormal() {
        val h = CallOutcomeHint.of(elapsedSec = 30, answeredSec = 15)
        requireNotNull(h)
        assertTrue(h.label.contains("ごく短い"))
        assertTrue(h.suggest.contains(CallResult.VOICEMAIL_DIRECT))
    }

    @Test
    fun saysNothingForOrdinaryCalls() {
        // 普通に話せた通話では何も出さない
        assertNull(CallOutcomeHint.of(elapsedSec = 120, answeredSec = 110))
        // つながらないまま長く呼び出したときも断定しない
        assertNull(CallOutcomeHint.of(elapsedSec = 60, answeredSec = null))
        assertNull(CallOutcomeHint.of(elapsedSec = -1, answeredSec = null))
    }

    @Test
    fun candidatesAreAlwaysRealResultTags() {
        // 候補は結果入力で選べるタグだけ（画面に出ないタグを勧めない）
        listOf(
            CallOutcomeHint.of(12, 4),
            CallOutcomeHint.of(15, null),
            CallOutcomeHint.of(30, 15),
        ).forEach { h ->
            requireNotNull(h)
            h.suggest.forEach { r -> assertTrue("$r が結果タグに無い", r in CallResult.CHOICES) }
        }
    }

    @Test
    fun formatsSeconds() {
        assertEquals("5 秒", CallOutcomeHint.seconds(5))
        assertEquals("1 分 5 秒", CallOutcomeHint.seconds(65))
    }
}
