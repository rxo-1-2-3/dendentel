package com.dendentel.app.export

import com.dendentel.app.data.AppContact
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Google 連絡先とのやりとり（D-069）。
 * 列の並びがずれると Google 側で中身が入れ違いになるので、そこを厚く見る。
 */
class GoogleContactsTest {

    private fun contact(
        name: String = "架空 太郎",
        furigana: String = "カクウ タロウ",
        company: String = "架空商事",
        department: String = "営業部",
        phones: String = "0X0-0000-0001",
        emails: String = "",
        address: String = "",
        memo: String = "",
    ) = AppContact(
        id = 1, batchId = "b1", name = name, furigana = furigana, company = company,
        department = department, phones = phones, emails = emails, address = address, memo = memo,
    )

    private fun cell(row: List<String>, header: String) = row[GoogleContacts.HEADERS.indexOf(header)]

    // ---- 列の並び ----

    @Test
    fun hasEveryColumnGoogleExpects() {
        val h = GoogleContacts.HEADERS
        assertEquals("先頭は Name", "Name", h.first())
        assertTrue(h.contains("Family Name Yomi"))
        assertTrue(h.contains("Group Membership"))
        assertTrue(h.contains("Phone 9 - Value"))
        assertTrue(h.contains("Address 3 - Extended Address"))
        assertTrue(h.contains("Organization 1 - Job Description"))
        assertTrue(h.contains("Relation 15 - Value"))
        assertTrue(h.contains("Website 5 - Value"))
        assertTrue(h.contains("Event 2 - Value"))
        assertEquals("末尾は Custom Field 1 - Value", "Custom Field 1 - Value", h.last())
        assertEquals("列が重なっている", h.size, h.distinct().size)
    }

    @Test
    fun everyRowHasTheSameLengthAsTheHeader() {
        val row = GoogleContacts.row(contact())
        assertEquals(GoogleContacts.HEADERS.size, row.size)
        // 空の相手でも長さは変わらない
        assertEquals(GoogleContacts.HEADERS.size, GoogleContacts.row(contact(name = "", phones = "")).size)
    }

    // ---- 当てはめ ----

    @Test
    fun splitsTheNameIntoFamilyAndGiven() {
        val row = GoogleContacts.row(contact(name = "架空 太郎"))
        assertEquals("架空 太郎", cell(row, "Name"))
        assertEquals("架空", cell(row, "Family Name"))
        assertEquals("太郎", cell(row, "Given Name"))
    }

    @Test
    fun handlesNamesWithoutASpace() {
        val (family, given) = GoogleContacts.splitName("架空太郎")
        assertEquals("架空太郎", family)
        assertEquals("", given)
        assertEquals("" to "", GoogleContacts.splitName("   "))
    }

    @Test
    fun splitsTheReadingTheSameWay() {
        val row = GoogleContacts.row(contact(furigana = "カクウ タロウ"))
        assertEquals("カクウ タロウ", cell(row, "Yomi Name"))
        assertEquals("カクウ", cell(row, "Family Name Yomi"))
        assertEquals("タロウ", cell(row, "Given Name Yomi"))
    }

    @Test
    fun putsTheCompanyAndDepartmentUnderOrganization() {
        val row = GoogleContacts.row(contact())
        assertEquals("架空商事", cell(row, "Organization 1 - Name"))
        assertEquals("営業部", cell(row, "Organization 1 - Department"))
        assertEquals("Work", cell(row, "Organization 1 - Type"))
    }

    @Test
    fun spreadsSeveralPhonesAcrossTheSlots() {
        val row = GoogleContacts.row(contact(phones = "0X0-0000-0001\n090-0000-0002\n0X0-0000-0003"))
        assertEquals("0X0-0000-0001", cell(row, "Phone 1 - Value"))
        assertEquals("090-0000-0002", cell(row, "Phone 2 - Value"))
        assertEquals("0X0-0000-0003", cell(row, "Phone 3 - Value"))
        assertEquals("携帯は Mobile にする", "Mobile", cell(row, "Phone 2 - Type"))
        assertEquals("Main", cell(row, "Phone 1 - Type"))
    }

    @Test
    fun stopsAtTheNumberOfSlotsGoogleHas() {
        val many = (1..20).joinToString("\n") { "0X0-0000-%04d".format(it) }
        val row = GoogleContacts.row(contact(phones = many))
        assertEquals(GoogleContacts.HEADERS.size, row.size)
        assertTrue(cell(row, "Phone 9 - Value").isNotBlank())
    }

    @Test
    fun putsTheMailsAndTheRest() {
        val row = GoogleContacts.row(
            contact(emails = "a@example.com\nb@example.com", address = "東京都架空区 1-2-3", memo = "めも"),
            groupName = "テスト顧客",
            customerNo = 42,
        )
        assertEquals("a@example.com", cell(row, "E-mail 1 - Value"))
        assertEquals("b@example.com", cell(row, "E-mail 2 - Value"))
        assertEquals("東京都架空区 1-2-3", cell(row, "Address 1 - Formatted"))
        assertEquals("めも", cell(row, "Notes"))
        assertEquals("テスト顧客", cell(row, "Group Membership"))
        assertEquals("顧客ID", cell(row, "Custom Field 1 - Type"))
        assertEquals("42", cell(row, "Custom Field 1 - Value"))
    }

    @Test
    fun leavesColumnsWeDoNotHaveEmpty() {
        val row = GoogleContacts.row(contact())
        assertEquals("", cell(row, "Birthday"))
        assertEquals("", cell(row, "Gender"))
        assertEquals("", cell(row, "Relation 1 - Value"))
        assertEquals("", cell(row, "Website 1 - Value"))
    }

    // ---- 読み込み ----

