package com.dendentel.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * 端末内 DB のテーブル（database_catalog.md の TBL 案に対応）。[設計案] スキーマは M2 で確定予定。
 * 電話番号は常に String で保持する（先頭ゼロ欠落防止）。
 */

/**
 * 記録（通話・メッセージ）に残っている番号と名前（番号検索で、電話帳にない番号も探すため・D-040）。
 * テーブルではなく、集計の結果を受け取る入れ物。
 */
data class KnownNumber(
    val number: String,
    val name: String,
    val contactId: Long?,
    val lastAt: Long,
)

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
    /**
     * 人が直したフリガナ（2026-12-09 ユーザー要望 D-037）。
     * 端末の電話帳は書き換えず、このアプリの中だけに持つ。空なら「直していない」。
     * 表示の優先順位：これ ＞ 取り込んだフリガナ列・端末の電話帳のフリガナ ＞ 辞書からの予想。
     */
    val furigana: String = "",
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
    /** 資金無し（相手と話せたが投資の資金がない。応答に含める・2026-12-05 ユーザー要望 D-028）。 */
    const val NO_FUNDS = "NO_FUNDS"
    /** ダイヤル画面を開いただけ（実際に発信したかはアプリでは分からない） */
    const val DIALER_OPENED = "DIALER_OPENED"

    // スプレッドシートのステータスに合わせて追加（2026-12-03 ユーザー指示 D-024）
    /** 再度TEL（もう一度かける。見込み客）。 */
    const val CALLBACK = "CALLBACK"
    /** 直留守（呼び出さずにすぐ留守番電話）。 */
    const val VOICEMAIL_DIRECT = "VOICEMAIL_DIRECT"
    /** 番違（番号違い）。 */
    const val WRONG_NUMBER = "WRONG_NUMBER"
    /** ガチャ切り（出てすぐ切られた）。 */
    const val HUNG_UP = "HUNG_UP"
    /** 要注意。 */
    const val CAUTION = "CAUTION"
    /** 契約者（重要顧客）。 */
    const val CONTRACTED = "CONTRACTED"

    /**
     * 通話後に選べる結果タグ（自動発信の結果入力・履歴の結果入力で共通。並びは画面の表示順）。
     * 前半はスプレッドシートのステータスと同じ言葉、後半（応答・株やめた・話中・失敗・不明）はアプリ独自のタグ（D-024）。
     */
    val CHOICES = listOf(
        APPOINTMENT, CALLBACK, NO_ANSWER, VOICEMAIL_DIRECT, NOT_IN_SERVICE, WRONG_NUMBER, REJECTED, HUNG_UP, NOT_INTERESTED, CAUTION, CONTRACTED,
        ANSWERED, QUIT_STOCK, NO_FUNDS, BUSY, FAILED, UNKNOWN,
    )

    /**
     * 通話中に選ぶときに最初に出すタグ（D-046）。小窓が高くなりすぎないよう 8 個だけ。
     * `[未確定]` どれをよく使うかはユーザーに確認して入れ替える。小窓の「ほかのタグも出す」で全部出せる。
     */
    val SHORTLIST = listOf(APPOINTMENT, CALLBACK, NO_ANSWER, NOT_IN_SERVICE, REJECTED, NOT_INTERESTED, CAUTION, ANSWERED)

    /** 「応答あり」に数える結果（相手と話せたもの）。 */
    val ANSWERED_RESULTS = setOf(ANSWERED, APPOINTMENT, NOT_INTERESTED, QUIT_STOCK, NO_FUNDS, CALLBACK, WRONG_NUMBER, HUNG_UP, CAUTION, CONTRACTED)

    /**
     * 最後の結果がこれらの番号は、次回から自動発信の対象外（値は除外理由の表示）。履歴で結果を直せば対象に戻る。
     * 現使：2026-12-02 ユーザー指示。興味なし・株やめた：D-023。資金無し：D-028（設計案・興味なしと同じ扱い）。要注意・直留守・番違・着拒・ガチャ切り：シートの「別フォルダ」（D-024）。
     * アポ成立・契約者：重要顧客は自動発信しない（D-024 設計案）。
     */
    val EXCLUDE_NEXT = linkedMapOf(
        NOT_IN_SERVICE to "現使（現在使われておりません）",
        NOT_INTERESTED to "興味なし",
        QUIT_STOCK to "株やめた",
        NO_FUNDS to "資金無し",
        CAUTION to "要注意",
        VOICEMAIL_DIRECT to "直留守",
        WRONG_NUMBER to "番違",
        REJECTED to "着拒",
        HUNG_UP to "ガチャ切り",
        APPOINTMENT to "重要顧客（アポ成立）",
        CONTRACTED to "重要顧客（契約者）",
    )
}

