package com.dendentel.app.automation

import android.content.Context
import android.os.Build
import com.dendentel.app.audit.AuditLogger
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.ensureAppointment
import com.dendentel.app.lines.LineRepository
import com.dendentel.app.messaging.MessageService
import com.dendentel.app.settings.SettingsRepository
import com.dendentel.app.telephony.CallGateway
import com.dendentel.app.telephony.CallLogReader
import com.dendentel.app.telephony.CallStateMonitor
import com.dendentel.app.template.TemplateRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 確認付き自動連続発信（F05 / Q-002 の「自動連続・確認付き・メモ後」方式）。
 *
 * 流れ：対象・件数・回線・条件を確認して開始 → 1 件発信 → 通話終了 → 結果（とメモ）を入力
 *       → 間隔を待って次へ。結果「不明」・時間帯外・上限到達・権限なし・通話中は停止する。
 * テストモードでは発信せず「テスト（未発信）」として記録する。
 * セッションはメモリ上のみ。アプリ再起動後に勝手に再開しない（Q-009）。
 */
class AutoDialController(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val monitor: CallStateMonitor,
    private val messages: MessageService,
    private val audit: AuditLogger,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Phase { WAITING, CALLING, AWAITING_RESULT, PAUSED, FINISHED, STOPPED }

    data class SmsPlan(val templateName: String, val body: String)

    data class Session(
        val id: String,
        val title: String,
        val targets: List<AutomationPolicy.Target>,
        val index: Int,
        val phase: Phase,
        val testMode: Boolean,
        val line: LineRepository.Line?,
        val smsPlan: SmsPlan?,
        val countdown: Int = 0,
        val message: String = "",
        val currentEventId: Long? = null,
        val callStartedAt: Long = 0,
        /** つながった（OFFHOOK になった）時刻。つながっていなければ 0。アナウンスの目安に使う（D-033）。 */
        val offHookAt: Long = 0,
        /** 通話が終わった時刻（結果入力に進んだ時刻）。0 なら未終了。 */
        val callEndedAt: Long = 0,
        val completed: Int = 0,
        /** グループを選んで始めたときのグループ ID（通話記録に残す）。 */
        val groupId: Long? = null,
        /**
         * 通話中に選んだ結果タグ（D-046・2026-12-11 ユーザー要望「通話中に相手のタグを選べるように」）。
         * 空なら選んでいない。通話が終わったときに、これを結果として使う（設定で切り替え）。
         */
        val pendingResult: String = "",
    ) {
        /** 通話の長さから出す「アナウンスかもしれない」の目安（D-033）。結果は人が選ぶ。 */
        val outcomeHint: CallOutcomeHint.Hint?
            get() {
                if (callEndedAt <= 0 || callStartedAt <= 0) return null
                val elapsed = ((callEndedAt - callStartedAt) / 1000).toInt()
                val answered = if (offHookAt > 0) ((callEndedAt - offHookAt) / 1000).toInt() else null
                return CallOutcomeHint.of(elapsed, answered)
            }

        val current: AutomationPolicy.Target? get() = targets.getOrNull(index)
        val next: AutomationPolicy.Target? get() = targets.getOrNull(index + 1)
        val active: Boolean get() = phase != Phase.FINISHED && phase != Phase.STOPPED
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /**
     * 通話中メモ（2026-12-02 ユーザー要望）。発信ごとに空にし、通話中に画面や通知から書いた内容を
     * 通話後の結果入力のメモ欄にそのまま引き継ぐ。メモリ上のみ（結果を記録したときに通話記録へ保存）。
     */
    private val _callMemo = MutableStateFlow("")
    val callMemo: StateFlow<String> = _callMemo.asStateFlow()

    fun setCallMemo(text: String) {
        _callMemo.value = text.take(MEMO_MAX)
    }

    /** 通知の入力欄から届いたメモを、改行して後ろに足す。 */
    fun appendCallMemo(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val cur = _callMemo.value.trimEnd()
        _callMemo.value = (if (cur.isEmpty()) t else "$cur\n$t").take(MEMO_MAX)
    }

    private var timerJob: Job? = null
    private var watchJob: Job? = null

    private fun update(f: (Session) -> Session) {
        _session.value?.let { _session.value = f(it) }
    }

    fun start(title: String, targets: List<AutomationPolicy.Target>, line: LineRepository.Line?, smsPlan: SmsPlan?, groupId: Long? = null) {
        if (_session.value?.active == true) return // 同時実行防止（CALL_003）
        val included = targets.filter { it.included }
        val s = Session(
            id = UUID.randomUUID().toString(),
            title = title,
            targets = included,
            index = 0,
            phase = Phase.WAITING,
            testMode = settings.current.testMode,
            line = line,
            smsPlan = smsPlan,
            groupId = groupId,
        )
        _session.value = s
        scope.launch {
            audit.log(
                "AUTO_DIAL_APPROVED",
                "対象 ${included.size} 件 / ${if (s.testMode) "テストモード" else "実発信"} / 回線 ${line?.label ?: "既定"} / アポイントの相手へのSMS ${if (smsPlan != null) "あり" else "なし"}",
            )
            proceedToCall()
        }
    }

    private suspend fun stopWith(reason: String) {
        timerJob?.cancel()
        watchJob?.cancel()
        val s = _session.value ?: return
        if (s.phase == Phase.CALLING || s.phase == Phase.AWAITING_RESULT) {
            s.currentEventId?.let { id ->
                db.calls().get(id)?.let { e ->
                    if (e.result == CallResult.PENDING) {
                        db.calls().update(e.copy(result = CallResult.CANCELLED, endedAt = now(), memo = "停止操作による中断"))
                    }
                }
            }
        }
        _session.value = s.copy(phase = Phase.STOPPED, message = reason, countdown = 0)
        audit.log("AUTO_DIAL_STOPPED", reason)
    }

    /** 緊急停止・停止ボタン。 */
    fun stop(reason: String = "利用者が停止しました") {
        scope.launch { stopWith(reason) }
    }

    fun pause() {
        val s = _session.value ?: return
        if (s.phase != Phase.WAITING) return
        timerJob?.cancel()
        update { it.copy(phase = Phase.PAUSED, message = "一時停止中", countdown = 0) }
    }

    fun resume() {
        val s = _session.value ?: return
        if (s.phase != Phase.PAUSED) return
        startCountdown()
    }

    /** 待機中に次の相手を飛ばす。 */
    fun skip() {
        val s = _session.value ?: return
        if (s.phase != Phase.WAITING && s.phase != Phase.PAUSED) return
        timerJob?.cancel()
        advance(s)
    }

    /**
     * 通話中に結果タグを選ぶ（D-046）。通話中は記録せず、覚えておくだけ（切った時点で使う）。
     * 同じタグをもう一度押すと選択を外す（ラジオと同じで、常に 1 つだけ選ばれている状態にする）。
     */
    fun pickResultDuringCall(result: String) {
        val s = _session.value ?: return
        if (s.phase != Phase.CALLING && s.phase != Phase.AWAITING_RESULT) return
        update { it.copy(pendingResult = TagPick.next(it.pendingResult, result)) }
    }

    /**
     * 通話が終わったときに、通話中に選んだタグでそのまま記録する（D-046）。
     * 設定「通話中に選んだタグでそのまま記録する」がオンで、タグが選ばれているときだけ動く。
     * 何も選んでいなければ、これまでどおり結果入力の画面で待つ。
     */
    private fun submitPendingResultIfAsked() {
        val s = _session.value ?: return
        if (s.phase != Phase.AWAITING_RESULT) return
        val tag = s.pendingResult
        if (tag.isBlank() || !settings.current.submitTagOnHangUp) return
        submitResult(tag, "")
    }

    /** 通話終了を自動検知できない場合の手動操作。 */
    fun markCallEnded() {
        if (_session.value?.phase == Phase.CALLING) {
            watchJob?.cancel()
            update { it.copy(phase = Phase.AWAITING_RESULT, callEndedAt = now(), message = "通話結果を選んでください") }
            submitPendingResultIfAsked()
        }
    }

    fun clear() {
        if (_session.value?.active != true) _session.value = null
    }

    /** 次の相手へ。callNow = true なら待ち時間なしですぐ発信する（「次の相手に発信」ボタン）。 */
    private fun advance(s: Session, callNow: Boolean = false) {
        val nextIndex = s.index + 1
        if (nextIndex >= s.targets.size) {
            _session.value = s.copy(index = nextIndex, phase = Phase.FINISHED, message = "リストの最後まで電話しました", countdown = 0)
            scope.launch { audit.log("AUTO_DIAL_FINISHED", "完了 ${s.completed} 件") }
        } else if (callNow) {
            timerJob?.cancel()
            _session.value = s.copy(index = nextIndex, phase = Phase.WAITING, countdown = 0, message = "次の相手に発信します")
            timerJob = scope.launch { proceedToCall() }
        } else {
            _session.value = s.copy(index = nextIndex)
            startCountdown()
        }
    }

    private fun startCountdown() {
        timerJob?.cancel()
        timerJob = scope.launch {
            val interval = settings.current.intervalSec
            for (sec in interval downTo 1) {
                update { it.copy(phase = Phase.WAITING, countdown = sec, message = "次の発信まで待機中") }
                delay(1000)
            }
            update { it.copy(countdown = 0) }
            proceedToCall()
        }
    }

    private suspend fun proceedToCall() {
        val s = _session.value ?: return
        if (!s.active) return
        val target = s.current ?: run {
            _session.value = s.copy(phase = Phase.FINISHED, message = "リストの最後まで電話しました")
            return
        }
        val t = now()
        // 念のため直前に再判定（拒否リスト変更・番号判定）
        val consent = db.contactMeta().get(target.contactId)?.consent
        if (consent != com.dendentel.app.data.Consent.ALLOWED ||
            AutomationPolicy.checkNumber(target.number) != AutomationPolicy.NumberCheck.OK
        ) {
            update { it.copy(message = "${target.name} は対象外になったため飛ばしました") }
            advance(_session.value ?: return)
            return
        }
        if (!s.testMode) {
            if (!CallGateway.hasCallPermission(context)) {
                stopWith("電話をかける権限がないため停止しました（PERM_001）")
                return
            }
            monitor.start()
            val st = monitor.state.value
            if (st == CallStateMonitor.State.OFFHOOK || st == CallStateMonitor.State.RINGING) {
                stopWith("通話中のため停止しました（CALL_003）")
                return
            }
        }

        _callMemo.value = "" // 新しい相手の通話中メモ
        val eventId = db.calls().insert(
            CallEvent(
                callId = UUID.randomUUID().toString(),
                sessionId = s.id,
                startedAt = t,
                contactId = target.contactId,
                contactName = target.name,
                number = target.number,
                lineLabel = s.line?.label ?: "既定",
                device = Build.MODEL ?: "",
                method = if (s.testMode) CallMethod.TEST else CallMethod.CALL,
                groupId = s.groupId,
                groupName = if (s.groupId != null) s.title else null,
            )
        )

        if (s.testMode) {
            _session.value = s.copy(
                phase = Phase.AWAITING_RESULT,
                currentEventId = eventId,
                pendingResult = "",
                callStartedAt = t,
                offHookAt = 0,
                callEndedAt = 0, // テストモードは実際に通話していないので、アナウンスの目安は出さない
                message = "テストモード：実際には発信していません。結果を選ぶと次へ進みます",
            )
            return
        }

        when (CallGateway.placeCall(context, target.number, s.line?.handle)) {
            CallGateway.PlaceResult.Placed -> {
                val canDetect = monitor.state.value != CallStateMonitor.State.UNAVAILABLE
                _session.value = s.copy(
                    phase = Phase.CALLING,
                    currentEventId = eventId,
                    callStartedAt = t,
                    offHookAt = 0,
                    callEndedAt = 0,
                    // 新しい相手なので、前の相手で選んだタグは持ち越さない（D-046）
                    pendingResult = "",
                    message = if (canDetect) "発信中…通話が終わると結果入力に進みます"
                    else "通話終了を自動検知できません。通話後に「通話終了」を押してください",
                )
                if (canDetect) watchCallEnd()
            }
            CallGateway.PlaceResult.NoPermission -> {
                db.calls().get(eventId)?.let { db.calls().update(it.copy(result = CallResult.FAILED, endedAt = now(), memo = "PERM_001")) }
                stopWith("電話をかける権限がないため停止しました（PERM_001）")
            }
            CallGateway.PlaceResult.Failed -> {
                db.calls().get(eventId)?.let { db.calls().update(it.copy(result = CallResult.FAILED, endedAt = now(), memo = "CALL_004")) }
                stopWith("発信に失敗したため停止しました（CALL_004）")
            }
        }
    }

    private fun watchCallEnd() {
        watchJob?.cancel()
        watchJob = scope.launch {
            var sawActive = false
            monitor.state.collect { st ->
                if (st == CallStateMonitor.State.OFFHOOK || st == CallStateMonitor.State.RINGING) sawActive = true
                // つながった時刻を 1 度だけ覚える（アナウンスの目安に使う・D-033）
                if (st == CallStateMonitor.State.OFFHOOK) {
                    update { if (it.offHookAt == 0L) it.copy(offHookAt = now()) else it }
                }
                if (sawActive && st == CallStateMonitor.State.IDLE) {
                    update { it.copy(phase = Phase.AWAITING_RESULT, callEndedAt = now(), message = "通話が終了しました。結果を選んでください") }
                    watchJob?.cancel()
                    // 通話中にタグを選んでいれば、そのまま記録して次に進む（D-046）
                    submitPendingResultIfAsked()
                }
            }
        }
    }

    /**
     * 通話結果の入力。不明なら停止（CALL_005）。結果が「アポイント」で、開始時に SMS を選んでいればテンプレート送信（不在のときは送らない・2026-12-02 ユーザー要望 v0.7.0）。
     * callNextNow = true（「次の相手に発信」ボタン）なら、発信間隔を待たずにすぐ次の相手に発信する。
     */
    /**
     * @param schedule 次回の約束（アポイント・再度TEL のときに入れる文字。例：12/11 14:00）。
     *        アポイントの記録に残し、SMS テンプレートの {予定} に差し込む（D-034）。
     */
    fun submitResult(result: String, memo: String, callNextNow: Boolean = false, schedule: String = "") {
        scope.launch {
            val s = _session.value ?: return@launch
            if (s.phase != Phase.AWAITING_RESULT && s.phase != Phase.CALLING) return@launch
            watchJob?.cancel()
            val target = s.current ?: return@launch
            val duration = if (!s.testMode) CallLogReader.lastOutgoingDuration(context, s.callStartedAt) else null
            s.currentEventId?.let { id ->
                db.calls().get(id)?.let { e ->
                    val updated = e.copy(result = result, endedAt = now(), memo = memo.trim(), durationSec = duration)
                    db.calls().update(updated)
                    if (result == CallResult.APPOINTMENT) runCatching { db.ensureAppointment(updated, target.company, target.email, schedule) }
                }
            }
            val done = s.copy(completed = s.completed + 1)
            _session.value = done
            if (result == CallResult.UNKNOWN) {
                stopWith("結果が不明のため停止しました（CALL_005）。メッセージも送信しません")
                return@launch
            }
            if (result == CallResult.APPOINTMENT && s.smsPlan != null) {
                when (val r = TemplateRenderer.render(s.smsPlan.body, target.name, target.company, schedule)) {
                    is TemplateRenderer.Result.Missing -> {
                        stopWith("テンプレートの差し込み項目 ${r.keys.joinToString()} が空のため停止しました")
                        return@launch
                    }
                    is TemplateRenderer.Result.Ok -> {
                        val outcome = messages.send(
                            contactId = target.contactId,
                            name = target.name,
                            number = target.number,
                            body = r.text,
                            line = s.line,
                            testMode = s.testMode,
                            dailyLimit = settings.current.dailySmsLimit,
                            sessionId = s.id,
                        )
                        when (outcome) {
                            is MessageService.Outcome.Refused -> { stopWith("SMS を送信できないため停止しました：${outcome.reason}"); return@launch }
                            is MessageService.Outcome.Failed -> { stopWith("SMS 送信で問題が起きたため停止しました：${outcome.reason}"); return@launch }
                            else -> Unit
                        }
                    }
                }
            }
            advance(_session.value ?: return@launch, callNow = callNextNow)
        }
    }

    companion object {
        /** 通話中メモの最大文字数。 */
        const val MEMO_MAX = 2000
    }

}
