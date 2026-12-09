package com.dendentel.app.screening

import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.Consent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 番号スクリーニング（F23 第 1 段階・D-032）の単体テスト。外部への通信はしない。
 * 加入者番号はすべて架空（0 と連番のみ）。番号帯の先頭は総務省の公開データの値を使う。
 */
class NumberScreenerTest {

    /** テスト用の小さな番号帯マスター。 */
    private val master = BandMaster.parse(
        """
        # covered	070,090,050,固定
        # basedate	070	2026-09-01
        # basedate	090	2024-09-01
        # basedate	050	2026-11-01
        # basedate	固定	2024-03-01
        # service1xy	104,110,117,171
        # carrier	0	株式会社テスト通信
        # carrier	1	テストモバイル株式会社
        # area	0	219	東京都	23区	1	3
        # area	1	500	島根県	隠岐郡隠岐の島町	0	8512
        070100	0
        090100	1
        0501000	0
        033100	0	0
        085120	0	1
        """.trimIndent().lineSequence()
    )

    @Test
    fun normalizesFullWidthAndInternationalForm() {
        assertEquals("09012345678", NumberScreener.domestic("０９０－１２３４－５６７８"))
        assertEquals("09012345678", NumberScreener.domestic("+81 90 1234 5678"))
        assertEquals("09012345678", NumberScreener.domestic("'090 (1234) 5678"))
        assertEquals("0312345678", NumberScreener.domestic("+81-3-1234-5678"))
    }

    @Test
    fun classifiesByNumberPlan() {
        assertEquals(NumberType.MOBILE, NumberScreener.classify("09010000000"))
        assertEquals(NumberType.MOBILE, NumberScreener.classify("07010000000"))
        assertEquals(NumberType.MOBILE, NumberScreener.classify("06010000000"))
        assertEquals(NumberType.FIXED, NumberScreener.classify("0331000000"))
        assertEquals(NumberType.IP_PHONE, NumberScreener.classify("05010000000"))
        assertEquals(NumberType.DATA_MOBILE, NumberScreener.classify("02010000000"))
        assertEquals(NumberType.DATA_MOBILE_14, NumberScreener.classify("02001000000000"))
        assertEquals(NumberType.PAGER, NumberScreener.classify("02041000000"))
        assertEquals(NumberType.FMC, NumberScreener.classify("06001000000"))
        assertEquals(NumberType.TOLL_FREE, NumberScreener.classify("0120100000"))
        assertEquals(NumberType.TOLL_FREE_0800, NumberScreener.classify("08001000000"))
        assertEquals(NumberType.UNIFIED, NumberScreener.classify("0570100000"))
        assertEquals(NumberType.PREMIUM, NumberScreener.classify("0990100000"))
        assertEquals(NumberType.MSG_STORE, NumberScreener.classify("0170100000"))
        assertEquals(NumberType.MASS_CALL, NumberScreener.classify("0180100000"))
        assertEquals(NumberType.SPECIAL_CONNECT, NumberScreener.classify("09110000000"))
        assertEquals(NumberType.CARRIER_PREFIX, NumberScreener.classify("0077"))
        assertEquals(NumberType.SERVICE, NumberScreener.classify("117"))
        assertEquals(NumberType.EMERGENCY, NumberScreener.classify("110"))
        assertEquals(NumberType.INTERNATIONAL, NumberScreener.classify("+14155550100"))
    }

    @Test
    fun acceptsNumbersThatMatchThePlan() {
        val s = NumberScreener.screen("090-1000-0000", master)
        assertEquals(NumberType.MOBILE, s.type)
        assertTrue(s.issues.toString(), s.ok)
        assertEquals("テストモバイル株式会社", s.carrier)
        assertEquals("2024-09-01", s.basis)
        assertEquals("+819010000000", s.e164)

        val f = NumberScreener.screen("03-3100-0000", master)
        assertEquals(NumberType.FIXED, f.type)
        assertTrue(f.ok)
        assertEquals("株式会社テスト通信", f.carrier)
    }

    @Test
    fun showsTheAreaOfFixedLineNumbers() {
        val tokyo = NumberScreener.screen("03-3100-0000", master)
        assertEquals("東京都", tokyo.area?.prefecture)
        assertEquals("219", tokyo.area?.code)
        assertEquals("東京都 23区ほか", tokyo.areaLabel())
        assertEquals("固定電話・東京都 23区ほか・株式会社テスト通信", tokyo.summary(withArea = true))
        // 「ほか」が付かない区画
        assertEquals("島根県 隠岐郡隠岐の島町", NumberScreener.screen("08512-0-0000", master).areaLabel())
        // 携帯には地域がない（番号から地域は分からない）
        assertEquals("", NumberScreener.screen("090-1000-0000", master).areaLabel())
        // 既定（withArea=false）では地域を出さない
        assertEquals("固定電話・株式会社テスト通信", tokyo.summary())
    }