/**
 * スプレッドシートのステータス（2026-12-03 ユーザー指示 D-024）。Android 非依存・単体テスト対象。
 * 表示・書き出しはシートの言葉。取り込み時は多少の表記ゆれ（全角半角・空白・「不在」だけ など）も読む。
 */
object SheetStatus {
    /** 結果コード → 表示する言葉（シートの言葉。アプリ独自のタグはそのまま）。 */
    fun label(code: String): String = when (code) {
        CallResult.APPOINTMENT -> "アポ成立"
        CallResult.CALLBACK -> "再度TEL"
        CallResult.NO_ANSWER -> "不在(留守)"
        CallResult.VOICEMAIL_DIRECT -> "直留守"
        CallResult.NOT_IN_SERVICE -> "現使"
        CallResult.WRONG_NUMBER -> "番違"
        CallResult.REJECTED -> "着拒"
        CallResult.HUNG_UP -> "ガチャ切り"
        CallResult.NOT_INTERESTED -> "興味なし"
        CallResult.CAUTION -> "要注意"
        CallResult.CONTRACTED -> "契約者"
        CallResult.ANSWERED -> "応答"
        CallResult.QUIT_STOCK -> "株やめた"
        CallResult.NO_FUNDS -> "資金無し"
        CallResult.BUSY -> "話中"
        CallResult.FAILED -> "失敗"
        CallResult.UNKNOWN -> "不明"
        CallResult.PENDING -> "記録中"
        CallResult.CANCELLED -> "取消"
        CallResult.DIALER_OPENED -> "ダイヤル画面を表示"
        else -> code
    }

    /** シートの「未架電」。結果なし。 */
    const val NOT_CALLED = "未架電"

    private fun norm(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC)
        .replace(" ", "").replace("（", "(").replace("）", ")").lowercase()

    /** シートのステータスの文字 → 結果コード。空・未架電は null。読めない言葉も null（呼び出し側で警告）。 */
    fun parse(text: String): String? {
        val t = norm(text)
        if (t.isEmpty() || t == norm(NOT_CALLED)) return null
        return when {
            t == "直留守" || t.startsWith("直留守") -> CallResult.VOICEMAIL_DIRECT
            t.startsWith("アポ") -> CallResult.APPOINTMENT
            t.startsWith("再度tel") || t == "再tel" || t == "再架電" || t == "折り返し" -> CallResult.CALLBACK
            t.startsWith("不在") || t == "留守" || t == "留守電" -> CallResult.NO_ANSWER
            t.startsWith("現使") || t == "現在使われておりません" -> CallResult.NOT_IN_SERVICE
            t.startsWith("番違") || t == "番号違い" -> CallResult.WRONG_NUMBER
            t.startsWith("着拒") || t == "着信拒否" -> CallResult.REJECTED
            t.startsWith("ガチャ") -> CallResult.HUNG_UP
            t.startsWith("興味なし") || t == "興味無し" -> CallResult.NOT_INTERESTED
            t.startsWith("要注意") -> CallResult.CAUTION
            t.startsWith("契約") -> CallResult.CONTRACTED
            t.startsWith("株やめた") -> CallResult.QUIT_STOCK
            t.startsWith("資金無し") || t.startsWith("資金なし") -> CallResult.NO_FUNDS
            t == "応答" -> CallResult.ANSWERED
            t == "話中" -> CallResult.BUSY
            else -> null
        }
    }

    /** ステータスで分けるグループ（シートの「フォルダ」）。 */
    enum class Bucket(val groupName: String) {
        EXCLUDED("除外ユーザー"), UNUSED("未使用ユーザー"), PROSPECT("見込み客"), IMPORTANT("重要顧客"),
    }

