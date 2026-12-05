package com.dendentel.app.automation

import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.GroupMember

/**
 * 履歴の「次の人から自動発信」（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-030）。
 * 履歴の人が入っている 100 件のリスト（グループ）を選び、その人の次の人から自動発信の確認画面を出す。
 * 発信はしない。いつもどおり確認画面で「開始」を押したときだけ始まる。
 */
object StartFromHistory {
    /**
     * 自動発信の画面への頼み。afterContactId・numberKey がどちらも空なら、そのグループの最初の人から。
     * fromHistoryName：確認画面の上に出す「〇〇さんの次から」の名前。
     */
    data class Request(val groupId: Long, val afterContactId: Long?, val numberKey: String, val fromHistoryName: String = "")

    data class Choice(val group: GroupEntity, val contactId: Long)

    /**
     * matching：履歴の人と同じ人（同じ連絡先 ID・または同じ電話番号の連絡先）の ID。最初のものを優先。
     * eventGroupId：その記録をかけたときのグループ。まだその人が入っていればそれを使う。
     * なければ、一括登録の 100 件グループのうち一番新しいもの、それもなければ手で作ったグループの一番新しいもの。
     */
    fun chooseGroup(matching: List<Long>, members: List<GroupMember>, groups: List<GroupEntity>, eventGroupId: Long?): Choice? {
        if (matching.isEmpty()) return null
        val byId = groups.associateBy { it.id }
        val pairs = members.filter { it.contactId in matching && it.groupId in byId }
        if (pairs.isEmpty()) return null
        pairs.firstOrNull { it.groupId == eventGroupId }?.let { return Choice(byId.getValue(it.groupId), it.contactId) }
        val best = pairs.sortedWith(
            compareByDescending<GroupMember> { byId.getValue(it.groupId).importBatchId != null }
                .thenBy { matching.indexOf(it.contactId) }
                .thenByDescending { it.groupId },
        ).first()
        return Choice(byId.getValue(best.groupId), best.contactId)
    }

    /** 結果：next＝始める人（null なら次がいない）、anchorFound＝履歴の人がこのグループの一覧にいたか。 */
    data class Next(val next: AutomationPolicy.Target?, val anchorFound: Boolean)

    /**
     * built：自動発信の一覧（除外の人も含む・画面と同じ並び）。履歴の人の次にいる「対象」の人を返す。
     * 履歴の人自身は、直近に連絡済みなどで除外になっていても位置の目印に使う。
     */
    fun nextAfter(built: List<AutomationPolicy.Target>, afterContactId: Long?, numberKey: String): Next {
        if (afterContactId == null && numberKey.isEmpty()) return Next(built.firstOrNull { it.included }, true)
        var anchor = if (afterContactId != null) built.indexOfFirst { it.contactId == afterContactId } else -1
        if (anchor < 0 && numberKey.isNotEmpty()) anchor = built.indexOfFirst { CallHistoryIndex.key(it.number) == numberKey }
        if (anchor < 0) return Next(null, false)
        return Next(built.drop(anchor + 1).firstOrNull { it.included }, true)
    }
}
