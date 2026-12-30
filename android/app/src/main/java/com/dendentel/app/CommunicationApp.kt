package com.dendentel.app

import android.app.Application
import android.content.Context
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.audit.ErrorLogger
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.contacts.ContactsRepository
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.lines.LineRepository
import com.dendentel.app.messaging.MessageService
import com.dendentel.app.messaging.SmsGateway
import com.dendentel.app.settings.SettingsRepository
import com.dendentel.app.telephony.CallStateMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** アプリ全体で共有する部品の入れ物（簡易 DI）。 */
class AppContainer(context: Context, inMemoryDb: Boolean = false) {
    val appContext: Context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db = AppDatabase.create(appContext, inMemoryDb)
    val settings = SettingsRepository(appContext)
    // 引数は名前つきで渡す（並びが変わっても取り違えないように・D-070）
    val contacts = ContactsStore(
        repository = ContactsRepository(appContext.contentResolver),
        appContacts = {
            // 元の行（rawRow）は一覧に要らないので読まない（10 万件でもメモリを節約・D-038）
            db.appContacts().allSlim().map(com.dendentel.app.contacts.AppContacts::toContact)
        },
    )
    val lines = LineRepository(appContext, showNumbers = { settings.current.features.phoneNumbers })
    val callMonitor = CallStateMonitor(appContext)
    val audit = AuditLogger(db.audit())

    /** 失敗と落ちたことの記録（D-065）。番号とメールアドレスは伏せて残す。 */
    val errors = ErrorLogger(db.errors(), scope, appContext.filesDir)

    /** 画面やログに出すアプリの版。 */
    val versionName: String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")
    val sms = SmsGateway(appContext)
    val messages = MessageService(db, sms, lines, audit, smsEnabled = { settings.current.features.sms })
    val mail = com.dendentel.app.messaging.MailGateway(appContext, db, audit)
    val importer = com.dendentel.app.importer.ContactImporter(appContext, db, audit)
    val autoDial = AutoDialController(appContext, db, settings, callMonitor, messages, audit, scope)
    val effects = com.dendentel.app.effects.SessionEffects(appContext, settings, autoDial, scope)
    val callMemo = com.dendentel.app.effects.CallMemoNotifier(appContext, settings, autoDial, scope)
    val callerOverlay = com.dendentel.app.effects.CallerOverlay(appContext, settings, autoDial, callMonitor, scope)
    /** 自分の端末だけで鳴る読み上げと効果音（D-034・初期オフ。相手には聞こえない）。 */
    val announcer = com.dendentel.app.effects.CallAnnouncer(appContext, settings, autoDial, scope, db)
    /** SMS の送信予約（D-027）。起動のたびに、止まった予約の表示と次のアラームを合わせる（送信はしない）。 */
    val scheduler = com.dendentel.app.messaging.SmsScheduler(appContext, db, settings, messages, lines, audit)

    /** 再コール予約のお知らせ（D-061）。電話はかけない（ダイヤル画面を開くだけ）。 */
    val callbacks = com.dendentel.app.telephony.CallbackScheduler(appContext, db, settings, audit)

    /** 履歴の「次の人から自動発信」の頼み（D-030）。自動発信の画面が受け取って確認画面を出す（発信はしない）。 */
    val autoDialStart = kotlinx.coroutines.flow.MutableStateFlow<com.dendentel.app.automation.StartFromHistory.Request?>(null)

    /** アプリの中のデータのバックアップと復元（v0.9.16）。保存先は利用者が選ぶ。アプリからは送らない。 */
    val backup = com.dendentel.app.backup.AppBackup(appContext, db, settings, audit)

    /** 顧客ID（電話番号ごと・D-030）。 */
    val customerIds = com.dendentel.app.customers.CustomerIdStore(db)

    /**
     * データベースが開けたか（D-068）。開けないときは理由が入る。
     * 開けないまま画面を出すと落ちるので、アプリは「直す画面」に切り替える。
     */
    val dbProblem: String? = if (inMemoryDb) null else {
        if (com.dendentel.app.data.DatabaseHealth.check(db, appContext)) null
        else com.dendentel.app.data.DatabaseHealth.problem
    }

