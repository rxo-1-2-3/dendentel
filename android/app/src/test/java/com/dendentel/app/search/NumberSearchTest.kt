package com.dendentel.app.search

import com.dendentel.app.contacts.Contact
import com.dendentel.app.data.KnownNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 番号検索（D-040）。架空の名前・番号のみ。 */
class NumberSearchTest {

    private val taro = Contact(1, "架空太郎", listOf("090-0000-0001", "03-0000-1234"))
    private val hanako = Contact(2, "架空花子", listOf("+81 80 0000 0002"))
    private val jiro = Contact(-3, "架空次郎", listOf("07000000001"), inApp = true)
    private val saburo = Contact(4, "架空三郎", listOf("0120-000-001"))
    private val index = NumberSearch.Index(listOf(taro, hanako, jiro, saburo))

    @Test
    fun digitsIgnoresSymbolsAndFullWidthAndCountryCode() {
        assertEquals("09000000001", NumberSearch.digits("090-0000-0001"))
        assertEquals("09000000001", NumberSearch.digits("０９０ー００００ー０００１"))
        assertEquals("08000000002", NumberSearch.digits("+81 80 0000 0002"))
        assertEquals("08000000002", NumberSearch.digits("+81 (0)80-0000-0002"))
        assertEquals("08000000002", NumberSearch.digits("＋８１ ８０ ００００ ０００２"))
        // 先頭が + でない 81 はそのまま（番号の途中の 81 と区別できないため）
        assertEquals("8180", NumberSearch.digits("8180"))
        assertEquals("", NumberSearch.digits("非通知"))
    }

    @Test
    fun numberQueryNeedsThreeDigitsAndOnlyNumberCharacters() {
        assertFalse(NumberSearch.isNumberQuery(""))
        assertFalse(NumberSearch.isNumberQuery("09"))
        assertFalse(NumberSearch.isNumberQuery("太郎090"))
        assertTrue(NumberSearch.isNumberQuery("090"))
        assertTrue(NumberSearch.isNumberQuery(" 090-0000 "))
        assertTrue(NumberSearch.isNumberQuery("+81 90"))
        assertTrue(NumberSearch.isNumberQuery("０９０"))
    }

    @Test
    fun exactMatchComesFirstThenPrefixSuffixAndPart() {
        val r = NumberSearch.search(index, "0001")
        // 末尾が 0001：太郎（090-0000-0001）・次郎（07000000001）。途中：三郎（0120000001 は「0001」を末尾に含む）
        assertEquals(3, r.total)
        assertTrue(r.hits.all { it.match == NumberSearch.Match.SUFFIX })

        val exact = NumberSearch.search(index, "090-0000-0001")
        assertEquals(1, exact.total)
        assertEquals("架空太郎", exact.hits.single().name)
        assertEquals(NumberSearch.Match.EXACT, exact.hits.single().match)
        assertEquals("090-0000-0001", exact.hits.single().number)

        val mixed = NumberSearch.search(index, "0000")
        val order = mixed.hits.map { it.name to it.match }
        // どの番号も途中か末尾に 0000 を含む。先頭一致はない。三郎（0120000001）は途中
        assertEquals(4, mixed.total)
        assertEquals(NumberSearch.Match.PART, order.last().second)
    }

    @Test
    fun prefixMatchAndCountryCodeQuery() {
        val r = NumberSearch.search(index, "080")
        assertEquals(listOf("架空花子"), r.hits.map { it.name })
        assertEquals(NumberSearch.Match.PREFIX, r.hits.single().match)
        // +81 で入れても 0 始まりの番号と同じ
        val plus = NumberSearch.search(index, "+81 80-0000-0002")
        assertEquals(NumberSearch.Match.EXACT, plus.hits.single().match)
    }

    @Test
    fun personWithTwoMatchingNumbersAppearsOnceWithBestMatch() {
        val two = Contact(9, "架空二番", listOf("090-1111-2222", "090-1111-2223"))
        val idx = NumberSearch.Index(listOf(two))
        val r = NumberSearch.search(idx, "09011112223")
        assertEquals(1, r.total)
        assertEquals(NumberSearch.Match.EXACT, r.hits.single().match)
        assertEquals("090-1111-2223", r.hits.single().number)
        assertEquals(1, NumberSearch.search(idx, "0901111").total)
    }

    @Test
    fun numbersOnlyInRecordsAreFoundButNotDuplicated() {
        val known = listOf(
            KnownNumber("09099990000", "ダイヤル入力", null, 100),
            KnownNumber("090-9999-0000", "ダイヤル入力（新）", null, 200),
            // 電話帳の太郎と同じ番号の記録は出さない
            KnownNumber("09000000001", "架空太郎", 1, 300),
        )
        val r = NumberSearch.search(index, "090", known)
        assertEquals(listOf("架空太郎", "ダイヤル入力（新）"), r.hits.map { it.name })
        assertNull(r.hits[1].contact)
        assertEquals(2, r.total)
    }

    @Test
    fun limitKeepsTotal() {
        val many = (1..500).map { Contact(it.toLong(), "架空$it", listOf("090%08d".format(it))) }
        val r = NumberSearch.search(NumberSearch.Index(many), "090", limit = 100)
        assertEquals(500, r.total)
        assertEquals(100, r.hits.size)
        assertTrue(r.truncated)
    }

    @Test
    fun shortQueryFindsNothing() {
        assertEquals(0, NumberSearch.search(index, "09").total)
        assertEquals(0, NumberSearch.search(index, "架空").total)
    }

    @Test
    fun findExactAndMatchingIds() {
        assertEquals("架空花子", NumberSearch.findExact(index, "080-0000-0002")?.displayName)
        assertNull(NumberSearch.findExact(index, "0800000000"))
        assertEquals(setOf(1L, -3L), NumberSearch.matchingContactIds(index, "00000001"))
        assertEquals(listOf(1L), NumberSearch.exactContactIds(index, listOf("09000000001")))
    }

    /** 10 万件（アプリ内保存の上限・D-038）でも、索引は 1 回作れば入力のたびに速く探せる。時間は目安として出すだけ。 */
    @Test
    fun hundredThousandContacts() {
        val n = 100_000
        val list = (1..n).map { i -> Contact(-i.toLong(), "架空$i", listOf("090-%04d-%04d".format(i / 10_000, i % 10_000))) }
        val t0 = System.nanoTime()
        val idx = NumberSearch.Index(list)
        val built = (System.nanoTime() - t0) / 1_000_000
        val t1 = System.nanoTime()
        val exact = NumberSearch.search(idx, "090-0005-4321")
        val tail = NumberSearch.search(idx, "4321")
        val wide = NumberSearch.search(idx, "090")
        val searched = (System.nanoTime() - t1) / 1_000_000
        println("番号検索 10 万件: 索引 ${built}ms・3 回の検索 ${searched}ms")
        assertEquals("架空54321", exact.hits.first().name)
        assertEquals(NumberSearch.Match.EXACT, exact.hits.first().match)
        // 末尾が 4321：各 1 万件ごとに 1 人（10 人）。途中に 4321 がある人（090-0004-321x）も 10 人
        assertEquals(10, tail.hits.count { it.match == NumberSearch.Match.SUFFIX })
        assertEquals(20, tail.total)
        assertEquals(NumberSearch.Match.SUFFIX, tail.hits.first().match)
        assertEquals(n, wide.total)
        assertEquals(NumberSearch.DEFAULT_LIMIT, wide.hits.size)
    }
}
