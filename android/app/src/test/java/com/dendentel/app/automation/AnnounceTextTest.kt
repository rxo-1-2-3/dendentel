package com.dendentel.app.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 読み上げる文の単体テスト（D-034）。自分の端末だけで鳴るもので、相手には聞こえない。 */
class AnnounceTextTest {

    @Test
    fun readsNumberNameCompanyAndArea() {
        assertEquals(
            "3件目。テスト太郎。サンプル商事。東京都 23区ほか",
            AnnounceText.nextTarget(2, 10, "テスト太郎", "サンプル商事", "東京都 23区ほか"),
        )
        // 会社・地域がなければ名前だけ
        assertEquals("1件目。テスト太郎", AnnounceText.nextTarget(0, 5, "テスト太郎"))
        // 件数が分からないときは番号を言わない
        assertEquals("テスト太郎", AnnounceText.nextTarget(9, 5, "テスト太郎"))
        // 読む物が無ければ何も言わない
        assertEquals("", AnnounceText.nextTarget(0, 1, "", ""))
    }

    @Test
    fun readsCallLengthAfterTheCall() {
        val hint = CallOutcomeHint.of(12, 4)
        assertEquals("通話 4 秒。短い通話です。結果を選んでください", AnnounceText.afterCall(hint, 4))
        assertEquals("通話 1 分 5 秒。結果を選んでください", AnnounceText.afterCall(null, 65))
        assertEquals("結果を選んでください", AnnounceText.afterCall(null, null))
    }

    @Test
    fun readsTheCountWhenFinishedOrStopped() {
        assertEquals("自動発信が終わりました。10 件中 10 件", AnnounceText.finished(10, 10, stopped = false))
        assertTrue(AnnounceText.finished(3, 10, stopped = true).startsWith("自動発信を停止しました。"))
    }
}
