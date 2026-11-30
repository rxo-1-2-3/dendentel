package com.dendentel.app.consent

import androidx.room.withTransaction
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta

/**
 * 連絡許可のまとめて変更（2026-11-30 ユーザー要望：一括登録した数千件を 1 件ずつ変えられない）。
 * - 利用者が確認画面で承認したときだけ呼ぶ。自動処理の「連絡許可チェック」自体は変えない。
 * - 「拒否（DENIED）」の連絡先はまとめて変更しない（連絡停止の希望を上書きしないため）。個別に変更する。
 */
object ConsentBulk {
    /** 変更した件数を返す。 */
    suspend fun set(db: AppDatabase, contactIds: Collection<Long>, consent: String): Int {
        var changed = 0
        // 数千件でも速く終わるよう、500 件ずつ 1 つのトランザクションで書き込む
        contactIds.distinct().chunked(500).forEach { part ->
            db.withTransaction {
                part.forEach { id ->
                    val meta = db.contactMeta().get(id) ?: ContactMeta(contactId = id)
                    if (meta.consent != Consent.DENIED && meta.consent != consent) {
                        db.contactMeta().upsert(meta.copy(consent = consent))
                        changed++
                    }
                }
            }
        }
        return changed
    }
}
