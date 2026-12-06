package com.dendentel.app.messaging

import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.data.MessageEvent

/**
 * 相手ごとのメッセージ履歴（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-028）。
 * 履歴のメッセージで人をタップしたとき、その人に送った SMS・MMS・メールを 1 回ずつ新しい順に並べる。
 * 同じ人：同じ連絡先、または同じ電話番号（ハイフン・+81 の違いは同じとみなす）・同じメールアドレス。
 */
object PersonMessages {
    data class Entry(
        /** 何回目か（いちばん古いものが 1 回目）。 */
        val nth: Int,
        val event: MessageEvent,
    )

    private fun key(raw: String): String {
        val t = raw.trim()
        return if ('@' in t) t.lowercase() else AutomationPolicy.toDomestic(ContactMerger.normalize(t))
    }

    fun sameTarget(a: MessageEvent, contactId: Long?, number: String): Boolean {
        if (contactId != null && a.contactId == contactId) return true
        val k = key(number)
        return k.isNotEmpty() && key(a.number) == k
    }

    /** person にした記録と同じ相手のメッセージ（新しい順・何回目かつき）。 */
    fun of(all: List<MessageEvent>, person: MessageEvent): List<Entry> {
        val mine = all.filter { sameTarget(it, person.contactId, person.number) }.sortedWith(compareBy({ it.createdAt }, { it.id }))
        return mine.mapIndexed { i, e -> Entry(i + 1, e) }.reversed()
    }
}
