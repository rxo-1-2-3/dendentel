package com.dendentel.app.messaging

/**
 * RCS 送信（F07）。
 *
 * [事実] 一般のサードパーティアプリから個人向け RCS をプログラム送信する公開 API は確認できていない（review_findings.md C-1）。
 * そのため常に「利用不可」を返す。非公開 API や制限の回避は行わない。代替は SMS（明示許可時のみ）。
 */
object RcsGateway {
    const val AVAILABLE = false
    const val REASON = "RCS の自動送信は、一般アプリ向けの公開 API がないため未対応です（技術検証待ち・C-1）。"
}