    @Test
    fun tallyCountsPrefectures() {
        val t = NumberScreener.tally(
            listOf("03-3100-0000", "03-3100-0001", "08512-0-0000", "090-1000-0000"),
            master,
        )
        assertEquals(2, t.prefectures["東京都"])
        assertEquals(1, t.prefectures["島根県"])
        assertTrue(t.prefectureLine().startsWith("東京都 2 件"))
    }

    @Test
    fun flagsWrongDigitCount() {
        // 携帯は 11 桁（0X0CDEFGHJK）。10 桁・12 桁は番号計画と合わない。
        assertTrue(Issue.LENGTH in NumberScreener.screen("0901000000", master).issues)
        assertTrue(Issue.LENGTH in NumberScreener.screen("090100000000", master).issues)
        // 固定は 10 桁
        assertTrue(Issue.LENGTH in NumberScreener.screen("03-3100-000", master).issues)
        assertFalse(Issue.LENGTH in NumberScreener.screen("03-3100-0000", master).issues)
        // 0800 は 11 桁、0120 は 10 桁
        assertFalse(Issue.LENGTH in NumberScreener.screen("0800-100-0000", master).issues)
        assertTrue(Issue.LENGTH in NumberScreener.screen("0120-100-0000", master).issues)
    }

    @Test
    fun flagsReservedCodes() {
        // [事実] 060/070/080/090・050 は C≠0、020C は C∉{0,4}
        assertTrue(Issue.RESERVED_CODE in NumberScreener.screen("09001000000", master).issues)
        assertTrue(Issue.RESERVED_CODE in NumberScreener.screen("05001000000", master).issues)
        assertTrue(Issue.RESERVED_CODE in NumberScreener.screen("07001000000", master).issues)
        assertFalse(Issue.RESERVED_CODE in NumberScreener.screen("09011000000", master).issues)
        assertFalse(Issue.RESERVED_CODE in NumberScreener.screen("03-3100-0000", master).issues)
    }

    @Test
    fun flagsUnassignedBandOnlyWhenCovered() {
        // 070 はマスターが網羅している → 無い番号帯は「未指定」
        val un = NumberScreener.screen("070-9000-0000", master)
        assertTrue(un.issues.toString(), Issue.UNASSIGNED in un.issues)
        assertEquals("2026-09-01", un.basis)
        // 080 はこのマスターに入っていない（covered に無い）→ 未指定とは言わない
        val unknown = NumberScreener.screen("080-1000-0000", master)
        assertFalse(unknown.issues.toString(), Issue.UNASSIGNED in unknown.issues)
        assertEquals("", unknown.carrier)
    }

    @Test
    fun marksMissingMasterInsteadOfGuessing() {
        val s = NumberScreener.screen("090-1000-0000", null)
        assertTrue(Issue.NO_MASTER in s.issues)
        assertEquals("", s.carrier)
        // 表示では NO_MASTER を出さない（種別だけ見せる）
        assertEquals("携帯電話", s.summary())
    }

    @Test
    fun handlesEmptyAndSymbolNumbers() {
        assertTrue(Issue.EMPTY in NumberScreener.screen("", master).issues)
        assertTrue(Issue.EMPTY in NumberScreener.screen("  ", master).issues)
        assertTrue(Issue.SYMBOL in NumberScreener.screen("*123#", master).issues)
    }

    @Test
    fun recoversNumbersThatLostTheLeadingZero() {
        // Excel で先頭の 0 が消えた 9〜10 桁（例：9010000000）
        val s = NumberScreener.screen("9010000000", master)
        assertTrue(Issue.LEADING_ZERO in s.issues)
        assertEquals("09010000000", s.domestic)
        assertEquals(NumberType.MOBILE, s.type)
    }

    @Test
    fun excludeReasonOnlyForMalformedNumbers() {
        assertNull(NumberScreener.excludeReason("090-1000-0000", master))
        // 未指定番号帯は除外しない（基準日より後に指定された可能性があるため）
        assertNull(NumberScreener.excludeReason("070-9000-0000", master))
        assertNotNull(NumberScreener.excludeReason("0901000000", master))
        assertNotNull(NumberScreener.excludeReason("09001000000", master))
    }

    @Test
    fun tallyCountsTypesAndIssues() {
        val t = NumberScreener.tally(
            listOf("090-1000-0000", "03-3100-0000", "0901000000", "070-9000-0000"),
            master,
        )
        assertEquals(4, t.total)
        assertEquals(3, t.types[NumberType.MOBILE])
        assertEquals(1, t.types[NumberType.FIXED])
        assertEquals(1, t.issues[Issue.LENGTH])
        assertEquals(1, t.issues[Issue.UNASSIGNED])
        assertTrue(t.typeLine().contains("携帯電話 3 件"))
    }

