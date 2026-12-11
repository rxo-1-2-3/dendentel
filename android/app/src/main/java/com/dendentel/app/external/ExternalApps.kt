package com.dendentel.app.external

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import java.text.Collator
import java.util.Locale

/**
 * 通話中にワンタップで開く「ほかのアプリ」（D-048・2026-12-11 ユーザー要望
 * 「バックグラウンドで違うアプリを起動させて使えるようにする」）。
 *
 * ## できること・できないこと（`[事実]` 確認日 2026-12-12）
 * このアプリから**ほかのアプリを開くことはできる**。しかし、開いた先のアプリが通話音声を取れるようになるわけではない。
 * 通話音声の制限は「どのアプリが頼んだか」ではなく**音声の経路そのもの**にかかっているため、
 * こちらから起動しても、そのアプリが普通のアプリである限り結果は同じになる。
 *
 * - `MediaRecorder.AudioSource` の `VOICE_CALL` / `VOICE_UPLINK` / `VOICE_DOWNLINK` は
 *   `CAPTURE_AUDIO_OUTPUT` が必要で、これはシステム（プリインストール）専用。
 * - Android 10 以降、マイク入力は優先順位で 1 つのアプリに渡される。
 *   「Privileged apps have higher priority than ordinary apps」で、privileged とは
 *   プリインストールで役割（ROLE_ASSISTANT など）を持つアプリのこと。普通のアプリは通話中は無音を受け取る。
 *   出典 <https://developer.android.com/media/platform/sharing-audio-input>
 * - ユーザー補助（Accessibility）を使う抜け道は、2022-05-11 の Google Play ポリシーで禁止された
 *   （「The Accessibility API is not designed and cannot be requested for remote call audio recording」）。
 * - 実際に録音できるのは、端末メーカーの電話アプリが録音に対応している場合（プリインストール＝privileged）か、
 *   root 済みの端末。どちらもこのアプリから与えられる権限ではない。
 *
 * そのため本機能は「録音アプリを起動する機能」ではなく、**手で切り替える手間を省くショートカット**として作る。
 * 画面にも、録音できるかは端末とそのアプリ次第だと書く。
 */
object ExternalApps {

    /** 選べるアプリ 1 つ。 */
    data class App(val packageName: String, val label: String)

    /**
     * 端末で開けるアプリの一覧（名前順）。自分自身は除く。
     *
     * `[事実]` Android 11（API 30）以降、ほかのアプリの一覧は既定で絞られる。
     * `AndroidManifest.xml` の `<queries>` に MAIN/LAUNCHER の組み合わせを書いて見えるようにしている
     * （`QUERY_ALL_PACKAGES` は Google Play の承認が必要な強い権限なので使わない）。
     * 出典 <https://developer.android.com/training/package-visibility/declaring>（確認日 2026-12-12）
     * `[要検証]` 端末ごとに見える範囲が違う可能性があるため、実機で一覧が出るか確認する。
     */
    fun installed(context: Context): List<App> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found: List<ResolveInfo> = runCatching {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        return sort(
            found.asSequence()
                .mapNotNull { it.activityInfo?.packageName }
                .filter { it != context.packageName }
                .distinct()
                .map { App(it, label(pm, it)) }
                .toList(),
        )
    }

    /** アプリ名（取れなければパッケージ名）。 */
    private fun label(pm: PackageManager, packageName: String): String = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    /** 日本語の並びで名前順にする（Android 非依存・単体テスト対象）。 */
    fun sort(apps: List<App>): List<App> {
        val collator = Collator.getInstance(Locale.JAPANESE)
        return apps.sortedWith(compareBy(collator) { it.label })
    }

    /** 名前で絞り込む（Android 非依存・単体テスト対象）。 */
    fun filter(apps: List<App>, query: String): List<App> {
        val q = query.trim().lowercase(Locale.JAPANESE)
        if (q.isEmpty()) return apps
        return apps.filter { it.label.lowercase(Locale.JAPANESE).contains(q) || it.packageName.contains(q) }
    }

    /**
     * 選んだアプリを開く。開けたら true。
     * 通話中に呼ぶので、このアプリの画面は裏に回る（通話は切れない）。
     */
    fun launch(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val intent = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    /** そのアプリがまだ入っているか（消されていたらボタンを出さない）。 */
    fun available(context: Context, packageName: String): Boolean =
        packageName.isNotBlank() &&
            runCatching { context.packageManager.getLaunchIntentForPackage(packageName) != null }.getOrDefault(false)
}
