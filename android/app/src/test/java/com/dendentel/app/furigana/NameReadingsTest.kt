package com.dendentel.app.furigana

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * フリガナの予想（D-036）の単体テスト。氏名はテスト用の架空の組み合わせ。
 * 予想であって正解ではないことも確認する。
 */
class NameReadingsTest {

    private val dict = NameReadings.parse(
        """
        # counts	テスト用（4 列目は IPADIC の単語コスト／小さいほど一般的）
        s	橋本	ハシモト	6215
        s	田中	タナカ	3000
        s	新谷	シンタニ	5111
        s	新谷	シンヤ	7773
        s	新谷	アラヤ	8155
        s	森	モリ	8000
        s	川	カワ	8500
        g	太郎	タロウ	4000
        g	雷汰	ライタ	9000
        g	仁	ジン	9500
        g	美	ミ	9800
        g	優	ユウ	6731
        g	優	スグル	9813
        """.trimIndent().lineSequence()
    )

    @Test
    fun guessesFamilyAndGivenWithASpace() {
        val g = dict.guess("橋本 太郎")
        requireNotNull(g)
        assertEquals("ハシモト", g.family)
        assertEquals("タロウ", g.given)
        assertTrue(g.complete)
        assertEquals("ハシモト タロウ", g.text)
    }

    @Test
    fun guessesWithoutASpace() {
        val g = dict.guess("橋本雷汰")
        requireNotNull(g)
        assertEquals("ハシモト ライタ", g.text)
        assertTrue(g.complete)
    }

    @Test
    fun handlesFullWidthSpace() {
        assertEquals("タナカ タロウ", dict.guess("田中　太郎")?.text)
    }

    @Test
    fun fallsBackToOneCharacterReadings() {
        assertEquals("モリ ジン", dict.guess("森仁")?.text)
        val g = dict.guess("橋本翔琉")
        requireNotNull(g)
        assertEquals("ハシモト", g.text)
        assertFalse(g.complete)
    }

    @Test
    fun returnsNothingWhenThereIsNothingToAdd() {
        assertNull(dict.guess("ハシモト タロウ"))
        assertNull(dict.guess("Taro Hashimoto"))
        assertNull(dict.guess(""))
        assertNull(dict.guess("   "))
        assertNull(dict.guess("甲乙丙"))
    }

    @Test
    fun realFuriganaWinsOverTheGuess() {
        val real = Furigana.of("新谷 太郎", "アラヤ タロウ", dict)
        requireNotNull(real)
        assertEquals("アラヤ タロウ", real.text)
        assertFalse(real.guessed)
        // データが無いときは予想（辞書の一般的な読み＝シンタニ。アラヤとは限らない）
        val guessed = Furigana.of("新谷 太郎", "", dict)
        requireNotNull(guessed)
        assertEquals("シンタニ タロウ", guessed.text)
        assertTrue(guessed.guessed)
        assertNull(Furigana.of("新谷 太郎", "", null))
    }

    @Test
    fun marksPartialGuessesSoTheyAreNotMistakenForTheWholeReading() {
        // 姓だけ当たったとき：全部読めたと誤解させない
        val p = Furigana.of("橋本翔琉", "", dict)
        requireNotNull(p)
        assertTrue(p.partial)
        assertEquals("ハシモト（予想・姓だけ／名は辞書になし）", p.label)
        // 全部読めたとき
        val full = Furigana.of("橋本 太郎", "", dict)
        requireNotNull(full)
        assertFalse(full.partial)
        assertEquals("ハシモト タロウ（予想）", full.label)
        // 本人のデータは注記なし
        assertEquals("アラヤ タロウ", Furigana.of("新谷 太郎", "アラヤ タロウ", dict)?.label)
    }

    @Test
    fun correctedFuriganaWinsOverEverything() {
        // 人が直したフリガナ（D-037）がいちばん優先。注記は付かない
        val c = Furigana.of("新谷 太郎", "アラヤ タロウ", "シンタニ タロウ", dict)
        requireNotNull(c)
        assertEquals("アラヤ タロウ", c.text)
        assertFalse(c.guessed)
        assertEquals("アラヤ タロウ", c.label)
        // 直したものが無ければ取り込んだ・端末のフリガナ
        assertEquals("シンタニ タロウ", Furigana.of("新谷 太郎", "", "シンタニ タロウ", dict)?.text)
        // どちらも無ければ予想
        val g = Furigana.of("新谷 太郎", "", "", dict)
        requireNotNull(g)
        assertTrue(g.guessed)
        // 予想をオフ（辞書なし）にすると何も出さない
        assertNull(Furigana.of("新谷 太郎", "", "", null))
    }

    // ---- D-043（2026-12-11 ユーザー要望）: 候補を全部・順位つき・割合つきで出す ----

