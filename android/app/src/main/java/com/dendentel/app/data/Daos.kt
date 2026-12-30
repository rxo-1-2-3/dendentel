package com.dendentel.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY name")
    fun observeAll(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups WHERE id = :id")
    suspend fun get(id: Long): GroupEntity?

    @Query("SELECT * FROM groups ORDER BY name")
    suspend fun all(): List<GroupEntity>

    @Insert
    suspend fun insert(group: GroupEntity): Long

    @Update
    suspend fun update(group: GroupEntity)

    @Query("DELETE FROM groups WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM group_members WHERE groupId = :groupId")
    suspend fun deleteMembersOf(groupId: Long)

    @Query("SELECT * FROM group_members")
    fun observeMembers(): Flow<List<GroupMember>>

    @Query("SELECT contactId FROM group_members WHERE groupId = :groupId")
    suspend fun memberIds(groupId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMember(member: GroupMember)

    /** まとめて追加する（10 万件の一括登録を速くするため・D-038）。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMembers(members: List<GroupMember>)

    @Query("DELETE FROM group_members WHERE groupId = :groupId AND contactId = :contactId")
    suspend fun removeMember(groupId: Long, contactId: Long)

    @Query("DELETE FROM group_members WHERE contactId IN (:contactIds)")
    suspend fun removeContacts(contactIds: List<Long>)
}

@Dao
interface ContactMetaDao {
    @Query("SELECT * FROM contact_meta")
    fun observeAll(): Flow<List<ContactMeta>>

    @Query("SELECT * FROM contact_meta")
    suspend fun all(): List<ContactMeta>

    @Query("SELECT * FROM contact_meta WHERE contactId = :contactId")
    suspend fun get(contactId: Long): ContactMeta?

    /** 1 人分（相手の詳細の画面でタグ・メモ・連絡許可を出す・D-040）。 */
    @Query("SELECT * FROM contact_meta WHERE contactId = :contactId")
    fun observe(contactId: Long): Flow<ContactMeta?>

    @Upsert
    suspend fun upsert(meta: ContactMeta)

    @Upsert
    suspend fun upsertAll(metas: List<ContactMeta>)

    @Query("DELETE FROM contact_meta WHERE contactId IN (:contactIds)")
    suspend fun deleteContacts(contactIds: List<Long>)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY name")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun get(id: Long): TemplateEntity?

    @Insert
    suspend fun insert(template: TemplateEntity): Long

    @Update
    suspend fun update(template: TemplateEntity)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ImportLayoutDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(l: ImportLayout)

    @Query("SELECT * FROM import_layouts WHERE id = :id")
    suspend fun get(id: String): ImportLayout?
}

@Dao
interface MailTemplateDao {
    @Query("SELECT * FROM mail_templates ORDER BY title")
    fun observeAll(): Flow<List<MailTemplate>>

    @Insert
    suspend fun insert(t: MailTemplate): Long

    @Update
    suspend fun update(t: MailTemplate)

    @Query("DELETE FROM mail_templates WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CallEventDao {
    @Query("SELECT * FROM call_events ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CallEvent>>

    /**
     * 番号ごとの一番新しい「結果」の記録（記録中・ダイヤル画面だけ・取消を除く）。
     * 次回の自動発信の対象外（現使・興味なし・除外のステータスなど）と、取り込んだステータスより新しい記録があるかを調べる。
     */
    @Query(
        "SELECT * FROM call_events WHERE result NOT IN ('PENDING', 'DIALER_OPENED', 'CANCELLED') AND startedAt = " +
            "(SELECT MAX(c2.startedAt) FROM call_events c2 WHERE c2.number = call_events.number AND c2.result NOT IN ('PENDING', 'DIALER_OPENED', 'CANCELLED'))"
    )
    fun observeLatestResults(): Flow<List<CallEvent>>

    /** 相手ごとの架電履歴：同じ連絡先、または同じ電話番号への記録（新しい順）。 */
    @Query("SELECT * FROM call_events WHERE (:contactId IS NOT NULL AND contactId = :contactId) OR number = :number ORDER BY startedAt DESC")
    fun observeByPerson(contactId: Long?, number: String): Flow<List<CallEvent>>

    @Query("SELECT * FROM call_events WHERE (:contactId IS NOT NULL AND contactId = :contactId) OR number = :number ORDER BY startedAt DESC")
    suspend fun byPerson(contactId: Long?, number: String): List<CallEvent>

    /**
     * 相手の詳細（D-040）：同じ連絡先、または電話番号が同じ記録（新しい順）。
     * 番号はハイフン・空白・括弧・点を除き、+81 を 0 にしてから比べる（keys は [com.dendentel.app.search.NumberSearch.digits] の形）。
     */
    @Query(
        "SELECT * FROM call_events WHERE (:contactId IS NOT NULL AND contactId = :contactId) OR " +
            "REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(number, '-', ''), ' ', ''), '(', ''), ')', ''), '.', ''), '+81', '0') IN (:keys) " +
            "ORDER BY startedAt DESC"
    )
    fun observeByContactOrKeys(contactId: Long?, keys: List<String>): Flow<List<CallEvent>>

    /** 記録に残っている番号（番号ごとに新しい記録の名前・番号検索で電話帳にない番号も探す・D-040）。 */
    @Query(
        "SELECT number, contactName AS name, contactId, MAX(startedAt) AS lastAt FROM call_events " +
            "WHERE number != '' GROUP BY number"
    )
    fun observeKnownNumbers(): Flow<List<KnownNumber>>

    /** 実際に連絡した記録（テスト・取消・ダイヤル画面だけを除く）。直近に連絡した人を飛ばす・取り込み時の照合に使う（D-029）。 */
    @Query("SELECT * FROM call_events WHERE direction = 'OUTGOING' AND method != 'TEST' AND result NOT IN ('CANCELLED', 'DIALER_OPENED')")
    fun observeRealContacts(): Flow<List<CallEvent>>

    @Query("SELECT * FROM call_events WHERE direction = 'OUTGOING' AND method != 'TEST' AND result NOT IN ('CANCELLED', 'DIALER_OPENED')")
    suspend fun realContacts(): List<CallEvent>

    /** 書き出し・シート反映用：発信の記録すべて（番号で前のリストの記録とつなぐ・D-029）。 */
    @Query("SELECT * FROM call_events WHERE direction = 'OUTGOING' ORDER BY startedAt")
    suspend fun allOutgoing(): List<CallEvent>

    /** 実際に発信した記録（回数を数える用）。 */
    @Query("SELECT * FROM call_events WHERE direction = 'OUTGOING' AND method = 'CALL'")
    suspend fun allRealCalls(): List<CallEvent>

    @Query("SELECT * FROM call_events WHERE startedAt >= :from AND startedAt < :to ORDER BY startedAt")
    suspend fun between(from: Long, to: Long): List<CallEvent>

    /** 書き出し用：その連絡先たちへの記録（古い順）。 */
    @Query("SELECT * FROM call_events WHERE contactId IN (:contactIds) ORDER BY startedAt")
    suspend fun byContacts(contactIds: List<Long>): List<CallEvent>

    @Query("SELECT * FROM call_events WHERE startedAt >= :from AND startedAt < :to ORDER BY startedAt")
    fun observeBetween(from: Long, to: Long): Flow<List<CallEvent>>

    @Query("SELECT COUNT(*) FROM call_events WHERE startedAt >= :from AND startedAt < :to AND method = :method")
    suspend fun countByMethod(from: Long, to: Long, method: String): Int

    @Insert
    suspend fun insert(event: CallEvent): Long

    @Query("SELECT * FROM call_events WHERE id = :id")
    suspend fun get(id: Long): CallEvent?

    @Update
    suspend fun update(event: CallEvent)
}

@Dao
interface MessageEventDao {
    @Query("SELECT * FROM message_events ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<MessageEvent>>

    @Query("SELECT COUNT(*) FROM message_events WHERE createdAt >= :from AND createdAt < :to AND actualMethod = :method")
    suspend fun countByActualMethod(from: Long, to: Long, method: String): Int

    /** 相手の詳細（D-040）：同じ連絡先、または電話番号が同じメッセージ（新しい順・番号の比べ方は通話と同じ）。 */
    @Query(
        "SELECT * FROM message_events WHERE (:contactId IS NOT NULL AND contactId = :contactId) OR " +
            "REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(number, '-', ''), ' ', ''), '(', ''), ')', ''), '.', ''), '+81', '0') IN (:keys) " +
            "ORDER BY createdAt DESC, id DESC"
    )
    fun observeByContactOrKeys(contactId: Long?, keys: List<String>): Flow<List<MessageEvent>>

    /** メッセージを送った番号（メールアドレスは除く・D-040）。 */
    @Query(
        "SELECT number, contactName AS name, contactId, MAX(createdAt) AS lastAt FROM message_events " +
            "WHERE number != '' AND instr(number, '@') = 0 GROUP BY number"
    )
    fun observeKnownNumbers(): Flow<List<KnownNumber>>

    /** SMS を実際に送った相手（書き出しの「LINE/SMS 連携状況」用・D-024）。 */
    @Query("SELECT DISTINCT contactId FROM message_events WHERE contactId IN (:contactIds) AND actualMethod = 'SMS' AND status = 'SENT'")
    suspend fun smsSentContacts(contactIds: List<Long>): List<Long>

    @Insert
    suspend fun insert(event: MessageEvent): Long

    @Update
    suspend fun update(event: MessageEvent)
}

@Dao
interface AuditDao {
    @Insert
    suspend fun insert(event: AuditEvent)

    @Query("SELECT * FROM audit_events ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AuditEvent>>

    /** 書き出し用（D-065）。 */
    @Query("SELECT * FROM audit_events ORDER BY at DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AuditEvent>

    @Query("SELECT COUNT(*) FROM audit_events")
    fun observeCount(): Flow<Int>
}

/** エラーの記録（D-065）。 */
@Dao
interface ErrorDao {
    @Insert
    suspend fun insert(event: ErrorEvent)

    @Query("SELECT * FROM error_events ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ErrorEvent>>

    @Query("SELECT * FROM error_events ORDER BY at DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<ErrorEvent>

    @Query("SELECT COUNT(*) FROM error_events")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM error_events")
    suspend fun clear()

    /** 古いものを捨てる（増えすぎないように）。 */
    @Query("DELETE FROM error_events WHERE at < :before")
    suspend fun deleteBefore(before: Long)

    @Query("SELECT COUNT(*) FROM error_events")
    suspend fun count(): Int

    /** 新しいものを [keep] 件だけ残して、あとは捨てる（D-068）。 */
    @Query("DELETE FROM error_events WHERE id NOT IN (SELECT id FROM error_events ORDER BY at DESC LIMIT :keep)")
    suspend fun trimTo(keep: Int)
}

@Dao
interface ImportDao {
    @Insert
    suspend fun insertAll(records: List<ImportRecord>)

    @Query("SELECT * FROM import_records WHERE batchId = :batchId")
    suspend fun byBatch(batchId: String): List<ImportRecord>

    @Query("DELETE FROM import_records WHERE batchId = :batchId")
    suspend fun deleteBatch(batchId: String)

    /** 電話帳から消えた連絡先の記録だけを消す（消えずに残ったものは記録を残し、もう一度取り消せるようにする）。 */
    @Query("DELETE FROM import_records WHERE rawContactId IN (:rawIds)")
    suspend fun deleteByRawIds(rawIds: List<Long>)

    @Query("SELECT rawContactId FROM import_records")
    suspend fun allRawIds(): List<Long>

    @Query("SELECT batchId, MIN(createdAt) AS createdAt, COUNT(*) AS count FROM import_records GROUP BY batchId ORDER BY createdAt DESC")
    fun observeBatches(): Flow<List<ImportBatchSummary>>
}

data class ImportBatchSummary(val batchId: String, val createdAt: Long, val count: Int)

@Dao
interface AppointmentDao {
    @Query("SELECT * FROM appointments ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Appointment>>

    @Query("SELECT * FROM appointments WHERE callEventId = :callEventId")
    suspend fun byCall(callEventId: Long): Appointment?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(a: Appointment): Long

    @Update
    suspend fun update(a: Appointment)

    @Query("DELETE FROM appointments WHERE id = :id")
    suspend fun delete(id: Long)

    /** アポイントの記録のメールが空欄のときだけ入れる（D-021）。 */
    @Query("UPDATE appointments SET email = :email WHERE contactId = :contactId AND email = ''")
    suspend fun fillEmailIfBlank(contactId: Long, email: String): Int
}

@Dao
interface CustomerProfileDao {
    @Query("SELECT * FROM customer_profiles")
    fun observeAll(): Flow<List<CustomerProfile>>

    @Query("SELECT * FROM customer_profiles")
    suspend fun all(): List<CustomerProfile>

    @Query("SELECT * FROM customer_profiles WHERE `key` = :key")
    suspend fun get(key: String): CustomerProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: CustomerProfile)
}

@Dao
interface AppContactDao {
    /** 登録した順（取り込んだ CSV / Excel の行の順・2026-12-03 ユーザー要望）。id は行の順に振られる。 */
    @Query("SELECT * FROM app_contacts ORDER BY id")
    suspend fun all(): List<AppContact>

    /**
     * 画面の一覧用：元の行（rawRow）を読まない（10 万件でもメモリを節約・D-038）。
     * rawRow は空になるので、この結果を update に使うときは rawRow を入れ直すこと。
     */
    @Query(
        "SELECT id, batchId, name, furigana, company, department, phones, emails, address, memo, createdAt, sheetStatus, extras, " +
            "'' AS rawRow, layoutId FROM app_contacts ORDER BY id"
    )
    suspend fun allSlim(): List<AppContact>

    /** 電話番号だけ（登録した順）。顧客ID の振り分けに使う。 */
    @Query("SELECT phones FROM app_contacts ORDER BY id")
    suspend fun phonesInOrder(): List<String>

    /** 電話番号の一部で探す（着信のときの名前表示用。10 万件を全部読まない）。 */
    @Query(
        "SELECT id, batchId, name, furigana, company, department, phones, emails, address, memo, createdAt, sheetStatus, extras, " +
            "'' AS rawRow, layoutId FROM app_contacts WHERE phones LIKE '%' || :digits || '%' ORDER BY id LIMIT 1000"
    )
    suspend fun findByPhonePart(digits: String): List<AppContact>

    /** 追加の項目が v0.9.9 までの読み戻せない形（区切りがない）の人（修復用・D-038）。 */
    @Query("SELECT * FROM app_contacts WHERE extras != '' AND instr(extras, char(30)) = 0 AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun brokenExtrasPage(afterId: Long, limit: Int): List<AppContact>

    @Query("UPDATE app_contacts SET extras = :extras WHERE id = :id")
    suspend fun setExtras(id: Long, extras: String)

    /** その一括登録の人を、id の順に limit 件ずつ（書き出し用）。 */
    @Query("SELECT * FROM app_contacts WHERE batchId = :batchId AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun byBatchPage(batchId: String, afterId: Long, limit: Int): List<AppContact>

    @Insert
    suspend fun insertAll(items: List<AppContact>): List<Long>

    @Query("DELETE FROM app_contacts WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>): Int

    @Query("SELECT id FROM app_contacts WHERE id IN (:ids)")
    suspend fun existing(ids: List<Long>): List<Long>

    @Query("SELECT * FROM app_contacts WHERE id = :id")
    suspend fun get(id: Long): AppContact?

    @androidx.room.Update
    suspend fun update(c: AppContact)

    @Query("SELECT * FROM app_contacts WHERE batchId = :batchId ORDER BY id")
    suspend fun byBatch(batchId: String): List<AppContact>

    /** メールが空欄のときだけ入れる（上書きしない・D-021）。更新した件数を返す。 */
    @Query("UPDATE app_contacts SET emails = :emails WHERE id = :id AND emails = ''")
    suspend fun fillEmailsIfBlank(id: Long, emails: String): Int
}

@Dao
interface ScheduledMessageDao {
    @Query("SELECT * FROM scheduled_messages ORDER BY scheduledAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ScheduledMessage>>

    @Query("SELECT * FROM scheduled_messages WHERE status = 'PENDING' ORDER BY scheduledAt, id")
    suspend fun pending(): List<ScheduledMessage>

    @Query("SELECT * FROM scheduled_messages WHERE id = :id")
    suspend fun get(id: Long): ScheduledMessage?

    @Insert
    suspend fun insertAll(items: List<ScheduledMessage>): List<Long>

    @Update
    suspend fun update(item: ScheduledMessage)

    /** 予約中のものだけを状態を変える（送信処理と取り消しが重なっても、送信済みを書き換えない）。 */
    @Query("UPDATE scheduled_messages SET status = :to, resultText = :text, doneAt = :at WHERE id = :id AND status = 'PENDING'")
    suspend fun changePending(id: Long, to: String, text: String, at: Long?): Int

    /** 最後に予約の送信を処理した時刻。 */
    @Query("SELECT MAX(doneAt) FROM scheduled_messages WHERE status IN ('SENT', 'TEST', 'FAILED', 'UNKNOWN')")
    suspend fun lastActivityAt(): Long?

    @Query("DELETE FROM scheduled_messages WHERE status NOT IN ('PENDING', 'SENDING')")
    suspend fun clearFinished(): Int
}

@Dao
interface CallbackDao {
    /** 一覧（片付いていないものを時刻の早い順に、済んだものを後ろに）。 */
    @Query("SELECT * FROM callbacks ORDER BY CASE WHEN status IN ('PENDING','NOTIFIED') THEN 0 ELSE 1 END, scheduledAt, id")
    fun observeAll(): Flow<List<CallbackReservation>>

    /** まだ片付いていないもの（予約中・お知らせ済み）。 */
    @Query("SELECT * FROM callbacks WHERE status IN ('PENDING','NOTIFIED') ORDER BY scheduledAt, id")
    suspend fun open(): List<CallbackReservation>

    @Query("SELECT COUNT(*) FROM callbacks WHERE status IN ('PENDING','NOTIFIED')")
    fun observeOpenCount(): Flow<Int>

    /** この相手に、まだ片付いていない予約があるか（二重予約を防ぐ）。 */
    @Query("SELECT * FROM callbacks WHERE number = :number AND status IN ('PENDING','NOTIFIED') ORDER BY scheduledAt LIMIT 1")
    suspend fun openFor(number: String): CallbackReservation?

    @Query("SELECT * FROM callbacks WHERE id = :id")
    suspend fun get(id: Long): CallbackReservation?

    @Insert
    suspend fun insert(item: CallbackReservation): Long

    @Update
    suspend fun update(item: CallbackReservation)

    /** 片付いていないものだけ状態を変える（通知の操作と画面の操作が重なっても、済んだものを戻さない）。 */
    @Query(
        "UPDATE callbacks SET status = :to, resultText = :text, doneAt = :at, updatedAt = :at " +
            "WHERE id = :id AND status IN ('PENDING','NOTIFIED')",
    )
    suspend fun changeOpen(id: Long, to: String, text: String, at: Long?): Int

    /** 知らせた印を付ける（予約中のものだけ）。 */
    @Query("UPDATE callbacks SET status = 'NOTIFIED', updatedAt = :at WHERE id = :id AND status = 'PENDING'")
    suspend fun markNotified(id: Long, at: Long): Int

    /** あと回しにする（時刻をずらす）。 */
    @Query(
        "UPDATE callbacks SET scheduledAt = :at, status = 'PENDING', snoozeCount = snoozeCount + 1, updatedAt = :now " +
            "WHERE id = :id AND status IN ('PENDING','NOTIFIED')",
    )
    suspend fun snooze(id: Long, at: Long, now: Long): Int

    @Query("DELETE FROM callbacks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM callbacks WHERE status NOT IN ('PENDING','NOTIFIED')")
    suspend fun clearFinished(): Int
}

@Dao
interface CustomerIdDao {
    @Query("SELECT * FROM customer_ids")
    fun observeAll(): Flow<List<CustomerIdEntry>>

    @Query("SELECT * FROM customer_ids")
    suspend fun all(): List<CustomerIdEntry>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<CustomerIdEntry>)
}

/** 日報（D-053）。 */
@Dao
interface ReportDao {
    @Query("SELECT * FROM report_entries WHERE day = :day ORDER BY section, position, id")
    fun observeDay(day: String): Flow<List<ReportEntry>>

    @Query("SELECT * FROM report_entries WHERE day = :day ORDER BY section, position, id")
    suspend fun day(day: String): List<ReportEntry>

    /** 消すまで残す（D-056）。日付をまたいで全部出す。 */
    @Query("SELECT * FROM report_entries ORDER BY day, section, position, id")
    fun observeAll(): Flow<List<ReportEntry>>

    @Query("SELECT * FROM report_entries ORDER BY day, section, position, id")
    suspend fun allRows(): List<ReportEntry>

    @Query("DELETE FROM report_entries")
    suspend fun clearAll()

    @Query("SELECT DISTINCT day FROM report_entries ORDER BY day DESC LIMIT 60")
    fun observeDays(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ReportEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<ReportEntry>)

    @Query("DELETE FROM report_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM report_entries WHERE day = :day")
    suspend fun clearDay(day: String)

    @Query("SELECT * FROM report_tags ORDER BY section, position, id")
    fun observeTags(): Flow<List<ReportTag>>

    @Query("SELECT COUNT(*) FROM report_tags")
    suspend fun tagCount(): Int

    /** いま入っているタグ（足すタグが重ならないか見るため・D-057）。 */
    @Query("SELECT * FROM report_tags ORDER BY section, position, id")
    suspend fun allTags(): List<ReportTag>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(tags: List<ReportTag>)

    @Query("DELETE FROM report_tags WHERE id = :id")
    suspend fun deleteTag(id: Long)

    /** 名前で消す（初期タグの入れ替え用・D-058）。書いた行の文字はそのまま。 */
    @Query("DELETE FROM report_tags WHERE section = :section AND label = :label")
    suspend fun deleteTagByLabel(section: String, label: String)
}

/** 取り込み 1 回分の記録（D-072）。 */
@Dao
interface ImportBatchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(batch: ImportBatch)

    @Query("SELECT * FROM import_batches WHERE batchId = :batchId")
    suspend fun byId(batchId: String): ImportBatch?

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ImportBatch>>

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC")
    suspend fun all(): List<ImportBatch>

    @Query("DELETE FROM import_batches WHERE batchId = :batchId")
    suspend fun delete(batchId: String)

    /** 実際に残っている連絡先の件数で数え直す（取り消しなどで減ったとき用）。 */
    @Query("UPDATE import_batches SET rowCount = (SELECT COUNT(*) FROM app_contacts WHERE app_contacts.batchId = import_batches.batchId) WHERE batchId = :batchId")
    suspend fun recount(batchId: String)
}

/** 見たことのあるインストールの一覧（D-072）。 */
@Dao
interface InstallDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(record: InstallRecord)

    @Query("SELECT * FROM install_records WHERE installId = :id")
    suspend fun byId(id: String): InstallRecord?

    @Query("SELECT * FROM install_records ORDER BY isSelf DESC, lastSeenAt DESC")
    fun observeAll(): Flow<List<InstallRecord>>

    @Query("SELECT * FROM install_records ORDER BY isSelf DESC, lastSeenAt DESC")
    suspend fun all(): List<InstallRecord>
}

/** SMS の転送ルール（D-074）。 */
@Dao
interface ForwardRuleDao {
    @Query("SELECT * FROM forward_rules ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<ForwardRule>>

    @Query("SELECT * FROM forward_rules ORDER BY sortOrder, id")
    suspend fun all(): List<ForwardRule>

    @Query("SELECT COUNT(*) FROM forward_rules WHERE enabled = 1")
    suspend fun enabledCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: ForwardRule): Long

    @Update
    suspend fun update(rule: ForwardRule)

    @Query("DELETE FROM forward_rules WHERE id = :id")
    suspend fun delete(id: Long)
}

/** 転送の記録（D-074）。 */
@Dao
interface ForwardLogDao {
    @Insert
    suspend fun put(entry: ForwardLogEntry)

    @Query("SELECT * FROM forward_log ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<ForwardLogEntry>>

    @Query("SELECT * FROM forward_log WHERE at >= :since ORDER BY at DESC")
    suspend fun since(since: Long): List<ForwardLogEntry>

    @Query("SELECT COUNT(*) FROM forward_log WHERE forwarded = 1 AND at >= :since")
    suspend fun forwardedSince(since: Long): Int

    @Query("DELETE FROM forward_log WHERE at < :before")
    suspend fun deleteBefore(before: Long)
}
