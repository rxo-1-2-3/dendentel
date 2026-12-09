package com.dendentel.app.customers

import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.CustomerIdEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 顧客ID の保存（D-030）。振り分けは [CustomerIds]。同時に 2 か所から振っても番号が重ならないよう 1 つずつ行う。 */
class CustomerIdStore(private val db: AppDatabase) {
    /** 番号 → 顧客ID（画面用）。 */
    fun observeMap(): Flow<Map<String, Int>> =
        db.customerIds().observeAll().map { list -> list.associate { it.numberKey to it.customerNo } }

    /** people：1 人ごとの電話番号。まだ顧客ID のない番号に振る。戻り値は新しく覚えた番号の数。 */
    suspend fun ensure(people: List<List<String>>): Int = lock.withLock {
        val existing = db.customerIds().all().associate { it.numberKey to it.customerNo }
        val a = CustomerIds.assign(people, existing)
        if (a.added.isNotEmpty()) {
            val now = System.currentTimeMillis()
            db.customerIds().insertAll(a.added.map { (k, no) -> CustomerIdEntry(k, no, now) })
        }
        a.added.size
    }

    /** 起動時：前から入っているリストの人（登録順）と、電話した記録の番号にも振る（番号は変えない）。 */
    suspend fun backfill(): Int {
        // 電話番号だけを読む（10 万件でも連絡先の全項目を読まない・D-038）。並びは登録した順（id の順）
        val people = db.appContacts().phonesInOrder().map { p ->
            p.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { com.dendentel.app.contacts.ContactMerger.normalize(it) }
        }
        val called = db.calls().allOutgoing().sortedBy { it.id }.map { listOf(it.number) }
        return ensure(people + called)
    }

    companion object {
        private val lock = Mutex()
    }
}
