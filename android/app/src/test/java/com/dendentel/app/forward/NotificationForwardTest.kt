package com.dendentel.app.forward

import com.dendentel.app.data.ForwardRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 他アプリの通知の転送（D-076）のうち、端末がなくても確かめられる部分。
 *
 * 一番こわいのは**出どころの取り違え**。SMS 向けのルールが通知に当たったり、その逆が起きると、
 * 思っていない物が外へ出る。そこを固定する。
 */
class NotificationForwardTest {

    private fun rule(
        source: String,
        sender: String = "",
        keyword: String = "",
        dest: String = "09000000099",
        name: String = "テスト",
    ) = ForwardRule(
        name = name, enabled = true, senderPattern = sender, keyword = keyword,
        kind = ForwardRule.KIND_SMS, destination = dest, source = source,
    )

    private fun sms(sender: String = "09000000001", body: String = "本文") =
        ForwardPolicy.Incoming(sender, body, 1_000_000L, source = ForwardRule.SOURCE_SMS)

    private fun notif(app: String = "テスト銀行", body: String = "入金がありました") =
        ForwardPolicy.Incoming(app, body, 1_000_000L, senderName = app, source = ForwardRule.SOURCE_NOTIFICATION)

    // ---- 出どころの取り違えが起きないこと ----

    @Test
    fun anSmsRuleDoesNotCatchANotification() {
        val d = ForwardPolicy.decide(notif(), listOf(rule(ForwardRule.SOURCE_SMS)))
        assertTrue((d as ForwardPolicy.Decision.Skip).why.contains("当てはまるルール"))
    }

    @Test
    fun aNotificationRuleDoesNotCatchAnSms() {
        val d = ForwardPolicy.decide(sms(), listOf(rule(ForwardRule.SOURCE_NOTIFICATION)))
        assertTrue((d as ForwardPolicy.Decision.Skip).why.contains("当てはまるルール"))
    }

    @Test
    fun eachSourceUsesItsOwnRule() {
        val rules = listOf(
            rule(ForwardRule.SOURCE_SMS, dest = "09000000011", name = "SMS 用"),
            rule(ForwardRule.SOURCE_NOTIFICATION, dest = "09000000022", name = "通知用"),
        )
        assertEquals("09000000011", (ForwardPolicy.decide(sms(), rules) as ForwardPolicy.Decision.Forward).to)
        assertEquals("09000000022", (ForwardPolicy.decide(notif(), rules) as ForwardPolicy.Decision.Forward).to)
    }

    @Test
    fun anExistingRuleWithNoSourceCountsAsSms() {
        // v19 より前からあるルールは、移行で source に 'sms' が入る
        assertEquals(ForwardRule.SOURCE_SMS, ForwardRule().source)
    }

    // ---- 通知に対する絞り込み ----

    @Test
    fun theAppNameWorksAsTheSenderFilter() {
        val rules = listOf(rule(ForwardRule.SOURCE_NOTIFICATION, sender = "テスト銀行"))
        assertTrue(ForwardPolicy.decide(notif(app = "テスト銀行"), rules) is ForwardPolicy.Decision.Forward)
        assertTrue(ForwardPolicy.decide(notif(app = "別のアプリ"), rules) is ForwardPolicy.Decision.Skip)
    }

    @Test
    fun theKeywordWorksOnTheNotificationText() {
        val rules = listOf(rule(ForwardRule.SOURCE_NOTIFICATION, keyword = "入金"))
        assertTrue(ForwardPolicy.decide(notif(body = "入金がありました"), rules) is ForwardPolicy.Decision.Forward)
        assertTrue(ForwardPolicy.decide(notif(body = "出金しました"), rules) is ForwardPolicy.Decision.Skip)
    }

    // ---- 歯止めは通知にも効く ----

    @Test
    fun theDailyLimitAlsoStopsNotifications() {
        val why = (
            ForwardPolicy.decide(
                notif(), listOf(rule(ForwardRule.SOURCE_NOTIFICATION)), sentToday = 50, dailyLimit = 50,
            ) as ForwardPolicy.Decision.Skip
            ).why
        assertTrue(why, why.contains("上限"))
    }

    @Test
    fun theSameNotificationTwiceIsDropped() {
        // 通知は同じ物が何度も出し直されるので、ここが効かないと同じ内容を何通も送ってしまう
        val one = notif()
        val again = notif()
        val d = ForwardPolicy.decide(
            again, listOf(rule(ForwardRule.SOURCE_NOTIFICATION)),
            recent = mapOf(ForwardPolicy.recentKey(one) to one.receivedAt),
        )
        assertTrue((d as ForwardPolicy.Decision.Skip).why.contains("直前と同じ中身"))
    }

    @Test
    fun anEmptyNotificationIsNotForwarded() {
        val d = ForwardPolicy.decide(notif(body = "  "), listOf(rule(ForwardRule.SOURCE_NOTIFICATION)))
        assertTrue((d as ForwardPolicy.Decision.Skip).why.contains("本文が空"))
    }

    @Test
    fun ourOwnNumberCheckDoesNotApplyToNotifications() {
        // 通知の「送信元」はアプリの名前なので、自分の番号と比べる意味がない。
        // うっかり数字の並ぶアプリ名で止まらないこと
        val d = ForwardPolicy.decide(
            ForwardPolicy.Incoming("09000000055", "本文", 1_000_000L, source = ForwardRule.SOURCE_NOTIFICATION),
            listOf(rule(ForwardRule.SOURCE_NOTIFICATION)),
            myNumbers = setOf("09000000055"),
        )
        assertTrue(d.toString(), d is ForwardPolicy.Decision.Forward)
    }

    // ---- 呼び名 ----

    @Test
    fun bothSourcesHaveAJapaneseLabel() {
        assertEquals("届いた SMS", ForwardRule.sourceLabel(ForwardRule.SOURCE_SMS))
        assertEquals("他アプリの通知", ForwardRule.sourceLabel(ForwardRule.SOURCE_NOTIFICATION))
    }

    // ---- 既定が切であること ----

    @Test
    fun watchingIsOffUntilTurnedOn() {
        // 通知アクセスを許しただけでは転送しない。スイッチと、見張るアプリの選択が要る
        assertEquals(ForwardRule.SOURCE_SMS, ForwardRule().source)
        assertEquals(false, ForwardRule().enabled)
        assertEquals(false, ForwardSettings.Values().enabled)
    }
}
