package com.dendentel.app.report

import com.dendentel.app.report.DailyReport.Entry
import com.dendentel.app.report.DailyReport.Section
import com.dendentel.app.report.DailyReport.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 日報の組み立て（D-053）の単体テスト。 */
class DailyReportTest {

    @Test
    fun buildsTheReportInTheShapeTheUserWrites() {
        val out = DailyReport.render(
            header = "12/14",
            entries = mapOf(
                Section.APPO to listOf(Entry("山田", listOf(Tag("エルメ登録済")))),
                Section.CONTRACT to listOf(Entry("佐藤", listOf(Tag("入金")))),
                Section.CURRENT to listOf(
                    Entry("鈴木", listOf(Tag("14時に電話"), Tag("営業立花"))),
                    Entry("高橋", listOf(Tag("不在"))),
                ),
            ),
        )
        assertEquals(
            """
            12/14

            【アポ📞】
            山田様　エルメ登録済

            【契約🤝】
            佐藤様　入金

            【現客】
            鈴木様　14時に電話　営業立花
            高橋様　不在
            """.trimIndent() + "\n",
            out,
        )
    }

    @Test
    fun addsTheHonorificButNotTwice() {
        assertEquals("山田様", DailyReport.honorific("山田"))
        assertEquals("山田様", DailyReport.honorific("山田様"))
        assertEquals("山田さん", DailyReport.honorific("山田さん"))
        assertEquals("", DailyReport.honorific("  "))
    }

    @Test
    fun nestsATagInsideAnother() {
        // 「　「　」」＝ 親「子」
        val e = Entry("田中", listOf(Tag("◯日午前中→営業〇〇が対応", "15日・立花")))
        assertEquals("田中様　◯日午前中→営業〇〇が対応「15日・立花」", e.text)
    }

    @Test
    fun putsSeveralTagsOnOneLine() {
        // 何時に電話 → 担当
        val e = Entry("鈴木", listOf(Tag("16時に電話"), Tag("営業立花")))
        assertEquals("鈴木様　16時に電話　営業立花", e.text)
    }

    @Test
    fun aRowWithNoTagsIsJustTheName() {
        assertEquals("佐藤様", Entry("佐藤").text)
    }

    @Test
    fun dropsRowsWithoutAName() {
        val out = DailyReport.render(
            header = "12/14",
            entries = mapOf(Section.APPO to listOf(Entry(""), Entry("山田"))),
            includeEmptySections = false,
        )
        assertEquals("12/14\n\n【アポ📞】\n山田様\n", out)
    }

    @Test
    fun keepsEmptySectionsByDefaultAndCanDropThem() {
        val withEmpty = DailyReport.render("12/14", emptyMap())
        assertTrue(withEmpty.contains("【アポ📞】"))
        assertTrue(withEmpty.contains("【契約🤝】"))
        assertTrue(withEmpty.contains("【現客】"))
        assertEquals("12/14\n", DailyReport.render("12/14", emptyMap(), includeEmptySections = false))
    }

    @Test
    fun keepsTheSectionOrder() {
        val out = DailyReport.render(
            header = "",
            entries = mapOf(
                Section.CURRENT to listOf(Entry("あ")),
                Section.APPO to listOf(Entry("い")),
                Section.CONTRACT to listOf(Entry("う")),
            ),
        )
        assertTrue(out.indexOf("【アポ📞】") < out.indexOf("【契約🤝】"))
        assertTrue(out.indexOf("【契約🤝】") < out.indexOf("【現客】"))
    }

    @Test
    fun savesAndReadsBackTheTags() {
        val tags = listOf(Tag("不在"), Tag("再度クロージング", "来週火曜"))
        val raw = DailyReport.encodeTags(tags)
        assertEquals(tags, DailyReport.decodeTags(raw))
        // 本文に出てこない文字で区切る（画面にゴミが出ないこと）
        assertTrue(raw.contains("不在"))
        assertTrue(DailyReport.decodeTags("").isEmpty())
    }

    @Test
    fun dropsBlankTagsWhenSaving() {
        assertEquals("", DailyReport.encodeTags(listOf(Tag("  "))))
        assertEquals(listOf(Tag("不在")), DailyReport.decodeTags(DailyReport.encodeTags(listOf(Tag("不在"), Tag("")))))
    }

    @Test
    fun theDefaultTagsAreTheOnesTheUserAskedFor() {
        assertEquals(listOf("エルメ未登録", "エルメ登録済"), DailyReport.DEFAULT_TAGS[Section.APPO])
        assertEquals(listOf("未入金", "入金"), DailyReport.DEFAULT_TAGS[Section.CONTRACT])
        val current = DailyReport.DEFAULT_TAGS.getValue(Section.CURRENT)
        assertEquals(10, current.size)
        assertTrue("不在" in current)
        assertTrue("利益確約済み" in current)
        assertTrue("◯日午前中→営業〇〇が対応" in current)
    }

    @Test
    fun sectionKeysNeverChangeBecauseTheyAreSaved() {
        assertEquals(listOf("appo", "contract", "current"), Section.entries.map { it.key })
        assertEquals(Section.APPO, Section.of("appo"))
        assertEquals(null, Section.of("nope"))
    }
}
