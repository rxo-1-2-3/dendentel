package com.dendentel.app.export

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/**
 * 表を PDF にする（A4 横・見出しは各ページに繰り返す）。Android の PdfDocument を使う（端末だけで作る・通信しない）。
 * 参考：[PdfDocument](https://developer.android.com/reference/android/graphics/pdf/PdfDocument)（確認日 2026-12-03）
 * 長い値は列の幅で切り、改行は「 / 」にする（全文は xlsx・CSV で確認する）。
 */
object PdfTableWriter : TableFormats.PdfRenderer {
    private const val PAGE_W = 842 // A4 横（ポイント）
    private const val PAGE_H = 595
    private const val MARGIN = 28f

    override fun render(table: TableFormats.Table, out: OutputStream) {
        val doc = PdfDocument()
        try {
            val rows = table.rows.map { r -> r.map { c -> c.text.replace(Regex("\\r?\\n"), " / ") } }
            val cols = rows.maxOfOrNull { it.size } ?: 0
            val size = when {
                cols > 16 -> 6f
                cols > 10 -> 7.5f
                else -> 9f
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size }
            val bold = Paint(paint).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            val titlePaint = Paint(bold).apply { textSize = 13f }
            val line = Paint().apply { strokeWidth = 0.4f; color = 0xFF999999.toInt() }
            val usable = PAGE_W - MARGIN * 2
            // 列の幅：中身の長さに合わせる（1 列の上限あり）
            val want = (0 until cols).map { i -> rows.take(200).maxOfOrNull { r -> paint.measureText(r.getOrNull(i).orEmpty()) }?.coerceIn(size * 2, usable / 3) ?: size * 2 }
            val scale = if (want.sum() > usable) usable / want.sum() else 1f
            val widths = want.map { it * scale }
            val rowH = size * 1.6f
            fun fit(s: String, w: Float, p: Paint): String {
                if (p.measureText(s) <= w - 2) return s
                var t = s
                while (t.isNotEmpty() && p.measureText("$t…") > w - 2) t = t.dropLast(1)
                return "$t…"
            }
            val header = rows.firstOrNull().orEmpty()
            val body = rows.drop(1)
            var index = 0
            var pageNo = 0
            do {
                pageNo++
                val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                val c = page.canvas
                var y = MARGIN + 13f
                c.drawText(fit(table.title, usable, titlePaint), MARGIN, y, titlePaint)
                y += 10f
                fun drawRow(r: List<String>, p: Paint) {
                    y += rowH
                    var x = MARGIN
                    widths.forEachIndexed { i, w ->
                        c.drawText(fit(r.getOrNull(i).orEmpty(), w, p), x + 1, y - rowH * 0.3f, p)
                        x += w
                    }
                    c.drawLine(MARGIN, y, MARGIN + widths.sum(), y, line)
                }
                drawRow(header, bold)
                while (index < body.size && y + rowH < PAGE_H - MARGIN) {
                    drawRow(body[index], paint)
                    index++
                }
                c.drawText("$pageNo", PAGE_W - MARGIN, PAGE_H - MARGIN / 2, paint)
                doc.finishPage(page)
            } while (index < body.size)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