    fun bucket(code: String?): Bucket? = when (code) {
        CallResult.CAUTION, CallResult.VOICEMAIL_DIRECT, CallResult.NOT_IN_SERVICE, CallResult.WRONG_NUMBER,
        CallResult.REJECTED, CallResult.HUNG_UP, CallResult.NOT_INTERESTED, CallResult.QUIT_STOCK, CallResult.NO_FUNDS -> Bucket.EXCLUDED
        CallResult.NO_ANSWER -> Bucket.UNUSED
        CallResult.CALLBACK -> Bucket.PROSPECT
        CallResult.APPOINTMENT, CallResult.CONTRACTED -> Bucket.IMPORTANT
        else -> null
    }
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
    /** MMS（画像と本文を入れてメッセージアプリを開く。送信は利用者の操作・D-027）。 */
    const val MMS = "MMS"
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
/**
 * エラーの記録（D-065・2026-12-28 ユーザー要望「error ログのプレビューと書き出し」）。
 *
 * これまで失敗は `runCatching` で黙って飲み込まれるか `Log.w` に出るだけで、
 * **あとから何が起きたのか分からなかった**。ここに残して画面で見られるようにする。
 *
 * 個人情報は入れない方針（[AuditEvent] と同じ）。番号や氏名は `where` と `message` に書かない。
 */
@Entity(tableName = "error_events", indices = [Index(value = ["at"])])
data class ErrorEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long = System.currentTimeMillis(),
    /** どこで起きたか（画面や処理の名前）。`where` は SQL の予約語なので使わない。 */
    val source: String,
    /** 重さ。WARN＝続行できた、ERROR＝その処理が失敗、CRASH＝アプリが落ちた。 */
    val level: String = "ERROR",
    /** 短い説明（例外の種類など）。 */
    val message: String,
    /** 詳しい中身（スタックトレースなど）。長いので画面では折りたたむ。 */
    val detail: String = "",
)

// 新しい順に取り出すので時刻に索引を付ける（D-067）。
// 索引が無いと、記録が増えるほど取り出しが重くなっていた。
@Entity(tableName = "audit_events", indices = [Index(value = ["at"])])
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
    /** シートのステータス（結果コード・取り込み時の値。空は未架電など・D-024）。 */
    @androidx.room.ColumnInfo(defaultValue = "") val sheetStatus: String = "",
    /** 追加の項目（見出し → 値。[Packed.pairs] で保存）。 */
    @androidx.room.ColumnInfo(defaultValue = "") val extras: String = "",
    /** 元の行のセル（[Packed.list] で保存）。書き出しで同じ列の並びに戻す。 */
    @androidx.room.ColumnInfo(defaultValue = "") val rawRow: String = "",
    /** 元の行の列構成（[ImportLayout] の id。取り込んだファイルごと）。 */
    @androidx.room.ColumnInfo(defaultValue = "") val layoutId: String = "",
)

