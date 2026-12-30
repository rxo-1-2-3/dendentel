package com.dendentel.app.install

import android.content.Context
import java.util.UUID

/**
 * このアプリの「インストール 1 つ分」を表す印（2026-12-29 ユーザー要望 D-072）。
 *
 * 何のためか：同じ「すごい電話帳」を何台かに入れて使うとき、**どの端末のどのインストールが
 * そのリストを登録したのか**を後から分かるようにする。名寄せ（[com.dendentel.app.merge.MergeExport]）で
 * 複数の端末のリストを 1 つに集めるときに、どこから来た行なのかの手がかりになる。
 *
 * 作り方と置き場所：
 * - 初回起動で [UUID.randomUUID] を 1 回だけ作り、**このクラス専用の設定ファイル**（[PREFS]）に入れる。
 * - 専用のファイルにしているのは、**バックアップの復元で上書きされないため**。
 *   [com.dendentel.app.backup.AppBackup] はアプリ設定のファイルを一度空にしてから戻すので、
 *   そこに入れていると「A 端末のバックアップを B 端末に戻したら B が A を名乗る」ことになり、
 *   2 つのインストールが同じ印を持ってしまう。印は端末から動かさない。
 *
 * `[事実]` いつ変わるか：
 * - アプリの更新では**変わらない**（設定ファイルは残る）。
 * - キャッシュの削除では**変わらない**（キャッシュと設定は別の場所）。
 * - **データの削除・アンインストールでは消える**。次の起動で別の印ができる。
 *   これは意図した動作で、実際に別のインストールになるため。
 *
 * `[事実]` 端末そのものを一意に表す印（ANDROID_ID・IMEI など）は使わない。
 * 端末の識別子は Android 10 以降ふつうのアプリからは取れないものが多く、
 * 取れるものも「端末を追跡する」ことになるため。ここで欲しいのは
 * 「このアプリのこのインストール」であって、端末の身元ではない。
 */
class InstallIdentity(private val context: Context) {

    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * このインストールの印（UUID の文字列）。初回だけ作り、以後は同じものを返す。
     * これが**本当のキー**。画面に出す短い記号（[shortCode]）は人が読むための物で、キーではない。
     */
    val id: String
        get() = synchronized(LOCK) {
            prefs.getString(KEY_ID, null)?.takeIf { it.isNotBlank() } ?: run {
                val made = UUID.randomUUID().toString()
                prefs.edit().putString(KEY_ID, made).putLong(KEY_FIRST_AT, System.currentTimeMillis()).apply()
                made
            }
        }

    /** 初回起動の時刻（ミリ秒）。[id] を作ったときに一緒に入れる。 */
    val firstSeenAt: Long
        get() {
            id // まだ無ければここで作られる
            return prefs.getLong(KEY_FIRST_AT, 0L)
        }

    /**
     * 利用者が付けられる端末の名前（「営業1号機」など）。空でもよい。
     * 印そのものは変えられないが、名前は後から何度でも変えられる。
     */
    var label: String
        get() = prefs.getString(KEY_LABEL, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LABEL, value.trim().take(40)).apply()
        }

    /** 今のアプリの版（例：0.9.36）。取れないときは空。 */
    val appVersion: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")

    /** 画面や CSV に出す短い記号。例：`7F3A-K29M`。 */
    val shortCode: String get() = shortCodeOf(id)

    /** 名前があれば「営業1号機（7F3A-K29M）」、無ければ短い記号だけ。 */
    val display: String get() = label.takeIf { it.isNotBlank() }?.let { "$it（$shortCode）" } ?: shortCode

    companion object {
        /** アプリ設定とは別のファイル。バックアップの復元で消さない・戻さない。 */
        const val PREFS = "install_identity"
        private const val KEY_ID = "installId"
        private const val KEY_FIRST_AT = "firstSeenAt"
        private const val KEY_LABEL = "label"
        private val LOCK = Any()

        /**
         * 読み間違えにくい 32 文字（`I` `L` `O` `U` を抜いた）。
         * 1 と I、0 と O を取り違えないようにするため。
         */
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        /**
         * 印から短い記号を作る。UUID の先頭 40 ビットを 8 文字にして、4 文字ずつに区切る。
         *
         * `[事実]` 40 ビットなので、別々の印が同じ記号になることは**ありえる**（約 1 兆通りに 1 つ）。
         * 数台から数十台で使う分にはまず起きないが、**照合は必ず [id] の全体で行う**こと。
         * 記号は人が口頭や画面で見分けるための物。
         */
        fun shortCodeOf(id: String): String {
            val hex = id.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
            if (hex.length < 10) return "????-????"
            var bits = 0L
            for (i in 0 until 10) bits = (bits shl 4) or hex[i].digitToInt(16).toLong()
            val out = StringBuilder(8)
            for (i in 7 downTo 0) out.append(ALPHABET[((bits shr (i * 5)) and 0x1F).toInt()])
            return out.insert(4, '-').toString()
        }
    }
}
