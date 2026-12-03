package com.dendentel.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/*
 * 端末内 DB のテーブル（database_catalog.md の TBL 案に対応）。[設計案] スキーマは M2 で確定予定。
 * 電話番号は常に String で保持する（先頭ゼロ欠落防止）。
 */

/** TBL-03 groups */
@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** グループ別テンプレート（TBL-07）。未設定は null。 */
    val templateId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** 一括登録を 100 件ずつに分けて自動で作ったグループなら、その一括登録の ID（D-015）。手で作ったグループは null。 */
    val importBatchId: String? = null,
)

/** TBL-04 group_members（端末連絡先 ID × グループ） */
@Entity(tableName = "group_members", primaryKeys = ["groupId", "contactId"])
data class GroupMember(
    val groupId: Long,
    val contactId: Long,
)

/**
 * 連絡先ごとのアプリ独自情報。TBL-13 consents（連絡許可/拒否リスト）とお気に入り・メモ・タグを保持。
 * 自動発信・自動送信の対象は consent = ALLOWED の連絡先のみ。
 */
@Entity(tableName = "contact_meta")
data class ContactMeta(
    @PrimaryKey val contactId: Long,
    val consent: String = Consent.UNKNOWN,
    val favorite: Boolean = false,
    val memo: String = "",
    val tags: String = "",
)

object Consent {
    const val ALLOWED = "ALLOWED"   // 連絡許可あり（自動処理の対象にできる）
    const val UNKNOWN = "UNKNOWN"   // 未確認（自動処理の対象外）
    const val DENIED = "DENIED"     // 拒否・連絡停止希望（全ての発信・送信の対象外）
}

/** TBL-07 templates */
@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** メールのテンプレート（タイトル・件名・本文。2026-12-02 ユーザー要望 v0.7.2）。{名前} {会社} を差し込める。 */
@Entity(tableName = "mail_templates")
data class MailTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String = "",
    val body: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

/** TBL-05 call_events */
@Entity(tableName = "call_events")
data class CallEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 一意の通話 ID（UUID）。日次集計の重複排除に使う。 */
    val callId: String,
    val sessionId: String? = null,
    val direction: String = Direction.OUTGOING,
    val startedAt: Long,
    val endedAt: Long? = null,
    val contactId: Long? = null,
    val contactName: String,
    val number: String,
    val lineLabel: String = "",
    val device: String = "",
    /** TEST（テストモード・未発信）/ DIAL（ダイヤル画面を開いただけ）/ CALL（直接発信） */
    val method: String,
    val result: String = CallResult.PENDING,
    val durationSec: Int? = null,
    val memo: String = "",
    /** 自動発信でグループを選んで発信したときのグループ（履歴に表示する）。グループ名は発信時点の名前。 */
    val groupId: Long? = null,
    val groupName: String? = null,
)

object Direction {
    const val OUTGOING = "OUTGOING"
    const val INCOMING = "INCOMING"
}

object CallMethod {
    const val TEST = "TEST"
    const val DIAL = "DIAL"
    const val CALL = "CALL"
}

object CallResult {
    const val PENDING = "PENDING"
    const val ANSWERED = "ANSWERED"
    const val NO_ANSWER = "NO_ANSWER"
    const val BUSY = "BUSY"
    const val REJECTED = "REJECTED"
    const val FAILED = "FAILED"
    const val UNKNOWN = "UNKNOWN"
    const val CANCELLED = "CANCELLED"
    /** アポイントが取れた（応答ありに含める）。履歴の「アポイント」に顧客情報と詳細メモを残す。 */
    const val APPOINTMENT = "APPOINTMENT"
    /** 現使：「現在使われておりません」（番号が使われていない）。応答には含めない（2026-12-02 ユーザー要望）。 */
    const val NOT_IN_SERVICE = "NOT_IN_SERVICE"
    /** 興味なし（相手と話せたが興味がない。応答に含める・2026-12-03 ユーザー要望）。 */
    const val NOT_INTERESTED = "NOT_INTERESTED"
    /** 株やめた（相手が株の取引をやめた。応答に含める・2026-12-03 ユーザー要望）。 */
    const val QUIT_STOCK = "QUIT_STOCK"
    /** ダイヤル画面を開いただけ（実際に発信したかはアプリでは分からない） */
    const val DIALER_OPENED = "DIALER_OPENED"

