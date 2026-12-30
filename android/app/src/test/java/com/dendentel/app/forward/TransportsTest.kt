package com.dendentel.app.forward

import com.dendentel.app.data.ForwardRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * インターネット経由の転送先（D-075）のうち、端末がなくても確かめられる部分。
 *
 * **秘密が記録や画面に漏れないこと**と、**種類ごとのあて先の扱い**を固定する。
 */
class TransportsTest {

    // ---- 伏せ字（秘密が漏れない） ----

    @Test
    fun aSecretIsShownOnlyByItsLastFourCharacters() {
        assertEquals("****cdef", Transports.mask("0123456789abcdef"))
    }

    @Test
    fun aShortSecretIsHiddenCompletely() {
        assertEquals("****", Transports.mask("abc"))
        assertEquals("****", Transports.mask("abcd"))
    }

    @Test
    fun anEmptySecretSaysSo() {
        assertEquals("（未設定）", Transports.mask(""))
    }

    @Test
    fun aUrlKeepsOnlyItsHost() {
        // Slack の Webhook URL は、末尾そのものが合言葉なので見せない
        assertEquals("https://hooks.slack.com/…", Transports.maskUrl("https://hooks.slack.com/services/T000/B000/XXXXXXXX"))
    }

    @Test
    fun aBrokenUrlIsHiddenCompletely() {
        assertEquals("****", Transports.maskUrl("not a url"))
        assertEquals("（未設定）", Transports.maskUrl(""))
    }

    @Test
    fun theTokenIsStrippedFromAnErrorMessage() {
        val token = "1234567890:AAAAAAAAAAAAAAAAAAAAAAAAAA"
        val raw = "failed to POST https://api.telegram.org/bot$token/sendMessage"
        val safe = NetSenders.redact(raw, token)
        assertFalse(safe, safe.contains(token))
        assertTrue(safe, safe.contains("****"))
    }

    @Test
    fun aVeryShortSecretIsNotUsedForStrippingSoNormalTextSurvives() {
        // 短すぎる値で置換すると、関係ない文字まで伏せてしまう
        assertEquals("abc の失敗", NetSenders.redact("abc の失敗", "abc"))
    }

    // ---- 設定が足りているかの判断 ----

    @Test
    fun mailNeedsHostUserAndPassword() {
        assertFalse(Transports.Mail().ready)
        assertFalse(Transports.Mail(user = "a@example.com").ready)
        assertTrue(Transports.Mail(user = "a@example.com", password = "x").ready)
    }

    @Test
    fun slackAndWebhookRequireHttps() {
        assertFalse(Transports.Slack("http://example.com/x").ready)
        assertTrue(Transports.Slack("https://hooks.slack.com/services/x").ready)
        assertFalse(Transports.Webhook("example.com").ready)
        assertTrue(Transports.Webhook("https://example.com/hook").ready)
    }

    @Test
    fun anUnsetTransportIsNotReady() {
        assertFalse(Transports.Telegram().ready)
        assertFalse(Transports.Slack().ready)
        assertFalse(Transports.Webhook().ready)
    }

    // ---- 種類ごとのあて先 ----

    @Test
    fun slackAndWebhookDoNotNeedADestinationOnTheRule() {
        assertFalse(ForwardRule.needsDestination(ForwardRule.KIND_SLACK))
        assertFalse(ForwardRule.needsDestination(ForwardRule.KIND_WEBHOOK))
    }

    @Test
    fun smsMailAndTelegramDoNeedOne() {
        assertTrue(ForwardRule.needsDestination(ForwardRule.KIND_SMS))
        assertTrue(ForwardRule.needsDestination(ForwardRule.KIND_MAIL))
        assertTrue(ForwardRule.needsDestination(ForwardRule.KIND_TELEGRAM))
    }

    @Test
    fun aSlackRuleWithNoDestinationStillForwards() {
        // ここを間違えると Slack のルールが永遠に動かない
        val rule = ForwardRule(
            name = "Slack へ", enabled = true, kind = ForwardRule.KIND_SLACK, destination = "",
        )
        val d = ForwardPolicy.decide(
            ForwardPolicy.Incoming("09000000001", "本文", 1_000_000L),
            listOf(rule),
        )
        assertTrue(d.toString(), d is ForwardPolicy.Decision.Forward)
    }

