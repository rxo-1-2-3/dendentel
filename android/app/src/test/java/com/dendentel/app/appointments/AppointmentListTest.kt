package com.dendentel.app.appointments

import com.dendentel.app.contacts.Contact
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.CustomerProfile
import com.dendentel.app.data.YesNo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** アポイント一覧（2026-12-03 ユーザー要望）。架空のデータのみ使用。 */
class AppointmentListTest {

    private fun ev(t: Long, number: String, result: String, name: String = "") =
        CallEvent(callId = "c$t", startedAt = t, contactName = name, number = number, method = CallMethod.CALL, result = result)

    private val contacts = listOf(
        Contact(-1, "山田テスト", listOf("090-0000-0001")),
        Contact(-2, "鈴木テスト", listOf("09000000002")),
        Contact(-3, "佐藤テスト", listOf("09000000003"), sheetStatus = CallResult.APPOINTMENT,
            extras = listOf("担当営業" to "立花テスト", "他社利用" to "あり", "余力" to "300万", "信用・属性" to "信用取引なし", "メール/ライン" to "LINE登録済")),
        Contact(-4, "田中テスト", listOf("09000000004"), sheetStatus = CallResult.APPOINTMENT),
    )

    @Test
    fun listsCurrentAppointmentsNewestFirst() {
        val latest = listOf(
            ev(100, "+81 90-0000-0001", CallResult.APPOINTMENT),
            ev(200, "09000000002", CallResult.CONTRACTED),
            ev(300, "09000000004", CallResult.NOT_INTERESTED), // 取り込んだときはアポ成立でも、あとの結果が優先
            ev(400, "09099999999", CallResult.APPOINTMENT, "電話帳にない人"),
            ev(500, "09088888888", CallResult.NO_ANSWER),
        )
        val list = AppointmentList.build(contacts, latest)
        assertEquals(listOf("電話帳にない人", "鈴木テスト", "山田テスト", "佐藤テスト"), list.map { it.name })
        assertEquals("c:-1", list[2].key)
        assertEquals("n:09099999999", list[0].key)
        assertNull(list[3].lastAt) // 取り込んだステータスだけの人
    }

    @Test
    fun initialProfileComesFromImportedColumns() {
        val e = AppointmentList.build(contacts, emptyList()).first { it.name == "佐藤テスト" }
        val p = AppointmentList.initialProfile(e)
        assertEquals("立花テスト", p.salesRep)
        assertEquals(YesNo.YES, p.otherCompany)
        assertEquals(YesNo.NO, p.marginTrading)
        assertEquals("300万", p.budget)
        assertEquals(YesNo.YES, p.line)
    }

    @Test
    fun yesNoWords() {
        assertEquals(YesNo.YES, YesNo.parse("有"))
        assertEquals(YesNo.YES, YesNo.parse("あり"))
        assertEquals(YesNo.NO, YesNo.parse("なし"))
        assertEquals(YesNo.NO, YesNo.parse("未登録"))
        assertEquals(YesNo.NO, YesNo.parse("FALSE"))
        assertEquals("", YesNo.parse(""))
        assertEquals("", YesNo.parse("よくわからない"))
    }

    @Test
    fun exportTableUsesSavedProfile() {
        val list = AppointmentList.build(contacts, listOf(ev(100, "09000000001", CallResult.APPOINTMENT)))
        val saved = mapOf("c:-1" to CustomerProfile("c:-1", -1, "09000000001", salesRep = "担当X", otherCompany = YesNo.NO, holdings = "銘柄A\n銘柄B", budget = "100万", line = YesNo.YES))
        val t = AppointmentList.table(list, saved) { 3 }
        assertEquals(AppointmentList.HEADERS, t.rows[0].map { it.text })
        val row = t.rows.first { it[0].text == "山田テスト" }.map { it.text }
        assertEquals("アポ成立", row[4])
        assertEquals("3", row[6])
        assertEquals(listOf("担当X", YesNo.NO, "", "銘柄A\n銘柄B", "100万", YesNo.YES), row.subList(7, 13))
        assertTrue(t.rows.any { it[0].text == "佐藤テスト" })
    }

