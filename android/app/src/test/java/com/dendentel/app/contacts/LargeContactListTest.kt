package com.dendentel.app.contacts

import com.dendentel.app.data.AppContact
import com.dendentel.app.data.Packed
import com.dendentel.app.importer.LargeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 10 万件のアプリ内の連絡先を一覧に読み込むとき（D-038）。架空のデータのみ使用。 */
class LargeContactListTest {

    @Test
    fun packedPairsRoundTrip() {
        // v0.9.9 までは区切りが消えて読み戻せなかった（追加の項目が画面に出なかった）
        val pairs = listOf("余力・予算" to "300万", "他社利用状況" to "あり")
        assertEquals(pairs, Packed.unpairs(Packed.pairs(pairs)))
        assertTrue(Packed.hasPairSeparator(Packed.pairs(pairs)))
        assertFalse(Packed.hasPairSeparator("余力 300万"))
        assertEquals(emptyList<Pair<String, String>>(), Packed.unpairs(Packed.pairs(emptyList())))
    }

    @Test
    fun packedPairsBehaveLikeAList() {
        val pairs = listOf("余力" to "300万", "他社利用" to "あり", "空欄" to "")
        val packed = PackedPairs.of(Packed.pairs(pairs))
        assertEquals(pairs, packed)
        assertEquals(packed, pairs)
        assertEquals(pairs.hashCode(), packed.hashCode())
        assertEquals(3, packed.size)
        assertEquals("他社利用" to "あり", packed[1])
        assertEquals(pairs.map { it.first }, packed.map { it.first })
        assertTrue(packed.contains("余力" to "300万"))
        assertTrue(PackedPairs.of("").isEmpty())
        assertEquals(emptyList<Pair<String, String>>(), PackedPairs.of(""))
        assertNotEquals(packed, PackedPairs.of(Packed.pairs(pairs.take(2))))
        // 画面用の要約も今までどおり
        val c = AppContacts.toContact(AppContact(id = 1, batchId = "b", name = "山田", extras = Packed.pairs(pairs)))
        assertEquals("余力：300万・他社利用：あり・空欄：", AppContacts.summary(c))
        assertEquals(c, c.copy(extras = pairs))
    }

    private fun usedMb(): Long {
        repeat(3) { System.gc(); Thread.sleep(50) }
        val r = Runtime.getRuntime()
        return (r.totalMemory() - r.freeMemory()) / 1024 / 1024
    }

    /** DB から読む形（allSlim：元の行 rawRow は読まない）の 10 万人を、画面用の連絡先にする（元の行は手放す）。 */
    private fun loadContacts(n: Int): List<Contact> {
        val header = LargeSample.header
        val rows = (0 until n).map { i ->
            val r = LargeSample.row(i)
            AppContact(
                id = (i + 1).toLong(), batchId = "b", name = String(r[1].toCharArray()), furigana = String(r[2].toCharArray()),
                company = String(r[14].toCharArray()), phones = r[3].filter { it.isDigit() }, emails = String(r[4].toCharArray()), sheetStatus = "",
                extras = Packed.pairs(header.indices.filter { r[it].isNotEmpty() && it !in setOf(1, 2, 3, 4, 14) }.map { header[it] to r[it] }),
                rawRow = "", layoutId = "x",
            )
        }
        return rows.map(AppContacts::toContact)
    }

    @Test
    fun hundredThousandContactsFitInMemory() {
        val n = 100_000
        val before = usedMb()
        val t0 = System.nanoTime()
        val contacts = loadContacts(n)
        val ms = (System.nanoTime() - t0) / 1_000_000
        val retained = usedMb() - before
        println("10万件の連絡先：読み込み・変換 ${ms} ms、一覧がメモリに残す量 約 ${retained} MB")
        assertEquals(n, contacts.size)
        assertTrue("一覧のメモリが多すぎる：$retained MB", retained < 80)
        // 追加の項目は読み戻せる
        assertEquals("架電チェック", contacts[0].extras.first().first)

        // 名前順の並べ替え（鍵を先に作る方法）が、collator で 1 つずつ比べたときと同じ順になる
        val sample = contacts.take(5000).shuffled(kotlin.random.Random(1))
        val collator = java.text.Collator.getInstance(java.util.Locale.JAPANESE)
        val expected = sample.sortedWith { a, b -> collator.compare(ContactOrder.sortKey(a), ContactOrder.sortKey(b)) }
        assertEquals(expected.map { it.id }, ContactOrder.sort(sample, byName = true).map { it.id })
        val t1 = System.nanoTime()
        val sorted = ContactOrder.sort(contacts, byName = true)
        println("10万件の名前順：${(System.nanoTime() - t1) / 1_000_000} ms")
        assertEquals(n, sorted.size)
        assertFalse(sorted === contacts)
    }
}
