package com.dendentel.app.forward

import com.dendentel.app.data.ForwardRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SMS 転送の判断（D-074）。
 *
 * **転送は 1 通ごとに通信料がかかり、相手の端末も鳴る。** 止める判断を細かく固定する。
 * 番号はすべて架空（`0X0-0000-xxxx` の形）。
 */
class ForwardPolicyTest {

    private fun rule(
        name: String = "テスト",
        enabled: Boolean = true,
        sender: String = "",
        keyword: String = "",
        dest: String = "09000000099",
        template: String = "",
        order: Int = 0,
    ) = ForwardRule(
        id = 0, name = name, enabled = enabled, senderPattern = sender, keyword = keyword,
        kind = ForwardRule.KIND_SMS, destination = dest, template = template, sortOrder = order,
    )

    private fun sms(
        sender: String = "09000000001",
        body: String = "こんにちは",
        at: Long = 1_000_000L,
        name: String = "",
    ) = ForwardPolicy.Incoming(sender, body, at, name)

    private fun forward(d: ForwardPolicy.Decision) = d as ForwardPolicy.Decision.Forward
    private fun skip(d: ForwardPolicy.Decision) = (d as ForwardPolicy.Decision.Skip).why

    // ---- 当たる・当たらない ----

    @Test
    fun aRuleWithNoFilterTakesEverything() {
        val d = forward(ForwardPolicy.decide(sms(), listOf(rule())))
        assertEquals("09000000099", d.to)
        assertTrue(d.text, d.text.contains("こんにちは"))
    }

    @Test
    fun aDisabledRuleIsIgnored() {
        assertTrue(skip(ForwardPolicy.decide(sms(), listOf(rule(enabled = false)))).contains("当てはまるルール"))
    }

    @Test
    fun noRulesMeansNoForwarding() {
        assertTrue(skip(ForwardPolicy.decide(sms(), emptyList())).contains("当てはまるルール"))
    }

    @Test
    fun theFirstMatchingRuleWins() {
        val rules = listOf(
            rule(name = "キーワード", keyword = "請求", dest = "09000000011", order = 0),
            rule(name = "全部", dest = "09000000022", order = 1),
        )
        assertEquals("09000000011", forward(ForwardPolicy.decide(sms(body = "請求のご案内"), rules)).to)
        assertEquals("09000000022", forward(ForwardPolicy.decide(sms(body = "ご連絡"), rules)).to)
    }

    // ---- 送信元で絞る ----

    @Test
    fun theSenderIsComparedByTheTailSoCountryCodesDoNotMatter() {
        assertTrue(ForwardPolicy.senderMatches("09000000001", "+819000000001"))
        assertTrue(ForwardPolicy.senderMatches("+819000000001", "09000000001"))
        assertTrue(ForwardPolicy.senderMatches("090-0000-0001", "09000000001"))
    }

    @Test
    fun anotherNumberDoesNotMatch() {
        assertFalse(ForwardPolicy.senderMatches("09000000001", "09000000002"))
    }

    @Test
    fun aSenderNameIsComparedAsText() {
        // 番号ではなく名前が送信元に入る SMS（事業者からの通知など）
        assertTrue(ForwardPolicy.senderMatches("テスト銀行", "テスト銀行"))
        assertTrue(ForwardPolicy.senderMatches("test", "TESTBANK"))
        assertFalse(ForwardPolicy.senderMatches("テスト銀行", "09000000001"))
    }

    @Test
    fun aSenderFilterKeepsOtherSendersOut() {
        val rules = listOf(rule(sender = "09000000001"))
        assertTrue(forward(ForwardPolicy.decide(sms(sender = "09000000001"), rules)).to.isNotEmpty())
        assertTrue(skip(ForwardPolicy.decide(sms(sender = "09000000002"), rules)).contains("当てはまるルール"))
    }

    // ---- キーワードで絞る ----

    @Test
    fun theKeywordIgnoresCaseAndWidth() {
        val rules = listOf(rule(keyword = "ＯＴＰ"))
        assertTrue(forward(ForwardPolicy.decide(sms(body = "otp は 123456 です"), rules)).to.isNotEmpty())
    }

    @Test
    fun aBodyWithoutTheKeywordIsNotForwarded() {
        assertTrue(skip(ForwardPolicy.decide(sms(body = "ご連絡です"), listOf(rule(keyword = "請求")))).contains("当てはまるルール"))
    }

