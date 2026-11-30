#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""permission_ledger の機械可読台帳（CSV/JSON）を生成する。

dendentel プロジェクトに関連する Android 権限を「採用の有無に関わらず」調査対象として登録し、
41 管理項目で管理する。説明資料は docs/permission_ledger.md、機械可読台帳は本スクリプトの出力
docs/permission_ledger.csv / docs/permission_ledger.json。

ラベル規約（AGENTS.md §3）：
  [事実]=一次資料確認（URL/確認日/AOSP commit 併記）、[要検証]=要確認、[未確定]=仕様未決、
  該当なし=その項目が概念的に適用されない。推測で埋めない。
事実の根拠：
  - protectionLevel の "dangerous"/"signatureOrSystem" は AOSP core/res/AndroidManifest.xml
    commit 65a73f4（確認 2026-11-30）で確認した範囲を [事実] とする。未確認は [要検証]。
  - SMS/CALL_LOG 系の hard restricted は fact_check 第3回(C-13, 2026-11-29)/developer.android.com を根拠に [事実]。
  - FGS phoneCall/microphone 前提・Bluetooth 実行時許可・Role の一般アプリ可否は
    fact_check 第4回(2026-11-30) の一次資料を根拠に [事実]。
"""
import csv
import json
import os

FIELDS = [
    "権限ID", "正式権限名", "日本語名称", "概要", "できること", "できないこと", "権限分類",
    "必要性", "重要度", "対応機能ID", "対応要求仕様ID", "対応Androidバージョン", "追加APIレベル",
    "非推奨APIレベル", "廃止状況", "protectionLevel", "Manifest宣言方法", "実行時許可の必要性",
    "特別アクセスの必要性", "インストーラーallowlistの必要性", "システムアプリ限定の有無",
    "通信事業者権限の必要性", "標準電話アプリの役割の必要性", "標準SMSアプリの役割の必要性",
    "APK直接配布時の利用条件", "Google Play配布時の利用条件", "関連API", "関連クラス", "関連サービス",
    "関連ファイル", "権限取得状況", "権限拒否時の動作", "権限取消時の動作", "想定エラーコード",
    "エラー対処方法", "テスト項目", "テスト結果", "公式資料URL", "最終確認日", "技術検証状況", "採用区分",
]

REF_MANIFEST = "https://developer.android.com/reference/android/Manifest.permission"
REF_AOSP = "AOSP core/res/AndroidManifest.xml @65a73f4 (確認2026-11-30)"
TODAY = "2026-11-30"

# 分類プロファイル（既定値）。各権限で override する。
PROFILE = {
    "normal": dict(実行時許可の必要性="不要", 特別アクセスの必要性="不要",
                   インストーラーallowlistの必要性="不要", システムアプリ限定の有無="一般APK可",
                   通信事業者権限の必要性="不要", 標準電話アプリの役割の必要性="不要",
                   標準SMSアプリの役割の必要性="不要", APK直接配布時の利用条件="宣言で可",
                   Google_Play配布時の利用条件="可", 権限拒否時の動作="該当なし（宣言時付与）",
                   権限取消時の動作="該当なし"),
    "dangerous": dict(実行時許可の必要性="要", 特別アクセスの必要性="不要",
                      インストーラーallowlistの必要性="不要", システムアプリ限定の有無="一般APK可",
                      通信事業者権限の必要性="不要", 標準電話アプリの役割の必要性="不要",
                      標準SMSアプリの役割の必要性="不要", APK直接配布時の利用条件="OS実行時許可で可",
                      Google_Play配布時の利用条件="可（用途説明が必要な場合あり）",
                      権限拒否時の動作="該当機能を停止し説明表示（PERM_001）", 権限取消時の動作="該当機能を停止"),
    "dangerous-hard": dict(実行時許可の必要性="要", 特別アクセスの必要性="不要",
                           インストーラーallowlistの必要性="要（hard restricted・setWhitelistedRestrictedPermissions・ユーザー手動不可）[事実]",
                           システムアプリ限定の有無="一般APK可（ただし役割/allowlist条件あり）",
                           通信事業者権限の必要性="不要",
                           APK直接配布時の利用条件="allowlist依存・既定付与未確認[要検証]（要G3 POC・C-13）",
                           Google_Play配布時の利用条件="既定ハンドラ（役割）必須[事実]",
                           権限拒否時の動作="該当機能を停止（PERM_001/PERM_002）", 権限取消時の動作="該当機能を停止"),
    "signature": dict(実行時許可の必要性="該当なし（Serviceのandroid:permissionで宣言）",
                      特別アクセスの必要性="不要", インストーラーallowlistの必要性="該当なし",
                      システムアプリ限定の有無="システムがバインド・署名保護",
                      通信事業者権限の必要性="不要", APK直接配布時の利用条件="役割/システム前提",
                      Google_Play配布時の利用条件="役割前提",
                      権限拒否時の動作="該当なし", 権限取消時の動作="該当なし"),
    "priv": dict(実行時許可の必要性="該当なし", 特別アクセスの必要性="不要",
                 インストーラーallowlistの必要性="要（privileged permission allowlist /etc/permissions）[要検証]",
                 システムアプリ限定の有無="特権/システムアプリ限定（一般APK不可）",
                 通信事業者権限の必要性="条件により carrier privileges 代替あり[要検証]",
                 APK直接配布時の利用条件="一般APK不可", Google_Play配布時の利用条件="一般APK不可",
                 権限拒否時の動作="該当なし", 権限取消時の動作="該当なし"),
    "special": dict(実行時許可の必要性="該当なし（Special app access）",
                    特別アクセスの必要性="要（設定画面でユーザー付与）",
                    インストーラーallowlistの必要性="不要", システムアプリ限定の有無="一般APK可",
                    通信事業者権限の必要性="不要", APK直接配布時の利用条件="設定で付与",
                    Google_Play配布時の利用条件="可（ポリシー審査対象の場合あり）",
                    権限拒否時の動作="該当機能を停止", 権限取消時の動作="該当機能を停止"),
}

# 共通既定（全権限）
BASE = dict(
    対応要求仕様ID="[要検証]", 対応Androidバージョン="全対象帯[要検証]",
    追加APIレベル="[要検証]", 非推奨APIレベル="—", 廃止状況="有効",
    protectionLevel="[要検証]", 関連API="[要検証]", 関連クラス="[要検証]",
    関連サービス="該当なし", 関連ファイル="[未確定]", 権限取得状況="未取得",
    想定エラーコード="PERM_001", エラー対処方法="拒否時は該当機能停止・説明表示",
    テスト項目="権限要求/拒否/取消の動作（POC未採番）", テスト結果="未実施",
    公式資料URL=REF_MANIFEST, 最終確認日=TODAY, 技術検証状況="未着手",
)


def P(pid, name, jp, cls, feat, need, imp, adopt, **ov):
    r = dict.fromkeys(FIELDS, "")
    r.update(BASE)
    r.update(PROFILE[cls])
    # Google_Play配布時の利用条件 の別名吸収
    if "Google_Play配布時の利用条件" in r:
        r["Google Play配布時の利用条件"] = r.pop("Google_Play配布時の利用条件")
    r["権限ID"] = pid
    r["正式権限名"] = name
    r["日本語名称"] = jp
    r["権限分類"] = {"normal": "normal", "dangerous": "dangerous(runtime)",
                     "dangerous-hard": "dangerous(hard restricted)", "signature": "signature",
                     "priv": "signature|privileged", "special": "special(app access)"}[cls]
    r["Manifest宣言方法"] = ('<uses-permission android:name="android.permission.%s"/>' % name.split(".")[-1]) \
        if cls not in ("signature",) else ('Serviceの android:permission="android.permission.%s"' % name.split(".")[-1])
    r["必要性"] = need
    r["重要度"] = imp
    r["対応機能ID"] = feat
    r["採用区分"] = adopt
    r["権限取消時の動作"] = r.get("権限取消時の動作", "")
    for k, v in ov.items():
        r[k.replace("_", " ")] = v
    return r


PERMS = []
A = PERMS.append

# ── 連絡先 ───────────────────────────────────────────────
A(P("PRM-01", "android.permission.READ_CONTACTS", "連絡先読取", "dangerous", "F01,F02,F12", "必須", "高", "採用",
    概要="端末電話帳の読取", できること="連絡先の検索・表示", できないこと="書込（WRITE_CONTACTS が必要）",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    関連クラス="ContactsContract", 関連API="ContentResolver.query", 技術検証状況="確認済（protectionLevel）"))
A(P("PRM-02", "android.permission.WRITE_CONTACTS", "連絡先編集", "dangerous", "F01,F02", "必須", "高", "採用",
    概要="端末電話帳の編集", できること="連絡先の追加/更新/削除", できないこと="読取は READ_CONTACTS",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]", 関連クラス="ContactsContract"))
A(P("PRM-33", "android.permission.GET_ACCOUNTS", "アカウント取得", "dangerous", "F12,F16", "条件付き", "中", "検証待ち",
    概要="端末のアカウント一覧取得", できること="同期アカウントの列挙", できないこと="認証情報の取得",
    追加APIレベル="1[要検証]", 関連クラス="AccountManager"))

# ── 電話・通話 ───────────────────────────────────────────
A(P("PRM-03", "android.permission.CALL_PHONE", "直接発信", "dangerous", "F04,F05", "必須", "高", "採用",
    概要="ダイヤラを経由しない直接発信", できること="発信開始(承認済み対象)", できないこと="通話録音/番号偽装/緊急番号制限回避",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    関連クラス="TelecomManager", 関連API="TelecomManager.placeCall / Intent.ACTION_CALL",
    想定エラーコード="PERM_001,CALL_001,CALL_004", 技術検証状況="確認済（protectionLevel）"))
A(P("PRM-04", "android.permission.READ_PHONE_STATE", "通話/回線状態", "dangerous", "F04,F05,F13", "必須", "高", "採用",
    概要="通話・回線状態の読取", できること="通話状態/SIM状態の取得", できないこと="精密状態(READ_PRECISE_PHONE_STATEは特権)",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]", 関連クラス="TelephonyManager"))
A(P("PRM-05", "android.permission.READ_BASIC_PHONE_STATE", "基本電話状態", "dangerous", "F13", "条件付き", "中", "検証待ち",
    概要="基本的な電話状態の読取(細分化権限)", できること="一部状態の取得", できないこと="詳細な回線情報",
    protectionLevel="[要検証]（AOSPで要確認）", 追加APIレベル="[要検証]（細分化はAPI33前後の可能性・要確認）",
    関連クラス="TelephonyManager", 技術検証状況="調査中（§6 整合修正対象）"))
A(P("PRM-06", "android.permission.READ_PHONE_NUMBERS", "自回線番号", "dangerous", "F13", "条件付き", "中", "採用",
    概要="自端末の電話番号読取", できること="自回線番号の取得(取得不可の場合あり)", できないこと="他者番号の取得",
    追加APIレベル="26[要検証]", 関連クラス="TelephonyManager,SubscriptionManager"))
A(P("PRM-07", "android.permission.READ_CALL_LOG", "発着信履歴読取", "dangerous-hard", "F04", "条件付き", "中", "検証待ち",
    概要="通話履歴の読取(hard restricted)", できること="発着信履歴の取得", できないこと="Play公開時は役割なしで取得不可",
    追加APIレベル="16[要検証]", 標準電話アプリの役割の必要性="Play配布時は要(ROLE_DIALER)[事実]",
    関連クラス="CallLog.Calls", 想定エラーコード="PERM_001,PERM_002", 対応要求仕様ID="Q-043,Q-047(AP-05)"))
A(P("PRM-08", "android.permission.WRITE_CALL_LOG", "発着信履歴編集", "dangerous-hard", "F04", "任意", "低", "未採用（通常不要）",
    概要="通話履歴の編集(hard restricted)", できること="履歴の書込", できないこと="通常用途では不要",
    追加APIレベル="16[要検証]", 標準電話アプリの役割の必要性="Play配布時は要[事実]", 関連クラス="CallLog.Calls"))
A(P("PRM-34", "android.permission.PROCESS_OUTGOING_CALLS", "発信傍受(非推奨)", "dangerous", "F04", "任意", "低", "原則不採用",
    概要="発信のブロードキャスト傍受", できること="発信番号の取得/改変(旧方式)", できないこと="API29+で非推奨。CallRedirectionService へ移行",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    非推奨APIレベル="29[要検証]", 廃止状況="非推奨",
    備考上書き=None, エラー対処方法="CallRedirectionService(ROLE_CALL_REDIRECTION)へ移行"))
A(P("PRM-35", "android.permission.ANSWER_PHONE_CALLS", "着信応答", "dangerous", "F04", "条件付き", "中", "検証待ち",
    概要="プログラムからの着信応答/拒否", できること="着信の応答/終了", できないこと="任意通話の録音",
    追加APIレベル="26[要検証]", 関連クラス="TelecomManager"))
A(P("PRM-36", "android.permission.ADD_VOICEMAIL", "ボイスメール追加", "dangerous", "F04", "任意", "低", "未採用",
    概要="ボイスメールの追加", できること="VVM の挿入", できないこと="本プロジェクト要求外",
    追加APIレベル="14[要検証]", 関連クラス="VoicemailContract"))
A(P("PRM-37", "android.permission.ACCEPT_HANDOVER", "通話ハンドオーバー", "dangerous", "F14,F15", "条件付き", "低", "検証待ち",
    概要="別アプリからの通話引継ぎ受諾", できること="通話のハンドオーバー", できないこと="—",
    追加APIレベル="28[要検証]", 関連クラス="TelecomManager"))
A(P("PRM-38", "android.permission.CALL_PRIVILEGED", "特権発信", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="緊急番号含む特権発信", できること="確認画面を経ない特権発信", できないこと="一般APK不可",
    protectionLevel='signatureOrSystem [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    技術検証状況="確認済（特権）"))
A(P("PRM-39", "android.permission.MODIFY_PHONE_STATE", "電話状態変更", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="電話状態の変更(特権)", できること="回線制御", できないこと="一般APK不可",
    追加APIレベル="1[要検証]"))
A(P("PRM-32", "android.permission.READ_PRECISE_PHONE_STATE", "精密電話状態", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="精密な電話状態(特権)", できること="詳細な通話状態", できないこと="一般APK不可",
    追加APIレベル="[要検証]"))
A(P("PRM-40", "android.permission.READ_PRIVILEGED_PHONE_STATE", "特権電話状態", "priv", "F13", "原則不採用", "低", "原則不採用",
    概要="特権的な電話/SIM情報", できること="識別子等の取得", できないこと="一般APK不可",
    追加APIレベル="[要検証]"))

# ── SMS / MMS ───────────────────────────────────────────
A(P("PRM-09", "android.permission.SEND_SMS", "SMS送信", "dangerous-hard", "F06", "条件付き", "高", "検証待ち",
    概要="SMS 送信(hard restricted)", できること="SMS 送信(承認済み対象)", できないこと="無差別送信/Play役割なし",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    標準SMSアプリの役割の必要性="Play配布時は要(ROLE_SMS)[事実]", 関連クラス="SmsManager",
    想定エラーコード="PERM_001,MSG_001,MSG_005", 対応要求仕様ID="Q-043,Q-047(AP-05)",
    技術検証状況="確認済（protectionLevel/制限）"))
A(P("PRM-10", "android.permission.READ_SMS", "SMS読取", "dangerous-hard", "F08", "条件付き", "中", "検証待ち",
    概要="SMS 履歴の読取(hard restricted)", できること="SMS/MMS の読取", できないこと="Play役割なしで不可",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    標準SMSアプリの役割の必要性="Play配布時は要[事実]", 関連クラス="Telephony.Sms"))
A(P("PRM-11", "android.permission.RECEIVE_SMS", "SMS受信", "dangerous-hard", "F08", "条件付き", "中", "検証待ち",
    概要="SMS 受信(hard restricted)", できること="受信SMSの取得", できないこと="Play役割なしで不可",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]",
    標準SMSアプリの役割の必要性="Play配布時は要[事実]", 関連クラス="Telephony.Sms"))
A(P("PRM-12", "android.permission.RECEIVE_MMS", "MMS受信", "dangerous-hard", "F08", "条件付き", "低", "検証待ち",
    概要="MMS 受信(hard restricted)", できること="受信MMSの取得", できないこと="Play役割前提",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]", 関連クラス="Telephony.Mms"))
A(P("PRM-13", "android.permission.RECEIVE_WAP_PUSH", "WAP Push受信", "dangerous-hard", "F08", "条件付き", "低", "検証待ち",
    概要="WAP Push 受信(hard restricted)", できること="MMS通知等の受信", できないこと="Play役割前提",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]"))
A(P("PRM-41", "android.permission.SEND_RESPOND_VIA_MESSAGE", "クイック返信受信", "signature", "F08", "条件付き", "低", "検証待ち",
    概要="respond-via-message の受信(署名)", できること="通話中クイック返信のIntent受信", できないこと="一般送信ではない",
    追加APIレベル="18[要検証]", 関連サービス="respond-via-message Service(ROLE_SMS要件)"))

# ── RCS / IMS ───────────────────────────────────────────
A(P("PRM-31", "android.permission.ACCESS_RCS_USER_CAPABILITY_EXCHANGE", "RCS能力交換", "priv", "F07", "原則不採用", "中", "原則不採用",
    概要="RCS UCE の利用(特権/役割条件)", できること="能力交換の照会", できないこと="一般APKで自由利用不可/RCS実送信は公開APIなし(C-1)",
    追加APIレベル="31[要検証]", 関連クラス="RcsUceAdapter,ImsRcsManager", 技術検証状況="確認済（制限・C-1）"))
A(P("PRM-42", "android.permission.PERFORM_IMS_SINGLE_REGISTRATION", "IMS単一登録", "priv", "F07", "原則不採用", "低", "原則不採用",
    概要="IMS 単一登録(特権)", できること="IMS登録制御", できないこと="一般APK不可", 追加APIレベル="31[要検証]"))

# ── SIM / eSIM ──────────────────────────────────────────
A(P("PRM-43", "android.permission.WRITE_EMBEDDED_SUBSCRIPTIONS", "eSIM書込", "priv", "F13", "原則不採用", "低", "原則不採用",
    概要="eSIM プロファイル書込(特権)", できること="eSIM 操作", できないこと="一般APK不可(キャリア権限等が必要)",
    追加APIレベル="28[要検証]", 関連クラス="EuiccManager"))

# ── 音声 ─────────────────────────────────────────────────
A(P("PRM-21", "android.permission.RECORD_AUDIO", "音声入力", "dangerous", "F14", "条件付き", "中", "検証待ち",
    概要="マイク入力(VoIP用・通話録音権限ではない)", できること="VoIP音声入力", できないこと="一般通話の録音",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]", 技術検証状況="確認済（protectionLevel）"))
A(P("PRM-22", "android.permission.MODIFY_AUDIO_SETTINGS", "音声設定変更", "normal", "F14", "条件付き", "低", "検証待ち",
    概要="音声ルーティング等の変更", できること="スピーカ/マイク経路の設定", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-44", "android.permission.CAPTURE_AUDIO_OUTPUT", "音声出力キャプチャ", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="音声出力のキャプチャ(特権)", できること="出力録音", できないこと="一般APK不可", 追加APIレベル="19[要検証]"))

# ── FGS 基本 + 種別（§6: 基本権限と種別権限を分離） ──────────
A(P("PRM-18", "android.permission.FOREGROUND_SERVICE", "FGS基本", "normal", "F05,F06,F14", "必須", "高", "採用",
    概要="フォアグラウンドサービスの基本権限", できること="FGS 起動(API28+)", できないこと="API34+は種別権限が別途必要",
    追加APIレベル="28[要検証]", 関連API="ServiceCompat.startForeground"))
A(P("PRM-19", "android.permission.FOREGROUND_SERVICE_PHONE_CALL", "通話FGS", "normal", "F05,F14", "条件付き", "中", "検証待ち",
    概要="FGS 種別 phoneCall", できること="通話継続(ConnectionService)", できないこと="前提(MANAGE_OWN_CALLS/ROLE_DIALER)なしの起動",
    追加APIレベル="34 [事実]（FGS service types, 2026-11-30）", 対応Androidバージョン="API34+で種別宣言必須",
    Manifest宣言方法='<uses-permission .../> ＋ <service android:foregroundServiceType="phoneCall"/>',
    標準電話アプリの役割の必要性="MANAGE_OWN_CALLS で代替可(ROLE_DIALERは選択肢)[事実]",
    関連サービス="通話継続FGS(ConnectionService)", 技術検証状況="確認済（前提・APIレベル）"))
A(P("PRM-20", "android.permission.FOREGROUND_SERVICE_MICROPHONE", "マイクFGS", "normal", "F14", "条件付き", "中", "検証待ち",
    概要="FGS 種別 microphone", できること="BGマイク継続", できないこと="RECORD_AUDIO無し/while-in-use制限でのBG起動",
    追加APIレベル="34 [事実]（FGS service types, 2026-11-30）",
    Manifest宣言方法='<uses-permission .../> ＋ <service android:foregroundServiceType="microphone"/>',
    関連サービス="マイクFGS", 技術検証状況="確認済（前提・APIレベル）"))
for pid, nm, jp, ft, note, adopt in [
    ("PRM-45", "FOREGROUND_SERVICE_DATA_SYNC", "同期FGS", "F16", "API35でタイムアウト制限[要検証]", "検証待ち"),
    ("PRM-46", "FOREGROUND_SERVICE_CONNECTED_DEVICE", "接続機器FGS", "F14,F15", "BT/周辺機器連携", "検証待ち"),
    ("PRM-47", "FOREGROUND_SERVICE_SPECIAL_USE", "特殊用途FGS", "F20", "用途審査が厳格[要検証]", "検証待ち"),
    ("PRM-48", "FOREGROUND_SERVICE_REMOTE_MESSAGING", "遠隔メッセージFGS", "F06,F08", "—", "未採用"),
    ("PRM-49", "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "メディア再生FGS", "—", "本要求外", "未採用"),
    ("PRM-50", "FOREGROUND_SERVICE_SYSTEM_EXEMPTED", "システム免除FGS", "—", "特権的・一般不可寄り[要検証]", "原則不採用"),
    ("PRM-51", "FOREGROUND_SERVICE_CAMERA", "カメラFGS", "—", "本要求外", "未採用"),
    ("PRM-52", "FOREGROUND_SERVICE_LOCATION", "位置FGS", "—", "位置は原則不採用", "原則不採用"),
    ("PRM-53", "FOREGROUND_SERVICE_HEALTH", "ヘルスFGS", "—", "本要求外", "未採用"),
    ("PRM-54", "FOREGROUND_SERVICE_MEDIA_PROJECTION", "画面投影FGS", "—", "本要求外", "未採用"),
    ("PRM-55", "FOREGROUND_SERVICE_MEDIA_PROCESSING", "メディア処理FGS", "—", "本要求外", "未採用"),
]:
    A(P(pid, "android.permission.%s" % nm, jp, "normal", ft, "任意", "低", adopt,
        概要="FGS 種別権限(API34+)", できること="対応種別のFGS起動", できないこと="他種別には不可",
        追加APIレベル="34[要検証]", 対応Androidバージョン="API34+", エラー対処方法=note))

# ── 通知 ─────────────────────────────────────────────────
A(P("PRM-17", "android.permission.POST_NOTIFICATIONS", "通知表示", "dangerous", "F05,F06,F11", "必須", "高", "採用",
    概要="通知の表示(Android13+)", できること="通知の掲示", できないこと="通知ポリシー変更(別権限)",
    追加APIレベル="33[要検証]", protectionLevel="dangerous[要検証]"))
A(P("PRM-56", "android.permission.ACCESS_NOTIFICATION_POLICY", "通知ポリシー", "normal", "F11", "任意", "低", "未採用",
    概要="DND等の通知ポリシー参照/変更", できること="割込許可の制御", できないこと="—", 追加APIレベル="23[要検証]"))
A(P("PRM-57", "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", "通知リスナ接続", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="通知リスナSにシステムが接続", できること="他アプリ通知の取得", できないこと="プライバシー影響大・本要求外",
    追加APIレベル="18[要検証]", 関連サービス="NotificationListenerService"))

# ── ネットワーク / Bluetooth / Wi-Fi ───────────────────────
A(P("PRM-15", "android.permission.INTERNET", "ネット通信", "normal", "F16,F19,F20", "必須", "高", "採用",
    概要="インターネット通信", できること="API/同期通信", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-16", "android.permission.ACCESS_NETWORK_STATE", "接続状態", "normal", "F16,F19,F20", "必須", "中", "採用",
    概要="ネットワーク接続状態の取得", できること="接続可否の判定", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-23", "android.permission.BLUETOOTH_CONNECT", "BT接続", "dangerous", "F14", "条件付き", "中", "検証待ち",
    概要="ペア済BT機器との通信(Nearby devices)", できること="BT通話機器接続", できないこと="位置導出(別フラグ)",
    追加APIレベル="31 [事実]（Bluetooth permissions, 2026-11-30）", protectionLevel="dangerous(runtime)[事実]",
    技術検証状況="確認済（runtime/対象API）"))
A(P("PRM-58", "android.permission.BLUETOOTH_SCAN", "BTスキャン", "dangerous", "F14", "任意", "低", "未採用",
    概要="BT 機器探索(Nearby devices)", できること="BLE/周辺機器探索", できないこと="本要求では通話機器接続が主",
    追加APIレベル="31 [事実]（Bluetooth permissions）"))
A(P("PRM-59", "android.permission.BLUETOOTH_ADVERTISE", "BTアドバタイズ", "dangerous", "—", "任意", "低", "未採用",
    概要="BT で自端末を可視化", できること="アドバタイズ", できないこと="本要求外", 追加APIレベル="31 [事実]（Bluetooth permissions）"))
A(P("PRM-60", "android.permission.BLUETOOTH", "BT(旧)", "dangerous", "F14", "任意", "低", "未採用（legacy）",
    概要="旧BT権限(API30以下)", できること="旧API互換", できないこと="API31+はNearby系へ",
    protectionLevel='dangerous [事実]（%s・legacy）' % REF_AOSP, 追加APIレベル="1[要検証]",
    廃止状況="legacy(maxSdk30運用)", Manifest宣言方法='<uses-permission ... android:maxSdkVersion="30"/>'))
A(P("PRM-61", "android.permission.BLUETOOTH_ADMIN", "BT管理(旧)", "dangerous", "F14", "任意", "低", "未採用（legacy）",
    概要="旧BT管理権限(API30以下)", できること="旧API互換", できないこと="API31+は不要",
    protectionLevel='dangerous [事実]（%s・legacy）' % REF_AOSP, 追加APIレベル="3[要検証]",
    廃止状況="legacy(maxSdk30運用)"))
A(P("PRM-62", "android.permission.ACCESS_WIFI_STATE", "Wi-Fi状態", "normal", "F14", "任意", "低", "未採用",
    概要="Wi-Fi 状態の取得", できること="接続状態の判定", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-63", "android.permission.CHANGE_WIFI_STATE", "Wi-Fi変更", "normal", "—", "任意", "低", "未採用",
    概要="Wi-Fi 接続の変更", できること="接続制御", できないこと="本要求外", 追加APIレベル="1[要検証]"))
A(P("PRM-64", "android.permission.CHANGE_NETWORK_STATE", "NW変更", "normal", "—", "任意", "低", "未採用",
    概要="ネットワーク状態の変更", できること="接続要求", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-65", "android.permission.NEARBY_WIFI_DEVICES", "近接Wi-Fi", "dangerous", "—", "任意", "低", "未採用",
    概要="近接Wi-Fi機器へのアクセス(Android13+)", できること="近接Wi-Fi検出", できないこと="位置導出(別フラグ)",
    追加APIレベル="33[要検証]"))
A(P("PRM-66", "android.permission.CHANGE_WIFI_MULTICAST_STATE", "マルチキャスト", "normal", "F15", "任意", "低", "未採用",
    概要="Wi-Fi マルチキャスト受信", できること="mDNS 等の受信", できないこと="—", 追加APIレベル="4[要検証]"))

# ── 位置（原則不採用） ─────────────────────────────────────
A(P("PRM-67", "android.permission.ACCESS_FINE_LOCATION", "精密位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="精密位置情報", できること="GPS位置取得", できないこと="本要求に不要・取得しない方針",
    protectionLevel="dangerous[要検証]", 追加APIレベル="1[要検証]"))
A(P("PRM-68", "android.permission.ACCESS_COARSE_LOCATION", "粗位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="粗位置情報", できること="概略位置取得", できないこと="本要求に不要", 追加APIレベル="1[要検証]"))

# ── システム・通知・アラーム・画面 ───────────────────────────
A(P("PRM-25", "android.permission.WAKE_LOCK", "ウェイクロック", "normal", "F14", "条件付き", "中", "検証待ち",
    概要="CPU/画面のスリープ抑止(通話中の維持等)", できること="通話/処理中のスリープ防止", できないこと="常時保持は非推奨・バッテリ影響",
    追加APIレベル="1[要検証]", エラー対処方法="必要時のみ取得し早期解放(§6 用途明確化)", 技術検証状況="用途明確化済"))
A(P("PRM-26", "android.permission.VIBRATE", "バイブ", "normal", "F05", "条件付き", "低", "検証待ち",
    概要="バイブレーション", できること="着信/通知の振動", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-69", "android.permission.RECEIVE_BOOT_COMPLETED", "起動時受信", "normal", "F16", "条件付き", "中", "検証待ち",
    概要="端末起動完了の受信", できること="起動時の同期再開等", できないこと="Android15+は通話FGSのBOOT起動不可[事実]",
    追加APIレベル="1[要検証]", エラー対処方法="BOOT_COMPLETEDからのFGS起動制限に留意"))
A(P("PRM-70", "android.permission.USE_FULL_SCREEN_INTENT", "全画面通知", "normal", "F04,F05", "条件付き", "中", "検証待ち",
    概要="全画面インテント(着信画面等)", できること="着信の全画面表示", できないこと="Android14+は用途制限/審査[要検証]",
    追加APIレベル="29[要検証]"))
A(P("PRM-71", "android.permission.SCHEDULE_EXACT_ALARM", "正確アラーム", "special", "F11", "条件付き", "中", "検証待ち",
    概要="正確な時刻アラーム(Special access)", できること="厳密スケジュール発火", できないこと="Play審査/USE_EXACT_ALARMの検討",
    追加APIレベル="31[要検証]"))
A(P("PRM-72", "android.permission.USE_EXACT_ALARM", "正確アラーム(宣言)", "normal", "F11", "条件付き", "中", "検証待ち",
    概要="正確アラーム(API33+・用途限定で宣言可)", できること="アラーム/通話予約", できないこと="Playは用途要件[要検証]",
    追加APIレベル="33[要検証]"))
A(P("PRM-73", "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "電池最適化除外", "special", "F05,F14", "条件付き", "低", "検証待ち",
    概要="電池最適化の除外要求(Special access)", できること="Dozeの影響緩和", できないこと="Play審査・濫用禁止",
    追加APIレベル="23[要検証]"))
A(P("PRM-74", "android.permission.SYSTEM_ALERT_WINDOW", "重ね表示", "special", "—", "原則不採用", "低", "原則不採用",
    概要="他アプリ上への重ね描画(Special access)", できること="オーバーレイ表示", できないこと="本要求外・審査厳格",
    追加APIレベル="1[要検証]"))
A(P("PRM-75", "android.permission.QUERY_ALL_PACKAGES", "全アプリ照会", "special", "—", "原則不採用", "低", "原則不採用",
    概要="全インストールアプリの照会", できること="パッケージ一覧取得", できないこと="Playポリシー制限・原則回避(<queries>で代替)",
    追加APIレベル="30[要検証]"))

# ── ストレージ / メディア（CSV入出力は SAF/PhotoPicker 優先） ─
A(P("PRM-76", "android.permission.READ_EXTERNAL_STORAGE", "外部ストレージ読取(旧)", "dangerous", "F03", "原則不採用", "低", "原則不採用",
    概要="外部ストレージ読取(legacy)", できること="旧API互換", できないこと="API33+はREAD_MEDIA_*/SAFへ。全ファイル要求しない",
    protectionLevel="dangerous[要検証]", 追加APIレベル="16[要検証]", 非推奨APIレベル="33[要検証]", 廃止状況="非推奨(maxSdk32運用)"))
A(P("PRM-77", "android.permission.WRITE_EXTERNAL_STORAGE", "外部ストレージ書込(旧)", "dangerous", "F03", "原則不採用", "低", "原則不採用",
    概要="外部ストレージ書込(legacy)", できること="旧API互換", できないこと="Scoped Storageで実質無効。CSVはSAF",
    protectionLevel="dangerous[要検証]", 追加APIレベル="4[要検証]", 非推奨APIレベル="30[要検証]", 廃止状況="非推奨"))
A(P("PRM-78", "android.permission.READ_MEDIA_IMAGES", "画像読取", "dangerous", "F02", "任意", "低", "未採用",
    概要="画像メディア読取(API33+)", できること="写真の読取", できないこと="Photo Picker で代替可(権限不要)",
    追加APIレベル="33[要検証]"))
A(P("PRM-79", "android.permission.READ_MEDIA_VIDEO", "動画読取", "dangerous", "—", "任意", "低", "未採用",
    概要="動画メディア読取(API33+)", できること="動画の読取", できないこと="本要求外", 追加APIレベル="33[要検証]"))
A(P("PRM-80", "android.permission.READ_MEDIA_AUDIO", "音声読取", "dangerous", "—", "任意", "低", "未採用",
    概要="音声メディア読取(API33+)", できること="音声ファイル読取", できないこと="本要求外", 追加APIレベル="33[要検証]"))
A(P("PRM-81", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED", "選択画像読取", "dangerous", "F02", "任意", "低", "検証待ち",
    概要="ユーザー選択メディアの部分許可(API34+)", できること="選択した写真のみ読取", できないこと="全件アクセスではない",
    追加APIレベル="34[要検証]"))
A(P("PRM-82", "android.permission.MANAGE_EXTERNAL_STORAGE", "全ファイル管理", "special", "—", "原則不採用", "低", "原則不採用",
    概要="全ファイルアクセス(Special access)", できること="広範なファイル操作", できないこと="Play審査極めて厳格・要求しない方針(AGENTS)",
    追加APIレベル="30[要検証]"))
A(P("PRM-83", "android.permission.ACCESS_MEDIA_LOCATION", "メディア位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="メディアの位置メタデータ", できること="EXIF位置の取得", できないこと="本要求外", 追加APIレベル="29[要検証]"))

# ── 認証 / アカウント ───────────────────────────────────────
A(P("PRM-27", "android.permission.USE_BIOMETRIC", "生体認証", "normal", "F21", "任意", "中", "検証待ち",
    概要="生体認証の利用", できること="指紋/顔での本人確認", できないこと="資格情報の保存(Keystore別)",
    追加APIレベル="28[要検証]", protectionLevel="normal[要検証]", 関連クラス="BiometricPrompt", 技術検証状況="調査中（§6 要確認）"))
A(P("PRM-84", "android.permission.USE_FINGERPRINT", "指紋(非推奨)", "normal", "F21", "原則不採用", "低", "原則不採用",
    概要="指紋認証(旧)", できること="指紋認証", できないこと="API28で非推奨→USE_BIOMETRIC",
    追加APIレベル="23[要検証]", 非推奨APIレベル="28[要検証]", 廃止状況="非推奨"))
A(P("PRM-85", "android.permission.READ_SYNC_SETTINGS", "同期設定読取", "normal", "F16", "条件付き", "低", "検証待ち",
    概要="同期設定の読取", できること="同期状態の取得", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-86", "android.permission.WRITE_SYNC_SETTINGS", "同期設定書込", "normal", "F16", "条件付き", "低", "検証待ち",
    概要="同期設定の変更", できること="同期の有効化", できないこと="—", 追加APIレベル="1[要検証]"))
A(P("PRM-87", "android.permission.MANAGE_ACCOUNTS", "アカウント管理(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="アカウント管理(旧)", できること="アカウント追加/削除", できないこと="API22で非推奨",
    追加APIレベル="5[要検証]", 非推奨APIレベル="22[要検証]", 廃止状況="非推奨"))
A(P("PRM-88", "android.permission.AUTHENTICATE_ACCOUNTS", "認証(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="アカウント認証(旧)", できること="独自認証", できないこと="API22で非推奨",
    追加APIレベル="5[要検証]", 非推奨APIレベル="22[要検証]", 廃止状況="非推奨"))
A(P("PRM-89", "android.permission.USE_CREDENTIALS", "資格情報(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="資格情報の使用(旧)", できること="トークン要求", できないこと="API22で非推奨",
    追加APIレベル="5[要検証]", 非推奨APIレベル="22[要検証]", 廃止状況="非推奨"))

# ── サービス接続保護（signature・Serviceに宣言） ──────────────
A(P("PRM-28", "android.permission.CAMERA", "カメラ", "dangerous", "F02", "任意", "低", "未採用（採用時のみ）",
    概要="カメラ(写真/QR採用時のみ)", できること="撮影/QR読取", できないこと="採用しない限り不要",
    protectionLevel='dangerous [事実]（%s）' % REF_AOSP, 追加APIレベル="1[要検証]", 関連クラス="CameraX/Camera2"))
A(P("PRM-29", "android.permission.BIND_INCALL_SERVICE", "通話UI接続保護", "signature", "F04,F05", "条件付き", "中", "検証待ち",
    概要="InCallServiceへシステムが接続する保護", できること="標準電話の通話UI提供", できないこと="アプリが取得する権限ではない",
    追加APIレベル="23[要検証]", 標準電話アプリの役割の必要性="ROLE_DIALER前提", 関連サービス="InCallService"))
A(P("PRM-30", "android.permission.BIND_SCREENING_SERVICE", "着信判定接続保護", "signature", "F04", "条件付き", "中", "検証待ち",
    概要="CallScreeningServiceの保護", できること="着信判定/発信者識別", できないこと="アプリが取得する権限ではない",
    追加APIレベル="24[要検証]", 標準電話アプリの役割の必要性="ROLE_CALL_SCREENING前提", 関連サービス="CallScreeningService"))
A(P("PRM-90", "android.permission.BIND_CALL_REDIRECTION_SERVICE", "発信リダイレクト保護", "signature", "F05", "原則不採用", "低", "原則不採用",
    概要="CallRedirectionServiceの保護", できること="発信の許可/再経路/取消", できないこと="過剰権限の可能性・要検討",
    追加APIレベル="29[要検証]", 標準電話アプリの役割の必要性="ROLE_CALL_REDIRECTION前提", 関連サービス="CallRedirectionService"))
A(P("PRM-91", "android.permission.BIND_TELECOM_CONNECTION_SERVICE", "通話接続保護", "signature", "F14", "条件付き", "中", "検証待ち",
    概要="ConnectionServiceの保護", できること="自己管理通話/通話継続", できないこと="アプリが取得する権限ではない",
    追加APIレベル="23[要検証]", 関連サービス="ConnectionService"))
A(P("PRM-92", "android.permission.BIND_VISUAL_VOICEMAIL_SERVICE", "VVM接続保護", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="VisualVoicemailServiceの保護", できること="VVM連携", できないこと="本要求外", 追加APIレベル="26[要検証]"))
A(P("PRM-93", "android.permission.BIND_CARRIER_SERVICES", "キャリアサービス接続", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="キャリアサービスの保護(特権的)", できること="キャリア連携", できないこと="一般APK不可寄り[要検証]", 追加APIレベル="23[要検証]"))
A(P("PRM-24", "android.permission.MANAGE_OWN_CALLS", "自己管理通話", "normal", "F14,F15", "条件付き", "中", "検証待ち",
    概要="自アプリ通話の自己管理(VoIP)", できること="自己管理ConnectionServiceの通話", できないこと="標準電話の置換ではない",
    追加APIレベル="26[要検証]", 関連クラス="ConnectionService,TelecomManager"))

# 検証：重複ID・件数
ids = [p["権限ID"] for p in PERMS]
assert len(ids) == len(set(ids)), "duplicate PRM id: %s" % [i for i in ids if ids.count(i) > 1]

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "docs")
with open(os.path.join(OUT, "permission_ledger.csv"), "w", encoding="utf-8-sig", newline="") as f:
    w = csv.DictWriter(f, fieldnames=FIELDS)
    w.writeheader()
    for p in PERMS:
        w.writerow({k: p.get(k, "") for k in FIELDS})
with open(os.path.join(OUT, "permission_ledger.json"), "w", encoding="utf-8") as f:
    json.dump({"fields": FIELDS, "as_of": TODAY, "count": len(PERMS),
               "permissions": [{k: p.get(k, "") for k in FIELDS} for p in PERMS]},
              f, ensure_ascii=False, indent=1)

# 集計
def cnt(key, val):
    return sum(1 for p in PERMS if val in p.get(key, ""))
adopt_vals = {}
for p in PERMS:
    adopt_vals[p["採用区分"]] = adopt_vals.get(p["採用区分"], 0) + 1
verified = sum(1 for p in PERMS if "[事実]" in p.get("protectionLevel", ""))
print("権限総数:", len(PERMS))
print("採用区分:", adopt_vals)
print("protectionLevel [事実] 確認済:", verified)
print("hard restricted:", cnt("権限分類", "hard restricted"))
print("signature系:", cnt("権限分類", "signature"))
print("normal:", sum(1 for p in PERMS if p["権限分類"] == "normal"))
print("dangerous(runtime):", sum(1 for p in PERMS if p["権限分類"] == "dangerous(runtime)"))
