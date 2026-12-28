package com.dendentel.app.contacts

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 連絡先の読み込み（D-070）。
 *
 * **なぜこの検査が要るか**：実機で「CSV で取り込んで全員発信許可にしたのに、発信に一人も出てこない」
 * という報告があった。原因は、端末の電話帳の許可が無いと読み込み自体を走らせず、
 * **アプリの中に取り込んだ連絡先まで 0 件**になっていたこと。
 * 取り込んだ分はアプリの中にあり、その許可は要らない。
 */
class ContactsStoreTest {

    private fun person(id: Long, name: String, number: String, inApp: Boolean = false) =
        Contact(id = id, displayName = name, phoneNumbers = listOf(number), inApp = inApp)

    /** アプリに取り込んだ分（ID はマイナス）。 */
    private val imported = listOf(
        person(-1, "架空 太郎", "0X0-0000-0001", inApp = true),
        person(-2, "架空 花子", "0X0-0000-0002", inApp = true),
    )

    @Test
    fun keepsTheImportedContactsWhenTheDeviceBookCannotBeRead() {
        val store = ContactsStore(
            repository = null,
            appContacts = { imported },
            deviceContacts = { throw SecurityException("許可なし") },
        )
        runBlocking { store.refresh() }
        val state = store.state.value
        assertTrue("読み込みに失敗した扱いにしてはいけない", state is ContactsStore.State.Loaded)
        assertEquals(
            "許可が無くても、取り込んだ分は出す",
            listOf("架空 太郎", "架空 花子"),
            (state as ContactsStore.State.Loaded).contacts.map { it.displayName },
        )
    }

    @Test
    fun putsTheDeviceContactsFirstAndTheImportedOnesAfter() {
        val store = ContactsStore(
            repository = null,
            appContacts = { imported },
            deviceContacts = { listOf(person(1, "端末 一郎", "0X0-0000-0100")) },
        )
        runBlocking { store.refresh() }
        val got = (store.state.value as ContactsStore.State.Loaded).contacts
        assertEquals(listOf("端末 一郎", "架空 太郎", "架空 花子"), got.map { it.displayName })
    }

    @Test
    fun loadsNothingQuietlyWhenThereIsNothingAnywhere() {
        val store = ContactsStore(
            repository = null,
            appContacts = { emptyList() },
            deviceContacts = { throw SecurityException("許可なし") },
        )
        runBlocking { store.refresh() }
        val state = store.state.value
        assertTrue(state is ContactsStore.State.Loaded)
        assertTrue((state as ContactsStore.State.Loaded).contacts.isEmpty())
    }

    @Test
    fun treatsOtherFailuresAsAFailure() {
        // 許可が無いのと、本当に読めないのは分けて扱う
        val store = ContactsStore(
            repository = null,
            appContacts = { error("データベースが壊れている") },
            deviceContacts = { emptyList() },
        )
        runBlocking { store.refresh() }
        assertTrue(store.state.value is ContactsStore.State.Failed)
    }

    @Test
    fun theImportedOnesAreMarkedAsInApp() {
        val store = ContactsStore(
            repository = null,
            appContacts = { imported },
            deviceContacts = { emptyList() },
        )
        runBlocking { store.refresh() }
        val got = (store.state.value as ContactsStore.State.Loaded).contacts
        assertTrue("取り込んだ分には印が要る", got.all { it.inApp })
        assertTrue("取り込んだ分の ID はマイナス", got.all { it.id < 0 })
    }
}