    @Test
    fun aMailRuleWithNoDestinationIsStopped() {
        val rule = ForwardRule(name = "メールへ", enabled = true, kind = ForwardRule.KIND_MAIL, destination = "")
        val d = ForwardPolicy.decide(ForwardPolicy.Incoming("09000000001", "本文", 1_000_000L), listOf(rule))
        assertTrue((d as ForwardPolicy.Decision.Skip).why.contains("転送先が空"))
    }

    @Test
    fun onlySmsCanLoopBackSoOnlySmsIsCheckedForIt() {
        // メールや Slack から SMS は返ってこないので、同じ値でも止めない。
        // 「送信元 09000000099 → メールのあて先が偶然 09000000099」のような指定は起きうる
        val sms = ForwardRule(enabled = true, kind = ForwardRule.KIND_SMS, destination = "09000000099")
        val tg = ForwardRule(enabled = true, kind = ForwardRule.KIND_TELEGRAM, destination = "09000000099")
        val incoming = ForwardPolicy.Incoming("09000000099", "本文", 1_000_000L)
        assertTrue((ForwardPolicy.decide(incoming, listOf(sms)) as ForwardPolicy.Decision.Skip).why.contains("往復"))
        assertTrue(ForwardPolicy.decide(incoming, listOf(tg)) is ForwardPolicy.Decision.Forward)
    }

    @Test
    fun everyKindHasAJapaneseLabel() {
        listOf(
            ForwardRule.KIND_SMS, ForwardRule.KIND_MAIL, ForwardRule.KIND_TELEGRAM,
            ForwardRule.KIND_SLACK, ForwardRule.KIND_WEBHOOK,
        ).forEach { k -> assertTrue(k, ForwardRule.kindLabel(k).isNotBlank()) }
    }

    @Test
    fun onlySmsStaysOffline() {
        assertFalse(ForwardRule.goesOnline(ForwardRule.KIND_SMS))
        assertTrue(ForwardRule.goesOnline(ForwardRule.KIND_MAIL))
        assertTrue(ForwardRule.goesOnline(ForwardRule.KIND_TELEGRAM))
        assertTrue(ForwardRule.goesOnline(ForwardRule.KIND_SLACK))
        assertTrue(ForwardRule.goesOnline(ForwardRule.KIND_WEBHOOK))
    }

    @Test
    fun aNewRuleIsSmsAndOff() {
        assertEquals(ForwardRule.KIND_SMS, ForwardRule().kind)
        assertFalse(ForwardRule().enabled)
    }

    // ---- 設定が無いまま送ろうとしたとき ----

    @Test
    fun sendingWithNoSettingsFailsWithAReadableReason() {
        assertTrue(NetSenders.sendMail(Transports.Mail(), "a@example.com", "件名", "本文").note.contains("設定が足りません"))
        assertTrue(NetSenders.sendTelegram(Transports.Telegram(), "1", "本文").note.contains("未設定"))
        assertTrue(NetSenders.sendSlack(Transports.Slack(), "本文").note.contains("未設定"))
        assertTrue(NetSenders.sendWebhook(Transports.Webhook(), "0X0-0000-0000", "本文", "本文", 0L).note.contains("未設定"))
    }

    @Test
    fun noneOfThoseFailuresClaimSuccess() {
        assertFalse(NetSenders.sendMail(Transports.Mail(), "a@example.com", "件名", "本文").ok)
        assertFalse(NetSenders.sendTelegram(Transports.Telegram(), "1", "本文").ok)
        assertFalse(NetSenders.sendSlack(Transports.Slack(), "本文").ok)
        assertFalse(NetSenders.sendWebhook(Transports.Webhook(), "0X0-0000-0000", "本文", "本文", 0L).ok)
    }

    @Test
    fun mailWithSettingsButNoRecipientIsStopped() {
        val cfg = Transports.Mail(user = "a@example.com", password = "x")
        assertTrue(NetSenders.sendMail(cfg, "", "件名", "本文").note.contains("メールアドレスが空"))
    }
}
