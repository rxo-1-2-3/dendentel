package com.dendentel.app.importer

/** 架空のデータ（A〜V 列）。電話番号は 090-0xxx-xxxx の架空の番号。 */
object LargeSample {
    val header = listOf(
        "架電チェック", "氏名", "フリガナ", "電話番号", "メール", "架電ステータス", "最終架電", "次回架電予定", "担当営業", "他社利用状況",
        "余力・予算", "信用・属性", "架電メモ", "リスト抽出元", "会社名", "生年月日", "購入リスト", "配信状況", "繋がりやすい時間帯", "架電回数",
        "LINE/SMS連携状況", "操作コマンド",
    )
    private val sei = listOf("山田", "佐藤", "鈴木", "高橋", "田中", "伊藤", "渡辺", "中村", "小林", "加藤")
    private val mei = listOf("太郎", "花子", "一郎", "次郎", "美咲", "健太", "陽子", "大輔", "直美", "翔")

    fun row(i: Int): List<String> = listOf(
        if (i % 7 == 0) "TRUE" else "FALSE",
        "${sei[i % 10]} ${mei[(i / 10) % 10]}テスト",
        "ヤマダ タロウ",
        "090-%04d-%04d".format(i / 10000, i % 10000),
        if (i % 3 == 0) "test$i@example.com" else "",
        if (i % 5 == 0) "不在(留守)" else "",
        if (i % 5 == 0) "2026/11/17 10:00" else "",
        "",
        if (i % 4 == 0) "立花テスト" else "",
        if (i % 6 == 0) "他社あり" else "",
        if (i % 8 == 0) "300万" else "",
        "",
        if (i % 9 == 0) "折り返し希望。平日の夕方がよい" else "",
        "テストリスト2026",
        if (i % 2 == 0) "サンプル商事株式会社" else "",
        "",
        "",
        "",
        if (i % 11 == 0) "夕方" else "",
        if (i % 5 == 0) "1" else "",
        "",
        "",
    )

    fun csv(n: Int): String {
        val sb = StringBuilder()
        sb.append(header.joinToString(",")).append("\r\n")
        for (i in 0 until n) sb.append(row(i).joinToString(",") { if (it.contains(',') || it.contains('"')) "\"" + it.replace("\"", "\"\"") + "\"" else it }).append("\r\n")
        return sb.toString()
    }
}