    @Test
    fun listsEveryReadingWithTheMostLikelyFirst() {
        val list = Furigana.ranked("新谷 太郎", dict)
        assertEquals(listOf("シンタニ タロウ", "シンヤ タロウ", "アラヤ タロウ"), list.map { it.text })
        // コストが小さい順＝割合が大きい順
        assertEquals(list.map { it.percent }.sortedDescending(), list.map { it.percent })
    }

    @Test
    fun percentagesAddUpToOneHundred() {
        val list = Furigana.ranked("新谷 太郎", dict)
        assertEquals(100, list.sumOf { it.percent })
        // `[推測]` 目安。辞書のコスト差（5111 / 7773 / 8155）を LAMBDA=2000 で重みに直した値
        assertEquals(listOf(67, 18, 15), list.map { it.percent })
    }

    @Test
    fun listsCandidatesForANameWithoutASpace() {
        val list = Furigana.ranked("橋本優", dict)
        assertEquals(listOf("ハシモト ユウ", "ハシモト スグル"), list.map { it.text })
        assertEquals(100, list.sumOf { it.percent })
        assertTrue(list[0].percent > list[1].percent)
    }

    @Test
    fun theSingleCandidateGetsNoPercentage() {
        // 1 つしかないときに 100% と書くと、確かな読みだと誤解させる
        val one = Furigana.ranked("橋本 太郎", dict)
        assertEquals(1, one.size)
        assertEquals("ハシモト タロウ（予想）", Furigana.of("橋本 太郎", "", dict)?.label)
    }

    @Test
    fun theTopCandidateIsWhatTheOneLineDisplayShows() {
        val top = Furigana.ranked("新谷 太郎", dict).first()
        val shown = Furigana.of("新谷 太郎", "", dict)
        requireNotNull(shown)
        assertEquals(top.text, shown.text)
        assertEquals("シンタニ タロウ（予想・目安 67%）", shown.label)
    }

    @Test
    fun fillsBothTheFamilyAndTheGivenName() {
        // 名が辞書に無いときは 1 文字ずつ当てて、姓だけで終わらせない（D-043）
        val c = dict.candidates("田中 仁美").first()
        assertEquals("タナカ", c.family)
        assertEquals("ジンミ", c.given)
        assertTrue(c.complete)
        assertFalse("1 文字ずつ当てたものは fromDict=false", c.fromDict)
        // 空白なしでも同じ
        assertEquals("タナカ ジンミ", dict.guess("田中仁美")?.text)
    }

    @Test
    fun looksInTheOtherTableWhenAPartIsMissingFromItsOwn() {
        // 「森」は姓の表だけ、「川」も姓の表だけ。名として渡されても読みを出す（D-043）
        val c = dict.candidates("田中 川").first()
        assertEquals("タナカ", c.family)
        assertEquals("カワ", c.given)
        assertTrue(c.complete)
    }

    @Test
    fun aNameOnItsOwnStillListsEveryReading() {
        val list = Furigana.ranked("新谷", dict)
        assertEquals(listOf("シンタニ", "シンヤ", "アラヤ"), list.map { it.text })
        assertEquals(100, list.sumOf { it.percent })
    }

    @Test
    fun theRealDictionaryFillsBothPartsForOrdinaryNames() {
        val f = java.io.File("src/main/assets/${NameDict.ASSET}")
        val d = f.bufferedReader().useLines { NameReadings.parse(it) }
        listOf("新谷 翔太", "田中 仁美", "上田 優", "清水 幸", "中田 英寿", "橋本 太郎").forEach { name ->
            val c = requireNotNull(d.candidates(name).firstOrNull()) { "予想が出ません：$name" }
            assertTrue("姓の読みが空です：$name → ${c.text}", c.family.isNotBlank())
            assertTrue("名の読みが空です：$name → ${c.text}", c.given.isNotBlank())
        }
    }

    @Test
    fun saysWhichSideIsMissingInsteadOfQuietlyShowingOnlyOneHalf() {
        // 人名辞書だけのとき：IPADIC（2003 年）には 汰 が無いので名の読みが出せない。
        // 読みを作らず、「名は辞書になし」と出して片方だけの理由が分かるようにする（2026-12-11 ユーザー報告）
        val d = nameDictOnly()
        val shown = Furigana.of("橋本 雷汰", "", d)
        requireNotNull(shown)
        assertEquals("ハシモト", shown.text)
        assertEquals(NameReadings.Missing.GIVEN, shown.missing)
        assertEquals("ハシモト（予想・姓だけ／名は辞書になし）", shown.label)
        assertEquals("（名は辞書になし）", Furigana.ranked("橋本 雷汰", d).first().note)
    }

    // ---- D-045（2026-12-11 ユーザー承認 AP-19）: KANJIDIC2 の漢字の読みを足す ----

