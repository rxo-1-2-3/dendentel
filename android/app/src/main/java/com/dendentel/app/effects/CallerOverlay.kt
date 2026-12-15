package com.dendentel.app.effects

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.dendentel.app.MainActivity
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.data.CallResult
import com.dendentel.app.external.ExternalApps
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.settings.SettingsRepository
import com.dendentel.app.telephony.CallStateMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * 通話中の相手の名前の小窓（2026-12-02 ユーザー選択 D-018）。
 * 一括登録した連絡先はアプリの中だけに保存している（D-016）ため、標準の電話アプリの通話画面に名前が出ない。
 * そこで、このアプリが発信した通話の間だけ、電話の画面の上に名前・会社・番号・メールの小窓を重ねる。
 * - 「他のアプリの上に重ねて表示」（SYSTEM_ALERT_WINDOW）の許可と、機能スイッチ「通話中の名前表示」がオンのときだけ。
 * - v0.7.0：着信のときも、「着信の判定アプリ」に設定していれば小窓を出す（[IncomingCallScreening]）。
 * - 連絡先は端末の電話帳・Google には書き込まない。
 * - 小窓は上下にドラッグで動かせ、✕ で閉じられる。タップでこのアプリ（通話中メモ）を開く。
 * - v0.9.17：自動発信の通話中は**結果タグをラジオのように選べる**（D-046）。押した時点では記録せず、
 *   電話を切った時点で結果にする（設定で切り替え）。入力の手間を省くため。
 * 参考：[TYPE_APPLICATION_OVERLAY](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY)、
 * [Settings.canDrawOverlays](https://developer.android.com/reference/android/provider/Settings#canDrawOverlays(android.content.Context))（確認日 2026-12-02）
 */
class CallerOverlay(
    private val context: Context,
    private val settings: SettingsRepository,
    private val autoDial: AutoDialController,
    private val monitor: CallStateMonitor,
    private val scope: CoroutineScope,
) {
    data class Info(
        val name: String,
        val company: String,
        val number: String,
        val email: String,
        /** 補足（着信時：前回の架電日時・結果・メモの 1 行目）。 */
        val note: String = "",
        val title: String = "すごい電話帳：通話中の相手",
        /** 結果タグを選べるようにするか（自動発信の通話のときだけ・D-046）。 */
        val tags: Boolean = false,
    )

    private var view: View? = null
    private var manualJob: Job? = null

    /** タグの一覧を全部出しているか（小窓が高くなりすぎないよう、既定はよく使う分だけ）。 */
    private var tagsExpanded = false

    /** いま出している内容（タグの開閉で描き直すために持つ）。 */
    private var lastInfo: Info? = null

    init {
        scope.launch {
            // 通話中に選んだタグ（D-046）が変わったときも描き直して、選んだ印を付ける
            autoDial.session.distinctUntilChangedBy {
                listOf(it?.id, it?.phase, it?.currentEventId, it?.pendingResult)
            }.collect { s ->
                val t = s?.current
                if (s != null && t != null && s.phase == AutoDialController.Phase.CALLING && !s.testMode) {
                    show(Info(t.name, t.company, t.number, t.email, note = t.info, tags = true))
                } else if (manualJob?.isActive != true) {
                    hide()
                }
            }
        }
    }

    fun canShow(): Boolean = settings.current.features.callerOverlay && Settings.canDrawOverlays(context)

    /** 手動の直接発信・着信のとき：通話が終わる（または 3 分たっても通話にならない）まで小窓を出す。 */
    fun showForManualCall(info: Info) {
        if (!canShow()) return
        manualJob?.cancel()
        show(info)
        monitor.start()
        manualJob = scope.launch {
            val waitStart = System.currentTimeMillis()
            var sawActive = false
            while (true) {
                val st = monitor.state.value
                if (st == CallStateMonitor.State.OFFHOOK || st == CallStateMonitor.State.RINGING) sawActive = true
                if (sawActive && st == CallStateMonitor.State.IDLE) break
                if (!sawActive && System.currentTimeMillis() - waitStart > 3 * 60_000) break
                if (st == CallStateMonitor.State.UNAVAILABLE && System.currentTimeMillis() - waitStart > 30 * 60_000) break
                delay(1000)
            }
            hide()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(info: Info) {
        if (!canShow()) return
        hide()
        runCatching {
            val wm = context.getSystemService(WindowManager::class.java)
            fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()
            // 画面の色（ライト／ダーク・v0.7.3）に合わせる
            val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            val dark = settings.current.themeMode.isDark(systemDark)
            val main = if (dark) Color.WHITE else Color.rgb(33, 33, 33)
            val sub = if (dark) Color.rgb(200, 200, 200) else Color.rgb(90, 90, 90)
            val hint = if (dark) Color.rgb(170, 170, 170) else Color.rgb(120, 120, 120)
            val accent = if (dark) Color.rgb(255, 224, 150) else Color.rgb(140, 90, 0)
            fun text(s: String, sp: Float, bold: Boolean = false, color: Int = main) = TextView(context).apply {
                this.text = s
                setTextColor(color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                if (bold) setTypeface(typeface, Typeface.BOLD)
            }
            val close = text("✕", 20f).apply {
                setPadding(dp(12), dp(4), dp(4), dp(4))
                setOnClickListener { manualJob?.cancel(); hide() }
            }
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(text(info.name.ifBlank { "（名前なし）" }, 22f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(close)
            }
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(12), dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (dark) Color.argb(235, 33, 33, 33) else Color.argb(245, 255, 255, 255))
                    if (!dark) setStroke(dp(1), Color.rgb(200, 200, 200))
                }
                addView(text(info.title, 12f, color = sub))
                addView(header)
                if (info.company.isNotBlank()) addView(text(info.company, 16f))
                addView(text(info.number, 16f))
                if (info.email.isNotBlank()) addView(text("✉ " + info.email, 14f, color = sub))
                if (info.note.isNotBlank()) addView(text(info.note, 13f, color = accent))
                if (info.tags) addView(tagPicker(::dp, dark, main, sub, hint))
                externalAppRow(::dp, main)?.let { addView(it) }
                addView(text("タップでメモ／上下に動かせます", 11f, color = hint))
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                y = dp(64)
                horizontalMargin = 0.03f
            }
            // 上下のドラッグで位置を変える。動かさずに離したらアプリを開く
            var downY = 0f
            var startY = 0
            var moved = false
            card.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; moved = false; true }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (e.rawY - downY).toInt()
                        if (kotlin.math.abs(dy) > dp(8)) moved = true
                        if (moved) { lp.y = (startY + dy).coerceAtLeast(0); runCatching { wm.updateViewLayout(v, lp) } }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            runCatching {
                                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
            wm.addView(card, lp)
            view = card
            lastInfo = info
        }
    }

    /**
     * 結果タグをラジオのように選ぶ列（D-046・2026-12-11 ユーザー要望「通話中に相手のタグを選べるように」）。
     * 押しても**その場では記録しない**。覚えておいて、電話を切った時点で結果にする
     * （設定「通話中に選んだタグでそのまま記録する」がオフなら、結果入力の画面に選んだ状態で出る）。
     * もう一度押すと選択を外せる。小窓が高くなりすぎないよう、最初はよく使う 8 個だけ出す。
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun tagPicker(dp: (Int) -> Int, dark: Boolean, main: Int, sub: Int, hint: Int): View {
        val picked = autoDial.session.value?.pendingResult.orEmpty()
        val codes = if (tagsExpanded) CallResult.CHOICES else CallResult.SHORTLIST
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        box.addView(
            TextView(context).apply {
                text = if (picked.isBlank()) "通話中にタグを選べます（切ったら記録）"
                else "選択中：" + SheetStatus.label(picked) + "（もう一度押すと外せます）"
                setTextColor(if (picked.isBlank()) hint else main)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            },
        )
        var row: LinearLayout? = null
        var inRow = 0
        fun newRow(): LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            box.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        fun chip(label: String, on: Boolean, onClick: () -> Unit): TextView = TextView(context).apply {
            text = (if (on) "● " else "○ ") + label
            setTextColor(if (on) (if (dark) Color.rgb(20, 20, 20) else Color.WHITE) else main)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(
                    when {
                        on && dark -> Color.rgb(255, 213, 128)
                        on -> Color.rgb(25, 103, 210)
                        dark -> Color.argb(60, 255, 255, 255)
                        else -> Color.rgb(237, 240, 245)
                    },
                )
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
        // 1 行に 4 個ずつ並べる（横幅の計算をせずに済ませる）
        codes.forEach { code ->
            if (row == null || inRow >= 4) { row = newRow(); inRow = 0 }
            val v = chip(SheetStatus.label(code), code == picked) { autoDial.pickResultDuringCall(code) }
            row?.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
            inRow++
        }
        box.addView(
            TextView(context).apply {
                text = if (tagsExpanded) "▲ よく使うタグだけにする" else "▼ ほかのタグも出す（全 ${CallResult.CHOICES.size} 種）"
                setTextColor(sub)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(6), 0, 0)
                isClickable = true
                setOnClickListener {
                    tagsExpanded = !tagsExpanded
                    lastInfo?.let { show(it) }
                }
            },
        )
        return box
    }

    /**
     * 選んだアプリをワンタップで開く行（D-048）。選んでいなければ出さない。
     * `[事実]` 開いた先が通話音声を録れるようになるわけではない（`ExternalApps` のコメントに出典）。
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun externalAppRow(dp: (Int) -> Int, main: Int): View? {
        val pkg = settings.current.externalAppPackage
        if (pkg.isBlank() || !ExternalApps.available(context, pkg)) return null
        val label = settings.current.externalAppLabel.ifBlank { pkg }
        return TextView(context).apply {
            text = "▶ $label を開く"
            setTextColor(main)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(6), 0, 0)
            isClickable = true
            setOnClickListener { ExternalApps.launch(context, pkg) }
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { context.getSystemService(WindowManager::class.java).removeView(v) }
    }
}
