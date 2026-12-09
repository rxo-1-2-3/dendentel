package com.dendentel.app.template

import org.junit.Assert.assertEquals
import org.junit.Test

class TemplateRendererTest {
    @Test
    fun rendersPlaceholders() {
        val r = TemplateRenderer.render("{会社} {名前}様 お電話しました。", "山田 太郎", "サンプル株式会社")
        assertEquals(TemplateRenderer.Result.Ok("サンプル株式会社 山田 太郎様 お電話しました。"), r)
    }

    @Test
    fun missingValueStops() {
        val r = TemplateRenderer.render("{会社} {名前}様", "山田", "  ")
        assertEquals(TemplateRenderer.Result.Missing(listOf("{会社}")), r)
    }

    @Test
    fun unusedPlaceholderDoesNotMatter() {
        assertEquals(TemplateRenderer.Result.Ok("こんにちは"), TemplateRenderer.render("こんにちは", "", ""))
    }

    @Test
    fun contactDataIsNotInterpreted() {
        // 連絡先の値に差し込み記号が含まれていても再展開しない
        val r = TemplateRenderer.render("{名前}様", "{会社}", "X社")
        assertEquals(TemplateRenderer.Result.Ok("{会社}様"), r)
    }

    @Test
    fun renderMail_subjectAndBody() {
        val ok = TemplateRenderer.renderMail("{会社} {名前}様 お打ち合わせの件", "{名前}様\n本日はありがとうございました。", "山田", "サンプル社")
        org.junit.Assert.assertEquals(
            TemplateRenderer.MailResult.Ok("サンプル社 山田様 お打ち合わせの件", "山田様\n本日はありがとうございました。"),
            ok,
        )
        val missing = TemplateRenderer.renderMail("{会社} 御中", "{名前}様", "山田", "")
        org.junit.Assert.assertEquals(TemplateRenderer.MailResult.Missing(listOf("{会社}")), missing)
    }

    @Test
    fun insertsTheNextPromise() {
        // {予定}：結果入力で入れた「次回の約束」が入る（D-034）
        val r = TemplateRenderer.render("{名前}様 {予定} にお電話します。", "テスト太郎", "", "12/11 14:00")
        assertEquals("テスト太郎様 12/11 14:00 にお電話します。", (r as TemplateRenderer.Result.Ok).text)
        // 空のままなら送らない（欠損時停止）
        val m = TemplateRenderer.render("{予定} にお電話します。", "テスト太郎", "", "")
        assertEquals(listOf("{予定}"), (m as TemplateRenderer.Result.Missing).keys)
        // {予定} を使わないテンプレートは今までどおり
        val keep = TemplateRenderer.render("{名前}様 先ほどお電話しました。", "テスト太郎", "")
        assertEquals("テスト太郎様 先ほどお電話しました。", (keep as TemplateRenderer.Result.Ok).text)
    }
}
