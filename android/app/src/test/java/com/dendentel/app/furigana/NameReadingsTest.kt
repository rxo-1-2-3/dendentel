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
        # counts	テスト用
        s	橋本	ハシモト
        s	田中	タナカ
        s	新谷	シンタニ
        s	森	モリ
        s	川	カワ
        g	太郎	タロウ
        g	雷汰	ライタ
        g	仁	ジン
        g	美	ミ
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
        assertEquals("ハシモト（予想・一部）", p.label)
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