    @Test
    fun autoDialExcludesMalformedOnlyWhenEnabled() {
        val candidates = listOf(
            AutomationPolicy.Candidate(1, "テスト一郎", "", "090-1000-0000", Consent.ALLOWED),
            AutomationPolicy.Candidate(2, "テスト二郎", "", "0901000000", Consent.ALLOWED),
        )
        // 既定（null）＝これまでと同じ動き：桁数が足りない番号も対象に残る
        val off = AutomationPolicy.buildTargets(candidates)
        assertTrue(off.all { it.included })
        // 設定をオンにしたとき
        val on = AutomationPolicy.buildTargets(candidates, screenReason = { NumberScreener.excludeReason(it, master) })
        assertTrue(on[0].included)
        assertFalse(on[1].included)
        assertEquals("桁数が番号計画と合わないため除外", on[1].excludedReason)
    }

    @Test
    fun importWarnsAboutNumbersThatDoNotMatchThePlan() {
        val (_, w1) = com.dendentel.app.importer.ImportPlanner.cleanPhones(
            com.dendentel.app.importer.Cell("0901000000"), master
        )
        assertTrue(w1.toString(), w1.any { it.contains("桁数") })
        val (_, w2) = com.dendentel.app.importer.ImportPlanner.cleanPhones(
            com.dendentel.app.importer.Cell("070-9000-0000"), master
        )
        assertTrue(w2.toString(), w2.any { it.contains("指定されていない番号帯") })
        // マスターを渡さないときは番号帯の警告を出さない（これまでと同じ）
        val (_, w3) = com.dendentel.app.importer.ImportPlanner.cleanPhones(
            com.dendentel.app.importer.Cell("070-9000-0000")
        )
        assertTrue(w3.toString(), w3.none { it.contains("指定されていない番号帯") })
    }

    /**
     * 同梱している実データ（assets/number_bands.tsv）が読めること。
     * 中身は総務省の公開データで、ここでは「読める・網羅している・番号帯が引ける」ことだけを確かめる。
     */
    @Test
    fun bundledMasterLoads() {
        val f = java.io.File("src/main/assets/${NumberBands.ASSET}")
        assertTrue("同梱の番号帯マスターが見つかりません：${f.absolutePath}", f.exists())
        val m = f.bufferedReader().useLines { BandMaster.parse(it) }
        assertTrue("番号帯が少なすぎます：${m.size}", m.size > 20000)
        // 070-10（総務省の指定状況では NTT ドコモ）。加入者番号は架空。
        val s = NumberScreener.screen("070-1000-0000", m)
        assertEquals(NumberType.MOBILE, s.type)
        assertTrue("事業者が引けませんでした：$s", s.carrier.isNotEmpty())
        assertTrue("基準日がありません：$s", s.basis.isNotEmpty())
        // 固定電話も網羅している
        assertTrue(m.covers(NumberType.FIXED, "0331000000"))
        assertTrue(m.service1xy.contains("117"))
        // 市外局番の一覧（番号区画）も同梱している
        assertTrue("番号区画が少なすぎます：${m.areaCount}", m.areaCount > 400)
        // 03-3101（指定状況では使用中の番号帯）。加入者番号は架空。
        val tokyo = NumberScreener.screen("03-3101-0000", m)
        assertEquals("東京都", tokyo.area?.prefecture)
        assertEquals("3", tokyo.area?.areaCode)
        assertEquals("219", tokyo.area?.code)
    }

    /**
     * 同梱した 1XY（付加的役務識別番号）の実データが、いまの自動発信の安全判定で全部除外されていることを確かめる。
     * 判定は「1 で始まる 3〜4 桁」という広めの規則のままにしている（データに無い番号も外すので安全側）。
     * ここは安全に関わる部分なので、規則をデータの一覧に置き換えない（置き換えると一覧漏れの番号にかけてしまう）。
     */
    @Test
    fun everyOfficialServiceNumberStaysOutOfAutoDial() {
        val f = java.io.File("src/main/assets/${NumberBands.ASSET}")
        assertTrue(f.exists())
        val m = f.bufferedReader().useLines { BandMaster.parse(it) }
        assertTrue("1XY の一覧が空です", m.service1xy.size > 100)
        m.service1xy.forEach { n ->
            val check = AutomationPolicy.checkNumber(n)
            assertTrue(
                "1XY「$n」が自動発信の対象になっています（$check）",
                check == AutomationPolicy.NumberCheck.SPECIAL || check == AutomationPolicy.NumberCheck.EMERGENCY,
            )
        }
        // 緊急通報番号は EMERGENCY として扱う
        NumberScreener.EMERGENCY.forEach {
            assertEquals(AutomationPolicy.NumberCheck.EMERGENCY, AutomationPolicy.checkNumber(it))
        }
    }
}