    @Test
    fun callbackAndExcludedLists() {
        val latest = listOf(
            ev(100, "09000000001", CallResult.NO_ANSWER).copy(memo = "夕方に"),
            ev(200, "09000000002", CallResult.CALLBACK),
            ev(300, "09000000004", CallResult.WRONG_NUMBER),
            ev(400, "09077777777", CallResult.NOT_INTERESTED, "電話帳にない人"),
            ev(500, "09066666666", CallResult.QUIT_STOCK),
        )
        val cb = AppointmentList.build(contacts, latest, AppointmentList.CALLBACK_STATUSES)
        assertEquals(listOf("鈴木テスト", "山田テスト"), cb.map { it.name })
        assertEquals("夕方に", cb[1].lastMemo)
        val ex = AppointmentList.build(contacts, latest, AppointmentList.EXCLUDED_STATUSES)
        assertEquals(listOf("09066666666", "電話帳にない人", "田中テスト"), ex.map { it.name })
        // 除外の言葉＝除外ユーザーのフォルダ（アポ成立・不在は入らない）
        assertTrue(CallResult.NOT_IN_SERVICE in AppointmentList.EXCLUDED_STATUSES)
        assertTrue(CallResult.HUNG_UP in AppointmentList.EXCLUDED_STATUSES)
        assertTrue(CallResult.APPOINTMENT !in AppointmentList.EXCLUDED_STATUSES)
        assertTrue(CallResult.NO_ANSWER !in AppointmentList.EXCLUDED_STATUSES)
        val t = AppointmentList.statusTable("不在", cb) { 2 }
        assertEquals(AppointmentList.STATUS_HEADERS, t.rows[0].map { it.text })
        assertEquals(listOf("山田テスト", "不在(留守)", "2", "夕方に"), t.rows[2].map { it.text }.let { listOf(it[0], it[4], it[6], it[7]) })
    }

    @Test
    fun countsRealCallsByContactOrNumber() {
        val calls = listOf(
            ev(1, "090-0000-0001", CallResult.NO_ANSWER).copy(contactId = -1),
            ev(2, "09000000001", CallResult.NO_ANSWER), // 連絡先 ID なし・同じ番号
            ev(3, "09000000001", CallResult.APPOINTMENT).copy(method = CallMethod.TEST), // テストは数えない
            ev(4, "09000000001", CallResult.APPOINTMENT).copy(method = CallMethod.DIAL), // ダイヤル画面だけは数えない
        )
        val e = AppointmentList.build(contacts, listOf(ev(5, "09000000001", CallResult.APPOINTMENT))).first { it.name == "山田テスト" }
        assertEquals(2, AppointmentList.callCounter(calls)(e))
    }

    @Test
    fun profileCarriesOverBySameNumberFromPreviousList() {
        val e = AppointmentList.Entry("c:200", 200, "山田", "", listOf("090-1111-2222"), emptyList(), CallResult.APPOINTMENT, null)
        val old = CustomerProfile(key = "c:100", contactId = 100, number = "09011112222", salesRep = "佐藤", updatedAt = 5)
        val other = CustomerProfile(key = "c:300", contactId = 300, number = "09099998888", salesRep = "鈴木", updatedAt = 9)
        val p = AppointmentList.profileFor(e, listOf(old, other).associateBy { it.key })
        assertEquals("佐藤", p?.salesRep)
        assertEquals("c:200", p?.key)
        val own = CustomerProfile(key = "c:200", contactId = 200, number = "09011112222", salesRep = "高橋", updatedAt = 1)
        assertEquals("高橋", AppointmentList.profileFor(e, listOf(old, own).associateBy { it.key })?.salesRep)
        assertNull(AppointmentList.profileFor(e.copy(numbers = listOf("08000000000")), mapOf(old.key to old)))
    }
}
