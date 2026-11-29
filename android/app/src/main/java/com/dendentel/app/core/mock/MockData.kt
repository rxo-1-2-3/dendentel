package com.dendentel.app.core.mock

import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.entity.CallEvent
import com.dendentel.app.data.entity.Contact
import com.dendentel.app.data.entity.PhoneNumber

/**
 * テスト用データ（モック）。**実データと明確に区別**する。
 * 通話履歴は実発着信ではなく、画面確認用のダミー（isMock=true）。実電話番号ではない。
 */
object MockData {

    /** 初回起動時、DBが空ならサンプル投入。 */
    suspend fun seedIfEmpty(db: AppDatabase) {
        val contactDao = db.contactDao()
        if (contactDao.count() > 0) return

        val samples = listOf(
            Triple("山田 太郎", "ヤマダタロウ", "0007000001"),
            Triple("佐藤 花子", "サトウハナコ", "0007000002"),
            Triple("テスト 三郎", "テストサブロウ", "0007000003"),
        )
        val ids = mutableListOf<Long>()
        for ((name, kana, num) in samples) {
            val id = contactDao.insert(
                Contact(displayName = name, phoneticName = kana, company = "（サンプル）", isFavorite = name.startsWith("山田")),
            )
            // 0007... は実在番号ではないテスト用表記
            contactDao.insertNumber(PhoneNumber(contactId = id, number = num))
            ids.add(id)
        }

        // モック通話履歴（isMock=true）。実発着信ではない。
        val callDao = db.callEventDao()
        val now = System.currentTimeMillis()
        callDao.insert(CallEvent(contactId = ids[0], number = "0007000001", direction = "OUT", startedAt = now - 3_600_000, endedAt = now - 3_590_000, result = "ANSWERED", durationSec = 120, isMock = true))
        callDao.insert(CallEvent(contactId = ids[1], number = "0007000002", direction = "OUT", startedAt = now - 7_200_000, endedAt = now - 7_200_000, result = "MISSED", durationSec = 0, isMock = true))
        callDao.insert(CallEvent(contactId = ids[2], number = "0007000003", direction = "IN", startedAt = now - 1_800_000, endedAt = now - 1_750_000, result = "ANSWERED", durationSec = 50, isMock = true))
    }
}