    @Test
    fun readsACsvThatGoogleProduced() {
        val headers = listOf("Name", "Family Name", "Given Name", "Organization 1 - Name", "Phone 1 - Value", "E-mail 1 - Value", "Notes")
        val got = GoogleContacts.parse(headers, listOf("架空 花子", "架空", "花子", "架空工業", "0X0-0000-0009", "h@example.com", "備考"))
        assertEquals("架空 花子", got.name)
        assertEquals("架空工業", got.company)
        assertEquals(listOf("0X0-0000-0009"), got.phones)
        assertEquals(listOf("h@example.com"), got.emails)
        assertEquals("備考", got.memo)
        assertTrue(got.usable)
    }

    @Test
    fun buildsTheNameFromFamilyAndGivenWhenNameIsEmpty() {
        val got = GoogleContacts.parse(listOf("Name", "Family Name", "Given Name"), listOf("", "架空", "次郎"))
        assertEquals("架空 次郎", got.name)
    }

    @Test
    fun acceptsTheDashVariantsFoundInDocuments() {
        // 資料では「–」で書かれていることがあるので、どちらでも受け取る
        val got = GoogleContacts.parse(listOf("Name", "Phone 1 – Value"), listOf("架空 三郎", "0X0-0000-0003"))
        assertEquals(listOf("0X0-0000-0003"), got.phones)
    }

    @Test
    fun buildsTheAddressFromThePartsWhenThereIsNoFormattedOne() {
        val headers = listOf("Name", "Address 1 - Postal Code", "Address 1 - Region", "Address 1 - City", "Address 1 - Street")
        val got = GoogleContacts.parse(headers, listOf("架空 四郎", "000-0000", "東京都", "架空区", "1-2-3"))
        assertEquals("000-0000 東京都 架空区 1-2-3", got.address)
    }

    @Test
    fun recognisesGoogleHeaders() {
        assertTrue(GoogleContacts.looksLikeGoogle(listOf("Name", "Phone 1 - Value")))
        assertTrue(GoogleContacts.looksLikeGoogle(listOf("Family Name", "Phone 1 – Value")))
        assertFalse(GoogleContacts.looksLikeGoogle(listOf("氏名", "電話番号")))
    }

    @Test
    fun ignoresRowsThatAreShorterThanTheHeader() {
        val got = GoogleContacts.parse(listOf("Name", "Family Name", "Phone 1 - Value"), listOf("架空 五郎"))
        assertEquals("架空 五郎", got.name)
        assertTrue(got.phones.isEmpty())
    }

    @Test
    fun marksRowsWithNothingUsable() {
        assertFalse(GoogleContacts.parse(listOf("Name", "Notes"), listOf("", "メモだけ")).usable)
    }

    // ---- グループ（D-072） ----

    @Test
    fun eachPersonGetsTheirOwnHundredGroupEvenThoughTheBatchIsTheSame() {
        // 一括登録 250 件を 100 件ずつに分けた形。3 つとも同じ importBatchId を持つ
        val groups = listOf(
            GroupEntity(id = 11, name = "一括 001〜100", importBatchId = "b1"),
            GroupEntity(id = 12, name = "一括 101〜200", importBatchId = "b1"),
            GroupEntity(id = 13, name = "一括 201〜250", importBatchId = "b1"),
        )
        val members = (1L..250L).map { GroupMember(groupId = 11 + (it - 1) / 100, contactId = -it) }
        val people = (1L..250L).map { contact(name = "架空 $it").copy(id = it) }

        val names = GoogleContacts.groupNames(groups, members)
        val lines = GoogleContacts.csv(people, groupOf = { names[it.id].orEmpty() }).trimEnd().split("\r\n").drop(1)

        assertEquals(250, lines.size)
        assertEquals(100, lines.count { it.contains("\"一括 001〜100\"") })
        assertEquals(100, lines.count { it.contains("\"一括 101〜200\"") })
        assertEquals(50, lines.count { it.contains("\"一括 201〜250\"") })
        assertEquals("一括 001〜100", names[100L])
        assertEquals("一括 101〜200", names[101L])
        assertEquals("一括 201〜250", names[250L])
    }

    @Test
    fun joinsSeveralGroupsTheWayGoogleDoes() {
        val groups = listOf(
            GroupEntity(id = 2, name = "見込み客"),
            GroupEntity(id = 1, name = "一括 001〜100", importBatchId = "b1"),
        )
        val names = GoogleContacts.groupNames(groups, listOf(GroupMember(2, -5), GroupMember(1, -5)))
        assertEquals("一括 001〜100 ::: 見込み客", names[5L])
    }

    @Test
    fun leavesTheGroupOutWhenThereIsNone() {
        val groups = listOf(GroupEntity(id = 1, name = "見込み客"))
        // 端末の電話帳の人（正の ID）と、消えたグループ（9）の所属は使わない
        val names = GoogleContacts.groupNames(groups, listOf(GroupMember(1, 7), GroupMember(9, -7)))
        assertTrue(names.isEmpty())
        assertEquals("", cell(GoogleContacts.row(contact(), names[7L].orEmpty()), "Group Membership"))
    }

    // ---- 書き出した中身 ----

    @Test
    fun writesAHeaderLineAndOneLinePerPerson() {
        val csv = GoogleContacts.csv(listOf(contact(), contact(name = "架空 花子")))
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(3, lines.size)
        assertTrue("表計算が文字化けしないよう BOM を付ける", csv.startsWith("\uFEFF"))
        assertTrue(lines[0].contains("Name"))
        assertTrue(lines[0].contains("Custom Field 1 - Value"))
    }

    @Test
    fun namesTheFileSoItIsObviousWhatItIs() {
        assertEquals("google_contacts_20261228_0900.csv", GoogleContacts.fileName("20261228_0900"))
    }
}
