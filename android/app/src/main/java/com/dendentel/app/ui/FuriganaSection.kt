package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.dendentel.app.AppContainer
import com.dendentel.app.furigana.NameDict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 管理 → 設定 →「フリガナの予想」（D-036）。
 *
 * 氏名からフリガナを**予想**して表示する。予想なので当たらないことがある（同じ表記で読みが分かれる名前は特に）。
 * 本人のデータとして持っているフリガナ（取り込んだフリガナ列・端末の電話帳のフリガナ）があれば、そちらをそのまま出す。
 * 予想した読みは保存しないし、並べ替えのキーにも使わない。外部への通信はしない。
 */
@Composable
fun FuriganaSection(container: AppContainer) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    var showLicense by remember { mutableStateOf(false) }
    val info by produceState(initialValue = "オフ", settings.guessFurigana) {
        value = if (!settings.guessFurigana) "オフ" else withContext(Dispatchers.IO) {
            NameDict.load(context)
            NameDict.info()
        }
    }
    val license by produceState(initialValue = "", showLicense) {
        value = if (!showLicense) "" else withContext(Dispatchers.IO) { NameDict.license(context) }
    }

    SectionTitle("フリガナの予想")
    Text(
        "フリガナが入っていない連絡先に、氏名から予想したフリガナを表示します（「（予想）」と付きます）。" +
            "読み方が分かれる名前は外れることがあります。予想した読みは保存せず、並べ替えにも使いません。" +
            "取り込んだフリガナ列や端末の電話帳のフリガナがあるときは、そのまま表示します。" +
            "読み方が複数ある名前は、連絡先詳細に候補を可能性が高い順に出します。" +
            "横の割合は辞書のコストから計算した目安で、確率ではありません。" +
            "人名辞書に無い名前は漢字 1 文字ずつの読みから組み立て、候補に「（1 文字ずつ）」と付けます。" +
            "この場合、どの読みが多いかは辞書から分からないため、割合は同じ値になります。",
        style = MaterialTheme.typography.bodySmall,
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("フリガナを予想して表示する", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.guessFurigana,
            onCheckedChange = { on -> container.settings.update { it.copy(guessFurigana = on) } },
            modifier = Modifier.testTag("switch_furigana"),
        )
    }
    LabeledRow("読み辞書", info, modifier = Modifier.testTag("furigana_info"))
    Text(
        "読み上げ（上の「読み上げと音」）をオンにしているときは、予想した読みで名前を読み上げます（漢字の誤読を減らすため）。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "辞書①：mecab-ipadic の人名辞書。Copyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.\n" +
            "辞書②：KANJIDIC2（Electronic Dictionary Research and Development Group）。CC BY-SA 4.0。" +
            "人名辞書に無い名前は、この漢字 1 文字ごとの読み（名乗り・音・訓）から組み立てます。" +
            "抜き出した表も同じ CC BY-SA 4.0 で配布されます。",
        style = MaterialTheme.typography.bodySmall,
    )
    TextButton(onClick = { showLicense = !showLicense }, modifier = Modifier.testTag("furigana_license")) {
        Text(if (showLicense) "ライセンスを閉じる" else "ライセンスを表示")
    }
    if (showLicense && license.isNotEmpty()) {
        Text(license, style = MaterialTheme.typography.bodySmall)
    }
}