    @Test
    fun theKanjiDictionaryReadsNamesTheNameDictionaryDoesNotHave() {
        val d = bothDicts()
        // 人名辞書に「雷汰」は無いが、KANJIDIC2 の 雷→ライ・汰→タ から組み立てられる
        val top = requireNotNull(d.candidates("橋本 雷汰").firstOrNull())
        assertEquals("ハシモト", top.family)
        assertEquals("ライタ", top.given)
        assertTrue(top.complete)
        assertEquals(NameReadings.Missing.NONE, top.missing)
        // 1 文字ずつ当てたものだと分かるようにする（確かな読みと区別する）
        assertFalse(top.fromDict)
        assertEquals("（1 文字ずつ）", Furigana.ranked("橋本 雷汰", d).first().note)
    }

    @Test
    fun theKanjiDictionaryCoversTheNewerNameKanji() {
        val d = bothDicts()
        listOf("琉", "颯", "汰", "翔", "雷").forEach { ch ->
            val c = d.candidates("田中 $ch").firstOrNull()
            requireNotNull(c)
            assertTrue("$ch の読みが出ません", c.given.isNotBlank())
        }
    }

    @Test
    fun theNameDictionaryStillWinsOverTheKanjiDictionary() {
        val d = bothDicts()
        // 人名辞書に表記そのままがあるときは、そちらの読みと順位をそのまま使う
        assertEquals(listOf("シンタニ", "シンヤ", "アラヤ"), Furigana.ranked("新谷", d).map { it.text })
        assertEquals("タナカ タロウ", d.guess("田中太郎")?.text)
        assertTrue(requireNotNull(d.candidates("田中 太郎").firstOrNull()).fromDict)
    }

    @Test
    fun theKanjiDictionaryIsBundledWithItsLicence() {
        val tsv = java.io.File("src/main/assets/${NameDict.KANJI_ASSET}")
        assertTrue("KANJIDIC2 の表が同梱されていません：${tsv.absolutePath}", tsv.exists())
        val d = bothDicts()
        assertTrue("漢字が少なすぎます：${d.kanjiCount}", d.kanjiCount > 10000)
        // CC BY-SA 4.0 は表示と継承が条件。本文と出典を必ず同梱する
        val lic = java.io.File("src/main/assets/${NameDict.KANJI_LICENSE_ASSET}")
        assertTrue("KANJIDIC2 のライセンス文が同梱されていません", lic.exists())
        val text = lic.readText()
        assertTrue(text.contains("Electronic Dictionary Research and Development Group"))
        assertTrue(text.contains("CC BY-SA 4.0"))
        assertTrue(text.contains("edrdg.org"))
    }

    private fun nameDictOnly(): NameReadings =
        java.io.File("src/main/assets/${NameDict.ASSET}").bufferedReader().useLines { NameReadings.parse(it) }

    private fun bothDicts(): NameReadings {
        val names = java.io.File("src/main/assets/${NameDict.ASSET}").readLines()
        val kanji = java.io.File("src/main/assets/${NameDict.KANJI_ASSET}").readLines()
        return NameReadings.parse((names + kanji).asSequence())
    }

    @Test
    fun theRealDictionaryListsTheKnownAlternativesForShintani() {
        val f = java.io.File("src/main/assets/${NameDict.ASSET}")
        val d = f.bufferedReader().useLines { NameReadings.parse(it) }
        val list = Furigana.ranked("新谷", d)
        assertEquals(listOf("シンタニ", "シンヤ", "アラヤ"), list.map { it.text })
        assertEquals(100, list.sumOf { it.percent })
        assertTrue("候補は ${NameReadings.MAX_CANDIDATES} 件まで", Furigana.ranked("上田", d).size <= NameReadings.MAX_CANDIDATES)
    }

    /** 同梱している実辞書が読めること。中身は mecab-ipadic の人名辞書。 */
    @Test
    fun bundledDictionaryLoads() {
        val f = java.io.File("src/main/assets/${NameDict.ASSET}")
        assertTrue("同梱の読み辞書が見つかりません：${f.absolutePath}", f.exists())
        val d = f.bufferedReader().useLines { NameReadings.parse(it) }
        assertTrue("姓が少なすぎます：${d.familyCount}", d.familyCount > 10000)
        assertTrue("名が少なすぎます：${d.givenCount}", d.givenCount > 10000)
        assertEquals("ハシモト", d.guess("橋本")?.family)
        assertEquals("タナカ タロウ", d.guess("田中太郎")?.text)
        val lic = java.io.File("src/main/assets/${NameDict.LICENSE_ASSET}")
        assertTrue("ライセンス文が同梱されていません", lic.exists())
        val text = lic.readText()
        assertTrue(text.contains("Nara Institute of Science"))
        assertTrue(text.contains("NO WARRANTY"))
    }
}
