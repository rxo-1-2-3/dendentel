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
    )

    private var view: View? = null
    private var manualJob: Job? = null

    init {
        scope.launch {
            autoDial.session.distinctUntilChangedBy { Triple(it?.id, it?.phase, it?.currentEventId) }.collect { s ->
                val t = s?.current
                if (s != null && t != null && s.phase == AutoDialController.Phase.CALLING && !s.testMode) {
                    show(Info(t.name, t.company, t.number, t.email, note = t.info))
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
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { context.getSystemService(WindowManager::class.java).removeView(v) }
    }
}
