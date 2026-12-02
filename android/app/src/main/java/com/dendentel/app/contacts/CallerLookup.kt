package com.dendentel.app.contacts

import com.dendentel.app.automation.AutomationPolicy

/**
 * 着信した電話番号から、アプリの中に保存した連絡先を探す（Android 非依存・単体テスト対象）。
 * 比較は数字だけにし、+81 表記は 0 始まりとして同じ番号とみなす（例：+81 90-0000-0001 と 090-0000-0001）。
 */
object CallerLookup {
    fun key(number: String): String = AutomationPolicy.toDomestic(ContactMerger.normalize(number))

    /** 見つからない・番号が空（非通知など）のときは null。複数ある場合は先に並んでいるほう。 */
    fun find(contacts: List<Contact>, incoming: String?): Contact? {
        val k = key(incoming.orEmpty())
        if (k.length < 3) return null
        return contacts.firstOrNull { c -> c.phoneNumbers.any { key(it) == k } }
    }
}
