package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.dendentel.app.AppContainer
import com.dendentel.app.screening.NumberBands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 管理 → 設定 →「電話番号の判定」（F23 第 1 段階・D-032）。
 *
 * 総務省が公開している「電気通信番号指定状況」を同梱し、番号の種別（携帯・固定・IP 電話・フリーダイヤルなど）と、
 * その番号帯の指定を受けた事業者を、端末の中だけで判定する。**外部への通信は一切しない**（番号を外に送らない）。
 *
 * 分からないこと（はっきり表示する）：
 * - 利用者が今契約している事業者（MNP で変わっているかどうか）
 * - その番号が実際に使われているか（解約・未使用かどうか）
 * → これらは外部照会（HLR／MNP）が必要で、未実装・未承認（AP-11〜AP-16・docs/number_screening_ledger.md）。
 */
@Composable
fun NumberScreeningSection(container: AppContainer) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    // 読み込みは重いので IO スレッドで行う（起動時に読めていればそれを使う）
    val info by produceState(initialValue = "読み込み中…", context) {
        value = withContext(Dispatchers.IO) {
            NumberBands.load(context)
            NumberBands.info()
        }
    }

    SectionTitle("電話番号の判定（番号計画・F23 第 1 段階）")
    Text(
        "総務省の公開データ（電気通信番号指定状況・市外局番の一覧）で、番号の種別・番号帯の指定事業者・" +
            "固定電話の地域（都道府県）を端末の中だけで判定します。外部への通信はしません。" +
            "契約中の事業者（MNP 後）や、その番号が今使われているかどうかは分かりません。",
        style = MaterialTheme.typography.bodySmall,
    )
    LabeledRow("番号帯マスター", info, modifier = Modifier.testTag("bands_info"))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("桁数が合わない番号を自動発信の対象外にする", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.skipMalformed,
            onCheckedChange = { on -> container.settings.update { it.copy(skipMalformed = on) } },
            modifier = Modifier.testTag("switch_skip_malformed"),
        )
    }
    Text(
        "オフ（初期）でも、電話帳と取り込みの画面には判定の結果を表示します。オンにすると、桁数や番号の構成が番号計画と" +
            "合わない番号を自動発信の一覧から外します（理由を表示します）。判定の誤りで本当のお客さんを外さないよう、初期はオフです。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "出典：総務省「電気通信番号指定状況」「市外局番の一覧」（CC BY）。基準日は番号種別ごとに異なります。" +
            "更新は tools/fetch_number_bands.sh と tools/build_number_bands.py で行います。",
        style = MaterialTheme.typography.bodySmall,
    )
}