/** 取り込んだ表の列構成（見出しと、列 → 項目の対応）。書き出しで同じ並びに戻すため（D-024）。 */
@Entity(tableName = "import_layouts")
data class ImportLayout(
    @PrimaryKey val id: String,
    val fileName: String,
    /** 見出し（[Packed.list]） */
    val headers: String,
    /** 列 → 項目（「列番号:項目名」を [Packed.list]） */
    val mapping: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** 文字列のリストを 1 つの文字列にして保存する（区切りに使う制御文字は値から取り除く）。Android 非依存。 */
object Packed {
    private const val ITEM = '\u001F'
    private const val KV = '\u001E'
    private fun clean(s: String) = s.replace(ITEM.toString(), " ").replace(KV.toString(), " ")
    fun list(items: List<String>): String = items.joinToString(ITEM.toString()) { clean(it) }
    fun unlist(s: String): List<String> = if (s.isEmpty()) emptyList() else s.split(ITEM)
    /**
     * 見出しと値の組を 1 つの文字列にする。
     * v0.7.7〜v0.9.9 は区切り（KV）まで [list] の掃除で空白に変えてしまい、読み戻せなかった（追加の項目が画面に出なかった）。
     * 2026-12-09 に修正し、保存済みの分は元の行から作り直す（[com.dendentel.app.importer.ContactImporter.repairExtras]・D-038）。
     */
    fun pairs(items: List<Pair<String, String>>): String = items.joinToString(ITEM.toString()) { clean(it.first) + KV + clean(it.second) }

    /** 組の区切りを含むか（含まない空でない文字列は、v0.9.9 までの読み戻せない形）。 */
    fun hasPairSeparator(s: String): Boolean = s.indexOf(KV) >= 0
    fun unpairs(s: String): List<Pair<String, String>> = unlist(s).mapNotNull { e ->
        val i = e.indexOf(KV)
        if (i < 0) null else e.substring(0, i) to e.substring(i + 1)
    }
}

/**
 * アポイント一覧のお客さんの詳細（2026-12-03 ユーザー要望）。アプリの中だけに保存する。
 * key は「c:連絡先 ID」（連絡先がある人）か「n:電話番号」（連絡先がない番号）。
 * 有り無しの項目は [YesNo] の値（空＝未入力）。
 */
@Entity(tableName = "customer_profiles")
data class CustomerProfile(
    @PrimaryKey val key: String,
    val contactId: Long? = null,
    val number: String = "",
    /** 担当名 */
    val salesRep: String = "",
    /** 他社利用（有り／無し） */
    val otherCompany: String = "",
    /** 信用取引（有り／無し） */
    val marginTrading: String = "",
    /** 保有銘柄（複数・自由入力） */
    val holdings: String = "",
    /** 余力（自由入力） */
    val budget: String = "",
    /** LINE 登録（有り／無し） */
    val line: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

object YesNo {
    const val YES = "有り"
    const val NO = "無し"

    /** シートの値などから有り／無しを読む（読めなければ空）。 */
    fun parse(text: String): String {
        val t = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC).trim().lowercase()
        if (t.isEmpty()) return ""
        return when {
            t in setOf("no", "n", "false", "x") || listOf("無", "なし", "ナシ", "未", "×").any { t.contains(it) } -> NO
            t in setOf("yes", "y", "true", "o") || listOf("有", "あり", "アリ", "済", "登録", "○", "◯", "利用").any { t.contains(it) } -> YES
            else -> ""
        }
    }
}

/**
 * SMS の送信予約（2026-12-03 ユーザー要望・D-027）。決めた時刻に AlarmManager でアプリを起こし、1 件ずつ送る。
 * 本文は宛先ごとに差し込み済みの文面を保存する（送る直前に作り直さない）。
 * bootCount は予約したときの端末の起動回数。再起動をまたいだ予約は自動で再開せず STOPPED にする（安全方針）。
 */
@Entity(tableName = "scheduled_messages")
data class ScheduledMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long?,
    val name: String,
    val number: String,
    val body: String,
    val scheduledAt: Long,
    /** PENDING / SENDING / SENT / TEST / FAILED / UNKNOWN / CANCELLED / STOPPED（[ScheduledStatus]） */
    val status: String = ScheduledStatus.PENDING,
    val resultText: String = "",
    val bootCount: Int = -1,
    val createdAt: Long = System.currentTimeMillis(),
    val doneAt: Long? = null,
)

/**
 * 再コール予約（2026-12-19 ユーザー要望・D-061）。
 * 「再度TEL」の相手に日時を付けておき、その時刻に通知を出す。通知から番号を確かめて電話できる。
 * SMS の送信予約（[ScheduledMessage]）と違い、**自分で何かを送ることはない**（通知を出すだけ）ので、
 * 端末を再起動していても止めずに知らせる（[com.dendentel.app.automation.CallbackPolicy]）。
 */
@Entity(tableName = "callbacks", indices = [androidx.room.Index(value = ["scheduledAt"])])
data class CallbackReservation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 端末の連絡先は正の数、アプリ内の連絡先は負の数（-id）。分からなければ null。 */
    val contactId: Long? = null,
    /** もとになった通話記録（手で足したときは null）。 */
    val callEventId: Long? = null,
    val name: String,
    val number: String,
    /** かけ直す予定の時刻。 */
    val scheduledAt: Long,
    /** 覚え書き（話の内容・担当など）。 */
    val note: String = "",
    /** PENDING / NOTIFIED / DONE / CANCELLED / STOPPED（[CallbackStatus]） */
    val status: String = CallbackStatus.PENDING,
    val resultText: String = "",
    /** 何回あと回しにしたか（スヌーズ）。 */
    val snoozeCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val doneAt: Long? = null,
)

object CallbackStatus {
    /** 予約中（まだ時刻が来ていない）。 */
    const val PENDING = "PENDING"
    /** 時刻が来て知らせた（かけ直すのを待っている）。 */
    const val NOTIFIED = "NOTIFIED"
    /** かけ直した・用が済んだ。 */
    const val DONE = "DONE"
    /** 取り消した。 */
    const val CANCELLED = "CANCELLED"
    /** 知らせられないまま時間が経った（止めた）。 */
    const val STOPPED = "STOPPED"