    /** 通話後に選べる結果タグ（自動発信の結果入力・履歴の結果入力で共通。並びは画面の表示順）。 */
    val CHOICES = listOf(APPOINTMENT, ANSWERED, NOT_INTERESTED, QUIT_STOCK, NO_ANSWER, NOT_IN_SERVICE, BUSY, REJECTED, FAILED, UNKNOWN)

    /** 「応答あり」に数える結果（相手と話せたもの）。 */
    val ANSWERED_RESULTS = setOf(ANSWERED, APPOINTMENT, NOT_INTERESTED, QUIT_STOCK)

    /**
     * 最後の結果がこれらの番号は、次回から自動発信の対象外（値は除外理由の表示）。履歴で結果を直せば対象に戻る。
     * 現使：2026-12-02 ユーザー指示。興味なし・株やめた：2026-12-03 追加（対象外にするかはユーザー確認中・おすすめ案で実装）。
     */
    val EXCLUDE_NEXT = linkedMapOf(
        NOT_IN_SERVICE to "現使（現在使われておりません）",
        NOT_INTERESTED to "興味なし",
        QUIT_STOCK to "株やめた",
    )
}

/** TBL-06 message_events。予定方式と実方式を分けて保存する。 */
@Entity(tableName = "message_events")
data class MessageEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val messageId: String,
    val sessionId: String? = null,
    val contactId: Long? = null,
    val contactName: String,
    val number: String,
    /** 予定方式（現状は SMS のみ。RCS は未対応）。 */
    val plannedMethod: String,
    /** 実方式：SMS / TEST（テストモード・未送信）/ UNKNOWN（取得不能） */
    val actualMethod: String,
    /** TEST / SENT / FAILED / UNKNOWN */
    val status: String,
    val createdAt: Long,
    val body: String,
    val lineLabel: String = "",
    val errorCode: String? = null,
)

object MessageMethod {
    const val SMS = "SMS"
    const val RCS = "RCS"
    const val TEST = "TEST"
    const val UNKNOWN = "UNKNOWN"
    /** メール（端末のメールアプリに宛先・件名・本文を入れて開く。送信は利用者の操作・v0.7.1）。number 欄にメールアドレスを入れる。 */
    const val EMAIL = "EMAIL"
}

object MessageStatus {
    const val TEST = "TEST"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
    const val UNKNOWN = "UNKNOWN"
    /** メールアプリを開いた（送ったかどうかはこのアプリでは分からない）。 */
    const val OPENED = "OPENED"
}

/** TBL-14 audit_events（端末内の監査ログ）。個人情報は最小限にする。 */
@Entity(tableName = "audit_events")
data class AuditEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long = System.currentTimeMillis(),
    val action: String,
    val detail: String = "",
)

/** 一括登録で作成した端末の連絡先（取り消し用）。 */
@Entity(tableName = "import_records")
data class ImportRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: String,
    val rawContactId: Long,
    val displayName: String,
    val createdAt: Long,
)

/**
 * アポイントが取れたお客さん（2026-12-02 ユーザー要望）。通話結果「アポイント」で自動で作り、履歴の「アポイント」から編集する。
 * アプリの中だけに保存する（端末の電話帳は変更しない）。
 */
@Entity(tableName = "appointments", indices = [androidx.room.Index(value = ["callEventId"], unique = true)])
data class Appointment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** もとになった通話記録（手で追加したときは null）。 */
    val callEventId: Long? = null,
    val contactId: Long? = null,
    val name: String,
    val number: String,
    val company: String = "",
    /** 担当者・部署・役職など */
    val person: String = "",
    val email: String = "",
    val address: String = "",
    /** アポイントの日時（自由入力。例：12/05 14:00） */
    val scheduledAt: String = "",
    /** 場所・方法（訪問・オンラインなど） */
    val place: String = "",
    /** 詳細メモ */
    val detail: String = "",
    val groupName: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * アプリの中だけに保存した連絡先（CSV / Excel の一括登録分・2026-12-02 ユーザー選択 D-016）。
 * 端末の電話帳・Google には保存しないので、他のアプリからは見えない。
 * 画面・自動発信・グループ・連絡許可では、連絡先 ID を「-id」（負の数）として端末の連絡先と区別する。
 */
@Entity(tableName = "app_contacts", indices = [androidx.room.Index(value = ["batchId"])])
data class AppContact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: String,
    val name: String,
    val furigana: String = "",
    val company: String = "",
    val department: String = "",
    /** 電話番号（改行区切り） */
    val phones: String = "",
    /** メール（改行区切り） */
    val emails: String = "",
    val address: String = "",
    val memo: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)
