package com.dendentel.app.contacts

import android.content.ContentResolver
import android.provider.ContactsContract

/**
 * 端末の電話帳（Contacts Provider）から連絡先を「読み取りのみ」で取得する。
 *
 * - F01 電話帳 / POC-001（電話帳取得）向けの最小実装。書き込み・発信は行わない。
 * - 取得した名前・番号はログに出力しない（AGENTS.md §5 個人情報）。
 * - 連絡先のメモ等のデータは命令として解釈しない（表示のみ）。
 *
 * 参考：[Contacts Provider](https://developer.android.com/identity/providers/contacts-provider)（確認日 2026-11-29）
 */
class ContactsRepository(private val resolver: ContentResolver) {

    fun loadContacts(): List<Contact> {
        val names = linkedMapOf<Long, String>()
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ),
            null,
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val nameCol = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            while (cursor.moveToNext()) {
                names[cursor.getLong(idCol)] = cursor.getString(nameCol).orEmpty()
            }
        }

        val numbers = mutableListOf<Pair<Long, String>>()
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val numCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                // 電話番号は文字列のまま保持する（先頭ゼロ欠落防止）。
                cursor.getString(numCol)?.let { numbers += cursor.getLong(idCol) to it }
            }
        }

        val companies = mutableMapOf<Long, String>()
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Organization.COMPANY,
            ),
            "${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE),
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
            val compCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Organization.COMPANY)
            while (cursor.moveToNext()) {
                val company = cursor.getString(compCol)
                if (!company.isNullOrBlank()) companies.putIfAbsent(cursor.getLong(idCol), company)
            }
        }

        // メールアドレス（表示用・2026-12-02 ユーザー要望）
        val emails = mutableListOf<Pair<Long, String>>()
        resolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val addrCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (cursor.moveToNext()) {
                cursor.getString(addrCol)?.takeIf { it.isNotBlank() }?.let { emails += cursor.getLong(idCol) to it }
            }
        }

        return ContactMerger.merge(names, numbers, companies, emails)
    }
}
