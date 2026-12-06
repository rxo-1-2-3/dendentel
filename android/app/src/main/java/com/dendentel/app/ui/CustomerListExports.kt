package com.dendentel.app.ui

import com.dendentel.app.AppContainer
import com.dendentel.app.appointments.AppointmentList
import com.dendentel.app.contacts.ContactOrder
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.export.TableFormats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** 書き出せるお客さんの一覧（2026-12-03 ユーザー要望）。状態＝アプリの一番新しい結果（なければ取り込んだステータス）。 */
enum class CustomerList(val label: String, val baseName: String, val statuses: Set<String>) {
    APPOINTMENT("アポイント顧客一覧", "アポイント顧客一覧", AppointmentList.STATUSES),
    CALLBACK("不在・再度TEL の一覧", "不在_再度TEL一覧", AppointmentList.CALLBACK_STATUSES),
    EXCLUDED("自動発信から除外した人の一覧", "自動発信除外一覧", AppointmentList.EXCLUDED_STATUSES),
}

/** 一覧の表を作る（連絡先・記録を読み、数千件でも画面を止めないよう別のスレッドで組み立てる）。 */
suspend fun customerListTable(container: AppContainer, kind: CustomerList): TableFormats.Table {
    if (container.contacts.state.value !is ContactsStore.State.Loaded) container.contacts.refresh()
    val contacts = (container.contacts.state.value as? ContactsStore.State.Loaded)?.contacts.orEmpty()
    val latest = container.db.calls().observeLatestResults().first()
    val calls = container.db.calls().allRealCalls()
    val customerIds = container.db.customerIds().all().associate { it.numberKey to it.customerNo }
    val profiles = if (kind == CustomerList.APPOINTMENT) container.db.customerProfiles().all().associateBy { it.key } else emptyMap()
    return withContext(Dispatchers.Default) {
        val ordered = ContactOrder.sort(contacts, container.settings.current.sortByName)
        val entries = AppointmentList.build(ordered, latest, kind.statuses)
        val counter = AppointmentList.callCounter(calls)
        if (kind == CustomerList.APPOINTMENT) AppointmentList.table(entries, profiles, customerIds = customerIds, callCount = counter)
        else AppointmentList.statusTable(kind.label, entries, customerIds = customerIds, callCount = counter)
    }
}