    fun label(s: String): String = when (s) {
        PENDING -> "予約中"
        NOTIFIED -> "お知らせ済み（未対応）"
        DONE -> "対応済み"
        CANCELLED -> "取り消し"
        STOPPED -> "期限切れ"
        else -> s
    }

    /** まだ片付いていない（一覧の上に出す）。 */
    fun isOpen(s: String) = s == PENDING || s == NOTIFIED
}

object ScheduledStatus {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val TEST = "TEST"
    const val FAILED = "FAILED"
    const val UNKNOWN = "UNKNOWN"
    const val CANCELLED = "CANCELLED"
    const val STOPPED = "STOPPED"

    fun label(s: String): String = when (s) {
        PENDING -> "予約中"
        SENDING -> "送信中（結果不明）"
        SENT -> "送信済み"
        TEST -> "テスト記録（未送信）"
        FAILED -> "失敗"
        UNKNOWN -> "結果不明"
        CANCELLED -> "取り消し"
        STOPPED -> "止まりました（未送信）"
        else -> s
    }
}

/**
 * 顧客ID（2026-12-05 ユーザー要望 D-030）。電話番号（ハイフン・+81 の違いは同じ）ごとに 1 つの番号を持つ。
 * リストを消しても残るので、新しいリストに同じ番号の人がいれば同じ顧客IDになる。
 */
@Entity(tableName = "customer_ids")
data class CustomerIdEntry(
    @PrimaryKey val numberKey: String,
    val customerNo: Int,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * 日報の 1 行（2026-12-14 ユーザー要望 D-053）。
 * `（名前）様　「タグ」「タグ」…` の形で、区分（アポ・契約・現客）ごとに並べる。
 * タグは `ラベル` か `ラベル「サブ」`（入れ子）を `\u0001` でつないで 1 列に入れる。
 */
@Entity(tableName = "report_entries")
data class ReportEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 日報の日付（`yyyy-MM-dd`）。 */
    val day: String,
    /** 区分（`appo` / `contract` / `current`）。 */
    val section: String,
    val name: String,
    /** タグの並び。区切りと入れ子の形は `DailyReport.encodeTags` / `decodeTags` が決める。 */
    val tags: String = "",
    /** 同じ区分の中の並び順。 */
    val position: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * 日報で選べるタグ（D-053）。区分ごとに持ち、ユーザーが足したり消したりできる。
 * 初期値は `DailyReport.DEFAULT_TAGS`（初回に入れる）。
 */
@Entity(tableName = "report_tags")
data class ReportTag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val section: String,
    val label: String,
    val position: Int = 0,
)

/**
 * 取り込み 1 回分の記録（2026-12-29 ユーザー要望 D-072）。
 *
 * 「いつ・どのインストールが・どのファイルから・何件」入れたのかを 1 行で残す。
 * [AppContact.batchId] と [ImportRecord.batchId] から、この行に辿れる。
 *
 * `[事実]` [installId] が空の行は「この機能より前に取り込んだ分」。
 * 当時は記録していないので**どのインストールか分からない**。推測で埋めない。
 */
@Entity(tableName = "import_batches", indices = [Index(value = ["installId"]), Index(value = ["createdAt"])])
data class ImportBatch(
    /** 取り込みごとの ID（[AppContact.batchId] と同じ値）。 */
    @PrimaryKey val batchId: String,
    /** 取り込んだインストールの印（[com.dendentel.app.install.InstallIdentity.id]）。空＝不明。 */
    val installId: String,
    /** 取り込んだ時点の端末の名前。後で名前を変えても当時の呼び名が残るよう、ここにも写しておく。 */
    val installLabel: String = "",
    val createdAt: Long,
    /** 取り込んだファイルの名前（分かるときだけ）。 */
    val sourceName: String = "",
    /** 入れた件数。 */
    val rowCount: Int = 0,
    /** 取り込んだ時点のアプリの版（例：0.9.36）。 */
    val appVersion: String = "",
)

/**
 * 見たことのあるインストールの一覧（D-072）。
 * 自分の分と、バックアップを戻して入ってきた他のインストールの分が並ぶ。
 */