    @Test
    fun bothFiltersMustHold() {
        val rules = listOf(rule(sender = "09000000001", keyword = "請求"))
        assertTrue(forward(ForwardPolicy.decide(sms(sender = "09000000001", body = "請求書"), rules)).to.isNotEmpty())
        assertTrue(skip(ForwardPolicy.decide(sms(sender = "09000000002", body = "請求書"), rules)).isNotEmpty())
        assertTrue(skip(ForwardPolicy.decide(sms(sender = "09000000001", body = "ご連絡"), rules)).isNotEmpty())
    }

    // ---- 歯止め ----

    @Test
    fun aMessageFromTheDestinationIsNeverForwardedBack() {
        // これを許すと 2 台の間で永遠に往復する
        val why = skip(ForwardPolicy.decide(sms(sender = "09000000099"), listOf(rule(dest = "09000000099"))))
        assertTrue(why, why.contains("送信元と転送先が同じ"))
    }

    @Test
    fun aMessageFromOurOwnNumberIsNotForwarded() {
        val why = skip(
            ForwardPolicy.decide(sms(sender = "09000000055"), listOf(rule()), myNumbers = setOf("090-0000-0055")),
        )
        assertTrue(why, why.contains("自分の番号"))
    }

    @Test
    fun theSameMessageTwiceInARowIsDropped() {
        val one = sms(at = 1_000_000L)
        val key = ForwardPolicy.recentKey(one)
        val again = sms(at = 1_000_000L + 60_000)
        val why = skip(ForwardPolicy.decide(again, listOf(rule()), recent = mapOf(key to one.receivedAt)))
        assertTrue(why, why.contains("直前と同じ中身"))
    }

    @Test
    fun theSameMessageMuchLaterIsForwardedAgain() {
        val one = sms(at = 1_000_000L)
        val later = sms(at = 1_000_000L + ForwardPolicy.DUPLICATE_WINDOW_MS + 1)
        val d = ForwardPolicy.decide(later, listOf(rule()), recent = mapOf(ForwardPolicy.recentKey(one) to one.receivedAt))
        assertTrue(d is ForwardPolicy.Decision.Forward)
    }

    @Test
    fun aDifferentBodyFromTheSameSenderIsNotTreatedAsADuplicate() {
        val one = sms(body = "ひとつめ")
        val two = sms(body = "ふたつめ", at = one.receivedAt + 1000)
        val d = ForwardPolicy.decide(two, listOf(rule()), recent = mapOf(ForwardPolicy.recentKey(one) to one.receivedAt))
        assertTrue(d is ForwardPolicy.Decision.Forward)
    }

    @Test
    fun theDailyLimitStopsForwarding() {
        val why = skip(ForwardPolicy.decide(sms(), listOf(rule()), sentToday = 50, dailyLimit = 50))
        assertTrue(why, why.contains("上限"))
    }

    @Test
    fun oneBelowTheDailyLimitStillGoes() {
        val d = ForwardPolicy.decide(sms(), listOf(rule()), sentToday = 49, dailyLimit = 50)
        assertTrue(d is ForwardPolicy.Decision.Forward)
    }

    @Test
    fun anEmptyBodyIsNotForwarded() {
        assertTrue(skip(ForwardPolicy.decide(sms(body = "   "), listOf(rule()))).contains("本文が空"))
    }

    @Test
    fun anEmptyDestinationIsReportedByName() {
        val why = skip(ForwardPolicy.decide(sms(), listOf(rule(name = "営業あて", dest = "  "))))
        assertTrue(why, why.contains("営業あて") && why.contains("転送先が空"))
    }

    // ---- 文面 ----

    @Test
    fun theDefaultTemplateCarriesTheSenderAndBody() {
        val text = forward(ForwardPolicy.decide(sms(sender = "09000000001", body = "本文です"), listOf(rule()))).text
        assertTrue(text, text.contains("09000000001"))
        assertTrue(text, text.contains("本文です"))
    }

    @Test
    fun theNameIsUsedWhenTheContactIsKnown() {
        val text = forward(
            ForwardPolicy.decide(sms(sender = "09000000001", name = "架空 太郎"), listOf(rule())),
        ).text
        assertTrue(text, text.contains("架空 太郎"))
    }

    @Test
    fun aCustomTemplateIsFilledIn() {
        val r = rule(template = "【${ForwardPolicy.TAG_SENDER}】${ForwardPolicy.TAG_BODY}")
        assertEquals("【09000000001】こんにちは", forward(ForwardPolicy.decide(sms(), listOf(r))).text)
    }

    @Test
    fun aTemplateWithNoTagsIsSentAsWritten() {
        val r = rule(template = "SMS が届きました")
        assertEquals("SMS が届きました", forward(ForwardPolicy.decide(sms(), listOf(r))).text)
    }

    @Test
    fun theDefaultIsOffForANewRule() {
        assertFalse(ForwardRule().enabled)
    }
}
