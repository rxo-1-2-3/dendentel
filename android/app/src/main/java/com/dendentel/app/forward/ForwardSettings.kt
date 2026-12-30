package com.dendentel.app.forward

import android.content.Context

/**
 * SMS 転送の全体設定（2026-12-31 ユーザー要望 D-074）。
 *
 * ルールごとの入切は [com.dendentel.app.data.ForwardRule.enabled] にあるが、
 * ここの [Values.enabled] は**全体の大元のスイッチ**。切れば何があっても転送しない。
 *
 * 置き場所はアプリ設定とは**別のファイル**にする。バックアップの復元でこれが入ると、
 * 別の端末に戻したときに**身に覚えのない転送が勝手に始まる**ため（D-072・D-073 と同じ考え方）。
 * ルールそのものは DB にあるのでバックアップに入るが、大元のスイッチが切なので動き出さない。
 */
object ForwardSettings {

    private const val PREFS = "sms_forward"

    data class Values(
        /** 大元のスイッチ。既定は切。 */
        val enabled: Boolean = false,
        /** 1 日に転送してよい通数。 */
        val dailyLimit: Int = ForwardPolicy.DEFAULT_DAILY_LIMIT,
    )

    fun get(context: Context): Values {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Values(
            enabled = p.getBoolean("enabled", false),
            dailyLimit = p.getInt("dailyLimit", ForwardPolicy.DEFAULT_DAILY_LIMIT).coerceIn(1, 500),
        )
    }

    fun set(context: Context, v: Values) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", v.enabled)
            .putInt("dailyLimit", v.dailyLimit.coerceIn(1, 500))
            .apply()
    }
}
