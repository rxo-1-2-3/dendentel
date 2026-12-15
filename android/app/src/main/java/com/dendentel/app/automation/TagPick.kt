package com.dendentel.app.automation

import com.dendentel.app.data.CallResult

/**
 * 通話中に選ぶ結果タグの選び方（D-046・2026-12-11 ユーザー要望）。Android 非依存・単体テスト対象。
 *
 * ラジオと同じで、選ばれているのは常に 1 つだけ。同じものをもう一度押したら外す
 * （押し間違いをその場で取り消せるようにするため）。
 */
object TagPick {
    /** いま選ばれているタグ [current] のときに [tapped] を押した結果。外すときは空文字。 */
    fun next(current: String, tapped: String): String = if (current == tapped) "" else tapped

    /** 押せるタグかどうか（知らない文字は受け付けない）。 */
    fun known(code: String): Boolean = code in CallResult.CHOICES
}