    init {
        // どこからでも記録できるよう受け口を覚えさせる（D-065）
        errors.register()
        // 記録が増えすぎていれば捨てて file を縮める（D-068）。
        // v0.9.29 は失敗を間引かずに残していたため、ここが膨らんで端末の空きを食っていた
        if (dbProblem == null) {
            scope.launch(Dispatchers.IO) {
                runCatching { com.dendentel.app.data.DatabaseHealth.tidy(db, appContext) }
            }
        }
        // 前回落ちたときの書き置きを取り込む（D-067）
        errors.importPendingCrashes()
        // 古いエラーの記録を捨てる（D-065）。増えっぱなしにしない
        errors.prune()
        // 番号帯マスター（総務省の公開データ・F23 第 1 段階 D-032）。読めなくてもアプリは動く。外部通信はしない。
        scope.launch(Dispatchers.IO) { runCatching { com.dendentel.app.screening.NumberBands.load(appContext) } }
        // フリガナの予想辞書（D-036）。設定がオンのときだけ読む（650KB）。外部通信はしない。
        scope.launch(Dispatchers.IO) {
            runCatching { if (settings.current.guessFurigana) com.dendentel.app.furigana.NameDict.load(appContext) }
        }
        scope.launch(Dispatchers.IO) { runCatching { scheduler.refresh() } }
        // 再コール予約：再起動やアプリの更新でアラームが消えるので、開いたときに合わせ直す（D-061）
        scope.launch(Dispatchers.IO) { runCatching { callbacks.onAlarm() } }
        // 前から入っているリスト・電話した記録の番号にも顧客ID を振る（すでにある番号は変えない）
        scope.launch(Dispatchers.IO) { runCatching { customerIds.backfill() } }
        // 日報のタグを入れる（D-053・D-057）。版ごとに一度だけ足し、ユーザーが消したタグは戻さない
        scope.launch(Dispatchers.IO) {
            runCatching {
                val report = com.dendentel.app.report.DailyReport
                val rev = settings.state.value.reportTagsRev
                if (rev < report.TAGS_REV) {
                    val existing = db.reports().allTags()
                    val have = existing.groupBy({ it.section }, { it.label })
                    val tail = existing.groupBy { it.section }.mapValues { (_, v) -> v.maxOf { it.position } + 1 }
                    // はじめて入れるときは版 0 から、すでにタグがあるなら控えてある版から足す
                    val since = if (existing.isEmpty()) 0 else rev
                    val seeds = report.tagsToSeed(
                        since = since,
                        existing = com.dendentel.app.report.DailyReport.Section.entries
                            .associateWith { have[it.key].orEmpty() },
                    ).flatMap { (section, labels) ->
                        val start = tail[section.key] ?: 0
                        labels.mapIndexed { i, label ->
                            com.dendentel.app.data.ReportTag(section = section.key, label = label, position = start + i)
                        }
                    }
                    if (seeds.isNotEmpty()) db.reports().insertTags(seeds)
                    // 版で消すことにしたタグ（D-058）。書いた行の文字は消さない
                    report.tagsToRemove(since).forEach { (section, labels) ->
                        labels.forEach { db.reports().deleteTagByLabel(section.key, it) }
                    }
                    settings.update { it.copy(reportTagsRev = report.TAGS_REV) }
                }
            }
        }
        // v0.9.9 までに保存した「追加の項目」を作り直す（読み戻せない形で保存されていた不具合の修復・D-038）。直したら一覧を読み直す
        scope.launch(Dispatchers.IO) {
            runCatching { if (importer.repairExtras() > 0 && contacts.state.value is ContactsStore.State.Loaded) contacts.refresh() }
        }
    }
}

class CommunicationApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 落ちたときは小さなファイルに書き置きしてから、元の処理に渡す（D-067）。
        // データベースへの書き込みを待つと、落ちる途中で固まることがあるため。
        container.errors.installCrashHandler()
        // 毎日の自動バックアップの予定を確かめる（D-073）。既に予定があればそのまま。
        // WorkManager の予定は端末の再起動をまたいで残るが、アプリを入れ直したときなどに備えてここで確かめる。
        runCatching { com.dendentel.app.backup.AutoBackup.reschedule(this) }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as CommunicationApp).container