@Entity(tableName = "install_records")
data class InstallRecord(
    @PrimaryKey val installId: String,
    val label: String = "",
    /** このデータベースで最初に見た時刻。 */
    val firstSeenAt: Long,
    /** このデータベースで最後に見た時刻。 */
    val lastSeenAt: Long,
    /** この端末自身のインストールか。復元で入ってきた他のインストールは false。 */
    val isSelf: Boolean = false,
)

/**
 * SMS の転送ルール（2026-12-31 ユーザー要望 D-074）。
 *
 * [senderPattern] も [keyword] も空なら「届いた SMS を全部」。
 * 判断は [com.dendentel.app.forward.ForwardPolicy] が行う。
 */
@Entity(tableName = "forward_rules", indices = [Index(value = ["sortOrder"])])
data class ForwardRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 画面に出す名前。 */
    val name: String = "",
    /** 既定は無効。入にするまで転送しない。 */
    val enabled: Boolean = false,
    /** 送信元の指定。空＝どの送信元でも。数字だけなら番号として末尾で比べる。 */
    val senderPattern: String = "",
    /** 本文に含む語。空＝どんな本文でも。 */
    val keyword: String = "",
    /** 転送の種類。[KIND_SMS]・[KIND_MAIL]・[KIND_TELEGRAM]・[KIND_SLACK]・[KIND_WEBHOOK]。 */
    val kind: String = KIND_SMS,
    /**
     * 転送先のうち**秘密でない**部分。
     * `sms`＝電話番号／`mail`＝メールアドレス／`telegram`＝チャット ID／`slack`・`webhook`＝空（URL は設定側）。
     * 秘密（パスワード・トークン・URL）は [com.dendentel.app.forward.Transports] に置き、ここには入れない。
     */
    val destination: String = "",
    /** 文面。空なら既定の文面を使う。 */
    val template: String = "",
    /** 何を転送するか。[SOURCE_SMS]＝届いた SMS／[SOURCE_NOTIFICATION]＝他アプリの通知（D-076）。 */
    val source: String = SOURCE_SMS,
    /** 上から順に見て最初に当たったものを使う。 */
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
) {
    companion object {
        /** 届いた SMS を転送する。 */
        const val SOURCE_SMS = "sms"

        /** 他アプリの通知を転送する（D-076）。 */
        const val SOURCE_NOTIFICATION = "notification"

        fun sourceLabel(source: String): String = when (source) {
            SOURCE_SMS -> "届いた SMS"
            SOURCE_NOTIFICATION -> "他アプリの通知"
            else -> source
        }

        const val KIND_SMS = "sms"
        const val KIND_MAIL = "mail"
        const val KIND_TELEGRAM = "telegram"
        const val KIND_SLACK = "slack"
        const val KIND_WEBHOOK = "webhook"

        /** 画面に出す呼び名。 */
        fun kindLabel(kind: String): String = when (kind) {
            KIND_SMS -> "SMS"
            KIND_MAIL -> "メール"
            KIND_TELEGRAM -> "Telegram"
            KIND_SLACK -> "Slack"
            KIND_WEBHOOK -> "Webhook"
            else -> kind
        }

        /** その種類が [destination] を要るか。Slack と Webhook は設定側の URL を使うので要らない。 */
        fun needsDestination(kind: String): Boolean = kind == KIND_SMS || kind == KIND_MAIL || kind == KIND_TELEGRAM

        /** [destination] の欄に出す説明。 */
        fun destinationLabel(kind: String): String = when (kind) {
            KIND_SMS -> "転送先の電話番号"
            KIND_MAIL -> "送り先のメールアドレス"
            KIND_TELEGRAM -> "Telegram のチャット ID"
            else -> "（この種類では使いません）"
        }

        /** インターネットに出る種類か。画面で注意を出すために使う。 */
        fun goesOnline(kind: String): Boolean = kind != KIND_SMS
    }
}

/**
 * 転送した・しなかったの記録（D-074）。
 * 相手にお金と通知が飛ぶ動作なので、何をしたかを必ず残す。
 */
@Entity(tableName = "forward_log", indices = [Index(value = ["at"])])
data class ForwardLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val sender: String,
    /** 届いた本文。転送しなかった分も含め、何が来たか分かるように残す。 */
    val body: String,
    /** 使ったルールの名前（当たらなかったときは空）。 */
    val ruleName: String = "",
    val destination: String = "",
    /** 転送したか。 */
    val forwarded: Boolean,
    /** しなかった理由、または送信の結果。 */
    val note: String = "",
)
