package com.dendentel.app.consent

import com.dendentel.app.contacts.Contact
import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta

/**
 * 「未確認」の連絡先をまとめて確認するための抽出（Android 非依存・単体テスト対象）。
 * - 対象は連絡許可が「未確認」（設定なしを含む）で、電話番号がある連絡先。
 * - 「拒否」「連絡許可」の連絡先は出さない（拒否は一括で変えない）。
 */
object ConsentReview {
    fun candidates(
        contacts: List<Contact>,
        metas: Map<Long, ContactMeta>,
        query: String = "",
        groupMemberIds: Set<Long>? = null,
    ): List<Contact> =
        ContactMerger.filter(contacts, query)
            .filter { (metas[it.id]?.consent ?: Consent.UNKNOWN) == Consent.UNKNOWN }
            .filter { it.phoneNumbers.isNotEmpty() }
            .filter { groupMemberIds == null || it.id in groupMemberIds }

    fun unknownCount(contacts: List<Contact>, metas: Map<Long, ContactMeta>): Int = candidates(contacts, metas).size
}
