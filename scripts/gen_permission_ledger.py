#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""permission_ledger の機械可読台帳（CSV/JSON）を生成する（v2・独立レビュー反映）。

方針（AGENTS.md §3・独立レビュー 2026-11-30 反映）：
  - 採用の有無に関わらず関連全権限を調査対象として登録。
  - **分類プロファイルの既定値を「確認済み事実」として提示しない**。版/権限依存の項目は既定で [要検証]。
    確認できたものだけ [事実]（出典・確認日を値内に併記）。「記入済み」と「事実確認済み」は区別する。
  - protectionLevel / permissionFlags は **現行 AOSP main**（frameworks/base core/res/AndroidManifest.xml・
    確認 2026-11-30）で確認できた範囲のみ [事実]。旧版(65a73f4)単独では事実確定しない（レビュー指摘）。
  - 既存 ID（PRM-01〜32）は維持。ANSWER_PHONE_CALLS は PRM-14（復元）。PRM-35 は欠番（再利用しない）。
  - 追加 API レベル等は Manifest.permission リファレンス未照合のため原則 [要検証]。
出典タグ：SRC_MAIN（現行）／RELEASE_TAG（再ピン対象）。SHA は gitiles 解決が必要なため [要検証:SHA]。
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
REF = "https://developer.android.com/reference/android/Manifest.permission"
SRC_MAIN = "AOSP frameworks/base main core/res/AndroidManifest.xml (確認2026-11-30)"
RELEASE_TAG = "android-16.0.0_r4(再ピン対象・SHA[要検証])"
TODAY = "2026-11-30"
TBD = "[要検証]"

# ── 現行 main で確認した protectionLevel / permissionFlags（[事実]） ──────────
# 値: (protectionLevel, flags)。flags が "" は宣言なし。出典は SRC_MAIN。
VERIFIED = {
    "READ_CONTACTS": ("dangerous", ""),
    "WRITE_CONTACTS": ("dangerous", ""),
    "CALL_PHONE": ("dangerous", "costsMoney"),
    "READ_PHONE_STATE": ("dangerous", ""),
    "READ_PHONE_NUMBERS": ("dangerous|instant", ""),
    "READ_CALL_LOG": ("dangerous", "hardRestricted"),
    "WRITE_CALL_LOG": ("dangerous", "hardRestricted"),
    "PROCESS_OUTGOING_CALLS": ("dangerous", "hardRestricted"),
    "SEND_SMS": ("dangerous", "costsMoney|hardRestricted"),
    "READ_SMS": ("dangerous", "hardRestricted"),
    "RECEIVE_SMS": ("dangerous", "hardRestricted"),
    "RECEIVE_MMS": ("dangerous", "hardRestricted"),
    "RECEIVE_WAP_PUSH": ("dangerous", "hardRestricted"),
    "READ_CELL_BROADCASTS": ("dangerous", "hardRestricted"),
    "ADD_VOICEMAIL": ("dangerous", ""),
    "RECORD_AUDIO": ("dangerous|instant", ""),
    "CAMERA": ("dangerous|instant", ""),
    "ANSWER_PHONE_CALLS": ("dangerous|runtime", ""),
    "ACCEPT_HANDOVER": ("dangerous", ""),
    "MANAGE_OWN_CALLS": ("normal", ""),
    "READ_PRECISE_PHONE_STATE": ("signature|privileged", ""),
    "POST_NOTIFICATIONS": ("dangerous|instant", ""),
    "BLUETOOTH_CONNECT": ("dangerous", ""),
    "BLUETOOTH_SCAN": ("dangerous", ""),
    "BLUETOOTH_ADVERTISE": ("dangerous", ""),
    "NEARBY_WIFI_DEVICES": ("dangerous", ""),
    "USE_BIOMETRIC": ("normal", ""),
    "USE_FINGERPRINT": ("normal", ""),
    "CHANGE_NETWORK_STATE": ("normal", ""),
    "RECEIVE_BOOT_COMPLETED": ("normal", ""),
    "SCHEDULE_EXACT_ALARM": ("signature|privileged|appop", ""),
    "USE_EXACT_ALARM": ("normal", ""),
    "READ_SYNC_SETTINGS": ("normal", ""),
    "WRITE_SYNC_SETTINGS": ("normal", ""),
    "READ_SYNC_STATS": ("normal", ""),
    "FOREGROUND_SERVICE": ("normal|instant", ""),
    "FOREGROUND_SERVICE_PHONE_CALL": ("normal|instant", ""),
    "FOREGROUND_SERVICE_MICROPHONE": ("normal|instant", ""),
    "FOREGROUND_SERVICE_DATA_SYNC": ("normal|instant", ""),
    "FOREGROUND_SERVICE_CONNECTED_DEVICE": ("normal|instant", ""),
    "FOREGROUND_SERVICE_SPECIAL_USE": ("normal|appop|instant", ""),
    "USE_FULL_SCREEN_INTENT": ("normal|appop", ""),
    "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS": ("normal", ""),
    "QUERY_ALL_PACKAGES": ("normal", ""),
    "PACKAGE_USAGE_STATS": ("signature|privileged|development|appop|retailDemo", ""),
    "ACCESS_FINE_LOCATION": ("dangerous|instant", ""),
    "ACCESS_COARSE_LOCATION": ("dangerous|instant", ""),
    "ACCESS_BACKGROUND_LOCATION": ("dangerous|instant", "hardRestricted"),
    "ACCESS_MEDIA_LOCATION": ("dangerous", ""),
}
# 既知の非推奨（SDK アノテーション。確認は [要検証] 付きで記載）
DEPRECATED = {"USE_FINGERPRINT": "28", "PROCESS_OUTGOING_CALLS": "29",
              "MANAGE_ACCOUNTS": "22", "AUTHENTICATE_ACCOUNTS": "22", "USE_CREDENTIALS": "22"}

# 分類 → 既定（事実と誤認させない中立値）。版/権限依存は [要検証]。
PROFILE = {
    "normal": dict(実行時許可の必要性="不要（normal）", 特別アクセスの必要性="不要",
                   インストーラーallowlistの必要性="不要", システムアプリ限定の有無="一般APK可",
                   APK直接配布時の利用条件="宣言で可", Google_Play配布時の利用条件="可（個別ポリシー要確認）"+TBD,
                   権限拒否時の動作="該当なし（宣言時付与）", 権限取消時の動作="該当なし"),
    "dangerous": dict(実行時許可の必要性="要（runtime）", 特別アクセスの必要性="不要",
                      インストーラーallowlistの必要性="不要", システムアプリ限定の有無="一般APK可",
                      APK直接配布時の利用条件="OS実行時許可で可", Google_Play配布時の利用条件="可（個別ポリシー要確認）"+TBD,
                      権限拒否時の動作="該当機能停止（PERM_001）", 権限取消時の動作="該当機能停止"),
    "dangerous-hard": dict(実行時許可の必要性="要（runtime）", 特別アクセスの必要性="不要",
                           インストーラーallowlistの必要性="要（hardRestricted・setWhitelistedRestrictedPermissions・ユーザー手動不可）[事実:main]",
                           システムアプリ限定の有無="一般APK可（役割/allowlist条件あり）",
                           APK直接配布時の利用条件="allowlist依存・既定付与"+TBD+"（要G3 POC・C-13）",
                           Google_Play配布時の利用条件="既定ハンドラ（役割）必須[事実]",
                           権限拒否時の動作="該当機能停止（PERM_001/002）", 権限取消時の動作="該当機能停止"),
    "signature": dict(実行時許可の必要性="該当なし（signature・宣言方法は用途依存）",
                      特別アクセスの必要性="不要", インストーラーallowlistの必要性="該当なし",
                      システムアプリ限定の有無="署名一致/システム限定",
                      APK直接配布時の利用条件="署名/役割前提", Google_Play配布時の利用条件="役割/署名前提"+TBD,
                      権限拒否時の動作="該当なし", 権限取消時の動作="該当なし"),
    "priv": dict(実行時許可の必要性="該当なし", 特別アクセスの必要性="不要",
                 インストーラーallowlistの必要性="要（privileged allowlist /etc/permissions・hardRestrictedとは別機構）"+TBD,
                 システムアプリ限定の有無="特権/システム限定（一般APK不可）",
                 APK直接配布時の利用条件="一般APK不可", Google_Play配布時の利用条件="一般APK不可",
                 権限拒否時の動作="該当なし", 権限取消時の動作="該当なし"),
    "special": dict(実行時許可の必要性="該当なし（Special app access・appop）",
                    特別アクセスの必要性="要（設定画面でユーザー付与）", インストーラーallowlistの必要性="不要",
                    システムアプリ限定の有無="一般APK可（appop）", APK直接配布時の利用条件="設定で付与",
                    Google_Play配布時の利用条件="可（ポリシー審査対象の場合あり）"+TBD,
                    権限拒否時の動作="該当機能停止", 権限取消時の動作="該当機能停止"),
}
BASE = dict(
    対応要求仕様ID=TBD, 対応Androidバージョン=TBD, 追加APIレベル=TBD, 非推奨APIレベル=TBD,
    廃止状況=TBD, protectionLevel=TBD, 通信事業者権限の必要性="不要"+TBD,
    標準電話アプリの役割の必要性="不要", 標準SMSアプリの役割の必要性="不要",
    関連API=TBD, 関連クラス=TBD, 関連サービス="該当なし", 関連ファイル="[未確定]",
    権限取得状況="未取得", 想定エラーコード="PERM_001", エラー対処方法="拒否時は該当機能停止・説明表示",
    テスト項目="権限要求/拒否/取消の動作（POC未採番）"+TBD, テスト結果="未実施",
    公式資料URL=REF, 最終確認日=TODAY + "（記入日）", 技術検証状況="未着手",
)


def P(pid, const, jp, cls, feat, need, imp, adopt, **ov):
    r = dict.fromkeys(FIELDS, "")
    r.update(BASE)
    prof = {k.replace("_", " "): v for k, v in PROFILE[cls].items()}
    r.update(prof)
    name = "android.permission." + const
    short = const
    r["権限ID"] = pid
    r["正式権限名"] = name
    r["日本語名称"] = jp
    r["対応機能ID"] = feat
    r["必要性"] = need
    r["重要度"] = imp
    r["採用区分"] = adopt
    r["Manifest宣言方法"] = ('<uses-permission android:name="%s"/>' % name) if cls not in ("signature", "priv") \
        else ("用途依存（Service/Receiver/Provider の android:permission 等）要個別確認" + TBD)
    base_cls = {"normal": "normal", "dangerous": "dangerous(runtime)",
                "dangerous-hard": "dangerous(hard restricted)", "signature": "signature",
                "priv": "signature|privileged", "special": "special(appop)"}[cls]
    r["権限分類"] = base_cls
    # 現行 main 確認済みの protectionLevel/flags を [事実] 化
    if short in VERIFIED:
        pl, flags = VERIFIED[short]
        r["protectionLevel"] = "%s [事実]（%s）" % (pl, SRC_MAIN)
        r["廃止状況"] = "有効（main存在）[事実]"
        r["技術検証状況"] = "確認済（protectionLevel/flags・main）"
        r["最終確認日"] = TODAY + "（protectionLevel事実確認）"
        if "hardRestricted" in flags:
            r["権限分類"] = base_cls if "hard restricted" in base_cls else base_cls + " + hardRestricted"
            r["インストーラーallowlistの必要性"] = "要（hardRestricted[事実:main]・setWhitelistedRestrictedPermissions・ユーザー手動不可）"
        if "softRestricted" in flags:
            r["インストーラーallowlistの必要性"] = "要（softRestricted[事実:main]）"
        if flags:
            r["protectionLevel"] += " / flags: %s [事実]" % flags
    # 既知の非推奨
    if short in DEPRECATED:
        r["非推奨APIレベル"] = DEPRECATED[short] + TBD
        r["廃止状況"] = "非推奨" + (("（main存在）" ) if short in VERIFIED else TBD)
    for k, v in ov.items():
        r[k.replace("_", " ")] = v
    return r


PERMS = []
A = PERMS.append

# 連絡先
A(P("PRM-01", "READ_CONTACTS", "連絡先読取", "dangerous", "F01,F02,F12", "必須", "高", "採用",
    概要="端末電話帳の読取", できること="連絡先の検索・表示", できないこと="書込(WRITE_CONTACTS)", 追加APIレベル="1"+TBD,
    関連クラス="ContactsContract", 関連API="ContentResolver.query"))
A(P("PRM-02", "WRITE_CONTACTS", "連絡先編集", "dangerous", "F01,F02", "必須", "高", "採用",
    概要="端末電話帳の編集", できること="追加/更新/削除", できないこと="読取は READ_CONTACTS", 追加APIレベル="1"+TBD, 関連クラス="ContactsContract"))
A(P("PRM-33", "GET_ACCOUNTS", "アカウント取得", "dangerous", "F12,F16", "条件付き", "中", "検証待ち",
    概要="端末アカウント一覧取得", できること="同期アカウント列挙", できないこと="認証情報取得", 追加APIレベル="1"+TBD, 関連クラス="AccountManager"))

# 電話・通話
A(P("PRM-03", "CALL_PHONE", "直接発信", "dangerous", "F04,F05", "必須", "高", "採用",
    概要="直接発信", できること="発信開始(承認済み対象)", できないこと="録音/番号偽装/緊急番号制限回避", 追加APIレベル="1"+TBD,
    関連クラス="TelecomManager", 関連API="TelecomManager.placeCall", 想定エラーコード="PERM_001,CALL_001,CALL_004"))
A(P("PRM-04", "READ_PHONE_STATE", "通話/回線状態", "dangerous", "F04,F05,F13", "必須", "高", "採用",
    概要="通話・回線状態の読取", できること="通話/SIM状態取得", できないこと="精密状態は特権", 追加APIレベル="1"+TBD, 関連クラス="TelephonyManager"))
A(P("PRM-05", "READ_BASIC_PHONE_STATE", "基本電話状態", "dangerous", "F13", "条件付き", "中", "検証待ち",
    概要="基本電話状態(細分化)", できること="一部状態取得", できないこと="詳細回線情報",
    protectionLevel="main抽出領域で未確認" + TBD, 追加APIレベル="33前後か" + TBD,
    関連クラス="TelephonyManager", 技術検証状況="調査中（§6整合・main未抽出）"))
A(P("PRM-06", "READ_PHONE_NUMBERS", "自回線番号", "dangerous", "F13", "条件付き", "中", "採用",
    概要="自端末番号読取", できること="自回線番号取得(不可の場合あり)", できないこと="他者番号取得", 追加APIレベル="26"+TBD,
    関連クラス="TelephonyManager,SubscriptionManager"))
A(P("PRM-07", "READ_CALL_LOG", "発着信履歴読取", "dangerous-hard", "F04", "条件付き", "中", "検証待ち",
    概要="通話履歴読取(hardRestricted)", できること="発着信履歴取得", できないこと="Play役割なしで不可", 追加APIレベル="16"+TBD,
    標準電話アプリの役割の必要性="Play配布時は要(ROLE_DIALER)[事実]", 関連クラス="CallLog.Calls",
    想定エラーコード="PERM_001,PERM_002", 対応要求仕様ID="Q-043,Q-047(AP-05)"))
A(P("PRM-08", "WRITE_CALL_LOG", "発着信履歴編集", "dangerous-hard", "F04", "任意", "低", "未採用（通常不要）",
    概要="通話履歴編集(hardRestricted)", できること="履歴書込", できないこと="通常用途では不要", 追加APIレベル="16"+TBD,
    標準電話アプリの役割の必要性="Play配布時は要[事実]", 関連クラス="CallLog.Calls"))
A(P("PRM-34", "PROCESS_OUTGOING_CALLS", "発信傍受(非推奨)", "dangerous-hard", "F04", "任意", "低", "原則不採用",
    概要="発信の傍受(非推奨・hardRestricted)", できること="発信番号の取得/改変(旧)", できないこと="API29非推奨→CallRedirectionService",
    追加APIレベル="1"+TBD, エラー対処方法="CallRedirectionService(ROLE_CALL_REDIRECTION)へ移行"))
A(P("PRM-14", "ANSWER_PHONE_CALLS", "着信応答", "dangerous", "F04", "条件付き", "中", "検証待ち",
    概要="着信応答/拒否", できること="着信の応答/終了", できないこと="任意通話録音", 追加APIレベル="26"+TBD, 関連クラス="TelecomManager"))
A(P("PRM-36", "ADD_VOICEMAIL", "ボイスメール追加", "dangerous", "F04", "任意", "低", "未採用",
    概要="ボイスメール追加", できること="VVM挿入", できないこと="本要求外", 追加APIレベル="14"+TBD,
    正式権限名上書き="com.android.voicemail.permission.ADD_VOICEMAIL",
    Manifest宣言方法='<uses-permission android:name="com.android.voicemail.permission.ADD_VOICEMAIL"/>', 関連クラス="VoicemailContract"))
A(P("PRM-37", "ACCEPT_HANDOVER", "通話ハンドオーバー", "dangerous", "F14,F15", "条件付き", "低", "検証待ち",
    概要="別アプリからの通話引継ぎ受諾", できること="ハンドオーバー", できないこと="—", 追加APIレベル="28"+TBD, 関連クラス="TelecomManager"))
A(P("PRM-38", "CALL_PRIVILEGED", "特権発信", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="特権発信", できること="確認画面を経ない発信", できないこと="一般APK不可",
    protectionLevel="signatureOrSystem(旧65a73f4)／main未抽出" + TBD, 追加APIレベル="1"+TBD))
A(P("PRM-39", "MODIFY_PHONE_STATE", "電話状態変更", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="電話状態変更(特権)", できること="回線制御", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-32", "READ_PRECISE_PHONE_STATE", "精密電話状態", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="精密電話状態(特権)", できること="詳細通話状態", できないこと="一般APK不可", 追加APIレベル=TBD))
A(P("PRM-40", "READ_PRIVILEGED_PHONE_STATE", "特権電話状態", "priv", "F13", "原則不採用", "低", "原則不採用",
    概要="特権的電話/SIM情報", できること="識別子取得", できないこと="一般APK不可", 追加APIレベル=TBD))

# SMS/MMS
A(P("PRM-09", "SEND_SMS", "SMS送信", "dangerous-hard", "F06", "条件付き", "高", "検証待ち",
    概要="SMS送信(hardRestricted・costsMoney)", できること="SMS送信(承認済み対象)", できないこと="無差別送信/Play役割なし", 追加APIレベル="1"+TBD,
    標準SMSアプリの役割の必要性="Play配布時は要(ROLE_SMS)[事実]", 関連クラス="SmsManager",
    想定エラーコード="PERM_001,MSG_001,MSG_005", 対応要求仕様ID="Q-043,Q-047(AP-05)"))
A(P("PRM-10", "READ_SMS", "SMS読取", "dangerous-hard", "F08", "条件付き", "中", "検証待ち",
    概要="SMS読取(hardRestricted)", できること="SMS/MMS読取", できないこと="Play役割なしで不可", 追加APIレベル="1"+TBD,
    標準SMSアプリの役割の必要性="Play配布時は要[事実]", 関連クラス="Telephony.Sms"))
A(P("PRM-11", "RECEIVE_SMS", "SMS受信", "dangerous-hard", "F08", "条件付き", "中", "検証待ち",
    概要="SMS受信(hardRestricted)", できること="受信SMS取得", できないこと="Play役割なしで不可", 追加APIレベル="1"+TBD,
    標準SMSアプリの役割の必要性="Play配布時は要[事実]", 関連クラス="Telephony.Sms"))
A(P("PRM-12", "RECEIVE_MMS", "MMS受信", "dangerous-hard", "F08", "条件付き", "低", "検証待ち",
    概要="MMS受信(hardRestricted)", できること="受信MMS取得", できないこと="Play役割前提", 追加APIレベル="1"+TBD, 関連クラス="Telephony.Mms"))
A(P("PRM-13", "RECEIVE_WAP_PUSH", "WAP Push受信", "dangerous-hard", "F08", "条件付き", "低", "検証待ち",
    概要="WAP Push受信(hardRestricted)", できること="MMS通知等受信", できないこと="Play役割前提", 追加APIレベル="1"+TBD))
A(P("PRM-94", "READ_CELL_BROADCASTS", "セル同報読取", "dangerous-hard", "F08", "任意", "低", "未採用",
    概要="セルブロードキャスト読取(hardRestricted)", できること="緊急速報等の読取", できないこと="本要求外", 追加APIレベル=TBD))
A(P("PRM-41", "SEND_RESPOND_VIA_MESSAGE", "クイック返信受信", "signature", "F08", "条件付き", "低", "検証待ち",
    概要="respond-via-message受信(署名)", できること="通話中クイック返信Intent受信", できないこと="一般送信ではない",
    追加APIレベル="18"+TBD, 関連サービス="respond-via-message Service(ROLE_SMS要件)",
    Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-95", "BROADCAST_SMS", "SMS同報保護", "signature", "F08", "原則不採用", "低", "原則不採用",
    概要="SMS受信コンポーネント保護(署名・システム送出)", できること="システムの SMS ブロードキャスト保護", できないこと="アプリが取得する権限ではない(受信側で宣言)",
    protectionLevel="signature相当(main未抽出)" + TBD, 追加APIレベル="2"+TBD,
    Manifest宣言方法="Receiver の android:permission に宣言（取得権限ではない）"))
A(P("PRM-96", "BROADCAST_WAP_PUSH", "WAP Push同報保護", "signature", "F08", "原則不採用", "低", "原則不採用",
    概要="WAP Push受信保護(署名)", できること="WAP Pushブロードキャスト保護", できないこと="アプリが取得する権限ではない",
    protectionLevel="signature相当(main未抽出)" + TBD, 追加APIレベル="2"+TBD,
    Manifest宣言方法="Receiver の android:permission に宣言（取得権限ではない）"))

# RCS/IMS
A(P("PRM-31", "ACCESS_RCS_USER_CAPABILITY_EXCHANGE", "RCS能力交換", "priv", "F07", "原則不採用", "中", "原則不採用",
    概要="RCS UCE(特権/役割条件)", できること="能力交換照会", できないこと="一般APK不可/RCS実送信は公開APIなし(C-1)", 追加APIレベル="31"+TBD,
    関連クラス="RcsUceAdapter,ImsRcsManager"))
A(P("PRM-42", "PERFORM_IMS_SINGLE_REGISTRATION", "IMS単一登録", "priv", "F07", "原則不採用", "低", "原則不採用",
    概要="IMS単一登録(特権)", できること="IMS登録制御", できないこと="一般APK不可", 追加APIレベル="31"+TBD))
A(P("PRM-97", "BIND_IMS_SERVICE", "IMSサービス接続保護", "signature", "F07", "原則不採用", "低", "原則不採用",
    概要="ImsServiceへのシステム接続保護(署名)", できること="IMS実装の提供(キャリア/特権)", できないこと="一般APK不可",
    protectionLevel="signature|privileged相当(main未抽出)" + TBD, 追加APIレベル="30"+TBD, 関連サービス="ImsService",
    Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-98", "BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE", "代替メッセージ転送保護", "signature", "F06,F08", "原則不採用", "低", "原則不採用",
    概要="代替メッセージ転送Sの接続保護(署名/allowlist)", できること="代替メッセージ経路の提供", できないこと="一般APK不可",
    protectionLevel="signature相当・公開有無も要確認" + TBD, 追加APIレベル=TBD, 関連サービス="AlternativeMessageTransportService",
    Manifest宣言方法="Service の android:permission に宣言"))

# SIM/eSIM
A(P("PRM-43", "WRITE_EMBEDDED_SUBSCRIPTIONS", "eSIM書込", "priv", "F13", "原則不採用", "低", "原則不採用",
    概要="eSIMプロファイル書込(特権)", できること="eSIM操作", できないこと="一般APK不可(キャリア権限等)", 追加APIレベル="28"+TBD, 関連クラス="EuiccManager"))

# 音声
A(P("PRM-21", "RECORD_AUDIO", "音声入力", "dangerous", "F14", "条件付き", "中", "検証待ち",
    概要="マイク入力(VoIP用・通話録音ではない)", できること="VoIP音声入力", できないこと="一般通話の録音", 追加APIレベル="1"+TBD))
A(P("PRM-22", "MODIFY_AUDIO_SETTINGS", "音声設定変更", "normal", "F14", "条件付き", "低", "検証待ち",
    概要="音声ルーティング変更", できること="スピーカ/マイク経路設定", できないこと="—", 追加APIレベル="1"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-44", "CAPTURE_AUDIO_OUTPUT", "音声出力キャプチャ", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="音声出力キャプチャ(特権)", できること="出力録音", できないこと="一般APK不可", 追加APIレベル="19"+TBD))
A(P("PRM-99", "CAPTURE_VOICE_COMMUNICATION_OUTPUT", "通話音声取得", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="通話音声出力の取得(特権的)", できること="通話音声キャプチャ", できないこと="一般APK不可", 追加APIレベル=TBD))

# FGS 基本 + 種別
A(P("PRM-18", "FOREGROUND_SERVICE", "FGS基本", "normal", "F05,F06,F14", "必須", "高", "採用",
    概要="FGSの基本権限", できること="FGS起動(API28+)", できないこと="API34+は種別権限が別途必要", 追加APIレベル="28"+TBD,
    関連API="ServiceCompat.startForeground"))
A(P("PRM-19", "FOREGROUND_SERVICE_PHONE_CALL", "通話FGS", "normal", "F05,F14", "条件付き", "中", "検証待ち",
    概要="FGS種別 phoneCall", できること="通話継続(ConnectionService)", できないこと="前提(MANAGE_OWN_CALLS/ROLE_DIALER)なしの起動",
    追加APIレベル="34 [事実]（FGS service types, 2026-11-30）", 対応Androidバージョン="API34+で種別宣言必須",
    Manifest宣言方法='<uses-permission .../> ＋ <service android:foregroundServiceType="phoneCall"/>',
    標準電話アプリの役割の必要性="MANAGE_OWN_CALLSで代替可(ROLE_DIALERは選択肢)[事実]", 関連サービス="通話継続FGS"))
A(P("PRM-20", "FOREGROUND_SERVICE_MICROPHONE", "マイクFGS", "normal", "F14", "条件付き", "中", "検証待ち",
    概要="FGS種別 microphone", できること="BGマイク継続", できないこと="RECORD_AUDIO無し/while-in-use制限",
    追加APIレベル="34 [事実]（FGS service types, 2026-11-30）",
    Manifest宣言方法='<uses-permission .../> ＋ <service android:foregroundServiceType="microphone"/>', 関連サービス="マイクFGS"))
for pid, nm, jp, ft, note, adopt in [
    ("PRM-45", "FOREGROUND_SERVICE_DATA_SYNC", "同期FGS", "F16", "API35でタイムアウト制限" + TBD, "検証待ち"),
    ("PRM-46", "FOREGROUND_SERVICE_CONNECTED_DEVICE", "接続機器FGS", "F14,F15", "BT/周辺機器連携", "検証待ち"),
    ("PRM-47", "FOREGROUND_SERVICE_SPECIAL_USE", "特殊用途FGS", "F20", "用途審査が厳格" + TBD, "検証待ち"),
    ("PRM-48", "FOREGROUND_SERVICE_REMOTE_MESSAGING", "遠隔メッセージFGS", "F06,F08", "—", "未採用"),
    ("PRM-49", "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "メディア再生FGS", "—", "本要求外", "未採用"),
    ("PRM-50", "FOREGROUND_SERVICE_SYSTEM_EXEMPTED", "システム免除FGS", "—", "特権的" + TBD, "原則不採用"),
    ("PRM-51", "FOREGROUND_SERVICE_CAMERA", "カメラFGS", "—", "本要求外", "未採用"),
    ("PRM-52", "FOREGROUND_SERVICE_LOCATION", "位置FGS", "—", "位置は原則不採用", "原則不採用"),
    ("PRM-53", "FOREGROUND_SERVICE_HEALTH", "ヘルスFGS", "—", "本要求外", "未採用"),
    ("PRM-54", "FOREGROUND_SERVICE_MEDIA_PROJECTION", "画面投影FGS", "—", "本要求外", "未採用"),
    ("PRM-55", "FOREGROUND_SERVICE_MEDIA_PROCESSING", "メディア処理FGS", "—", "本要求外", "未採用"),
]:
    A(P(pid, nm, jp, "normal", ft, "任意", "低", adopt,
        概要="FGS種別権限(API34+)", できること="対応種別のFGS起動", できないこと="他種別には不可",
        追加APIレベル="34"+TBD, 対応Androidバージョン="API34+", エラー対処方法=note))

# 通知
A(P("PRM-17", "POST_NOTIFICATIONS", "通知表示", "dangerous", "F05,F06,F11", "必須", "高", "採用",
    概要="通知表示(Android13+)", できること="通知掲示", できないこと="通知ポリシー変更(別権限)", 追加APIレベル="33"+TBD))
A(P("PRM-56", "ACCESS_NOTIFICATION_POLICY", "通知ポリシー", "normal", "F11", "任意", "低", "未採用",
    概要="DND等の参照/変更", できること="割込許可制御", できないこと="—", 追加APIレベル="23"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-57", "BIND_NOTIFICATION_LISTENER_SERVICE", "通知リスナ接続", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="通知リスナSにシステムが接続", できること="他アプリ通知取得", できないこと="プライバシー影響大・本要求外", 追加APIレベル="18"+TBD,
    関連サービス="NotificationListenerService", Manifest宣言方法="Service の android:permission に宣言"))

# ネットワーク/Bluetooth/Wi-Fi
A(P("PRM-15", "INTERNET", "ネット通信", "normal", "F16,F19,F20", "必須", "高", "採用",
    概要="インターネット通信", できること="API/同期通信", できないこと="—", 追加APIレベル="1"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-16", "ACCESS_NETWORK_STATE", "接続状態", "normal", "F16,F19,F20", "必須", "中", "採用",
    概要="ネットワーク接続状態取得", できること="接続可否判定", できないこと="—", 追加APIレベル="1"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-23", "BLUETOOTH_CONNECT", "BT接続", "dangerous", "F14", "条件付き", "中", "検証待ち",
    概要="ペア済BT機器通信(Nearby devices)", できること="BT通話機器接続", できないこと="位置導出(別フラグ)",
    追加APIレベル="31 [事実]（Bluetooth permissions, 2026-11-30）"))
A(P("PRM-58", "BLUETOOTH_SCAN", "BTスキャン", "dangerous", "F14", "任意", "低", "未採用",
    概要="BT機器探索(Nearby devices)", できること="BLE探索", できないこと="本要求では通話機器接続が主", 追加APIレベル="31"+TBD))
A(P("PRM-59", "BLUETOOTH_ADVERTISE", "BTアドバタイズ", "dangerous", "—", "任意", "低", "未採用",
    概要="自端末可視化", できること="アドバタイズ", できないこと="本要求外", 追加APIレベル="31"+TBD))
A(P("PRM-60", "BLUETOOTH", "BT(旧)", "dangerous", "F14", "任意", "低", "未採用（legacy）",
    概要="旧BT権限(API30以下)", できること="旧API互換", できないこと="API31+はNearby系へ", 追加APIレベル="1"+TBD,
    protectionLevel="dangerous(旧65a73f4・legacy)／main未抽出" + TBD, 廃止状況="legacy(maxSdk30運用)",
    Manifest宣言方法='<uses-permission ... android:maxSdkVersion="30"/>'))
A(P("PRM-61", "BLUETOOTH_ADMIN", "BT管理(旧)", "dangerous", "F14", "任意", "低", "未採用（legacy）",
    概要="旧BT管理(API30以下)", できること="旧API互換", できないこと="API31+不要", 追加APIレベル="3"+TBD,
    protectionLevel="dangerous(旧65a73f4・legacy)／main未抽出" + TBD, 廃止状況="legacy(maxSdk30運用)"))
A(P("PRM-62", "ACCESS_WIFI_STATE", "Wi-Fi状態", "normal", "F14", "任意", "低", "未採用",
    概要="Wi-Fi状態取得", できること="接続状態判定", できないこと="—", 追加APIレベル="1"+TBD))
A(P("PRM-63", "CHANGE_WIFI_STATE", "Wi-Fi変更", "normal", "—", "任意", "低", "未採用",
    概要="Wi-Fi接続変更", できること="接続制御", できないこと="本要求外", 追加APIレベル="1"+TBD))
A(P("PRM-64", "CHANGE_NETWORK_STATE", "NW変更", "normal", "—", "任意", "低", "未採用",
    概要="ネットワーク状態変更", できること="接続要求", できないこと="—", 追加APIレベル="1"+TBD))
A(P("PRM-65", "NEARBY_WIFI_DEVICES", "近接Wi-Fi", "dangerous", "—", "任意", "低", "未採用",
    概要="近接Wi-Fi機器アクセス(Android13+)", できること="近接Wi-Fi検出", できないこと="位置導出(別フラグ)", 追加APIレベル="33"+TBD))
A(P("PRM-66", "CHANGE_WIFI_MULTICAST_STATE", "マルチキャスト", "normal", "F15", "任意", "低", "未採用",
    概要="Wi-Fiマルチキャスト受信", できること="mDNS受信", できないこと="—", 追加APIレベル="4"+TBD))
A(P("PRM-100", "ACCESS_LOCAL_NETWORK", "LAN内通信", "dangerous", "F15,F20", "検証待ち", "中", "検証待ち",
    概要="ローカルネットワーク通信(Android16新設)", できること="LAN内機器通信", できないこと="旧版では不要/版依存",
    protectionLevel="main未抽出" + TBD, 追加APIレベル="36(Android16)か" + TBD, 対応Androidバージョン="API36+想定" + TBD,
    技術検証状況="調査中（版依存・要確認）"))

# 位置（原則不採用）
A(P("PRM-67", "ACCESS_FINE_LOCATION", "精密位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="精密位置", できること="GPS位置取得", できないこと="本要求に不要・取得しない方針", 追加APIレベル="1"+TBD))
A(P("PRM-68", "ACCESS_COARSE_LOCATION", "粗位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="粗位置", できること="概略位置取得", できないこと="本要求に不要", 追加APIレベル="1"+TBD))
A(P("PRM-101", "ACCESS_BACKGROUND_LOCATION", "BG位置", "dangerous-hard", "—", "原則不採用", "低", "原則不採用",
    概要="バックグラウンド位置(hardRestricted)", できること="BG位置取得", できないこと="本要求外・審査厳格", 追加APIレベル="29"+TBD))

# システム・アラーム・画面
A(P("PRM-25", "WAKE_LOCK", "ウェイクロック", "normal", "F14", "条件付き", "中", "検証待ち",
    概要="CPU/画面スリープ抑止（通話中・処理中の維持に限定）", できること="通話/処理中のスリープ防止", できないこと="常時保持は非推奨・バッテリ影響", 追加APIレベル="1"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD, エラー対処方法="必要時のみ取得し早期解放(§6用途明確化)", 技術検証状況="用途明確化済"))
A(P("PRM-26", "VIBRATE", "バイブ", "normal", "F05", "条件付き", "低", "検証待ち",
    概要="バイブレーション", できること="着信/通知の振動", できないこと="—", 追加APIレベル="1"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-69", "RECEIVE_BOOT_COMPLETED", "起動時受信", "normal", "F16", "条件付き", "中", "検証待ち",
    概要="端末起動完了受信", できること="起動時の同期再開等", できないこと="Android15+は通話FGSのBOOT起動不可[事実]", 追加APIレベル="1"+TBD,
    エラー対処方法="BOOT_COMPLETEDからのFGS起動制限に留意"))
A(P("PRM-70", "USE_FULL_SCREEN_INTENT", "全画面通知", "normal", "F04,F05", "条件付き", "中", "検証待ち",
    概要="全画面インテント(着信画面)", できること="着信の全画面表示", できないこと="Android14+は用途制限/審査" + TBD, 追加APIレベル="29"+TBD))
A(P("PRM-71", "SCHEDULE_EXACT_ALARM", "正確アラーム", "special", "F11", "条件付き", "中", "検証待ち",
    概要="正確アラーム(signature|privileged|appop)", できること="厳密スケジュール発火", できないこと="Play審査/USE_EXACT_ALARMの検討", 追加APIレベル="31"+TBD))
A(P("PRM-72", "USE_EXACT_ALARM", "正確アラーム(宣言)", "normal", "F11", "条件付き", "中", "検証待ち",
    概要="正確アラーム(API33+・用途限定で宣言可)", できること="アラーム/通話予約", できないこと="Playは用途要件" + TBD, 追加APIレベル="33"+TBD))
A(P("PRM-73", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "電池最適化除外", "special", "F05,F14", "条件付き", "低", "検証待ち",
    概要="電池最適化除外要求", できること="Dozeの影響緩和", できないこと="Play審査・濫用禁止", 追加APIレベル="23"+TBD))
A(P("PRM-74", "SYSTEM_ALERT_WINDOW", "重ね表示", "special", "—", "原則不採用", "低", "原則不採用",
    概要="他アプリ上への重ね描画", できること="オーバーレイ", できないこと="本要求外・審査厳格", 追加APIレベル="1"+TBD))
A(P("PRM-75", "QUERY_ALL_PACKAGES", "全アプリ照会", "special", "—", "原則不採用", "低", "原則不採用",
    概要="全アプリ照会", できること="パッケージ一覧取得", できないこと="Playポリシー制限・<queries>で代替", 追加APIレベル="30"+TBD))
A(P("PRM-102", "PACKAGE_USAGE_STATS", "利用状況", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="アプリ利用状況(特権+appop)", できること="使用状況統計", できないこと="一般APK不可(特別アクセス)", 追加APIレベル="23"+TBD,
    特別アクセスの必要性="要（使用履歴アクセス設定）"))
A(P("PRM-103", "REQUEST_INSTALL_PACKAGES", "APK導入要求", "special", "—", "原則不採用", "低", "原則不採用",
    概要="未知アプリのインストール要求", できること="APK導入の起動", できないこと="Playポリシー厳格・本要求外", 追加APIレベル="23"+TBD))
A(P("PRM-104", "INSTALL_PACKAGES", "特権導入", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="アプリの特権的導入", できること="サイレント導入", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-105", "DELETE_PACKAGES", "特権削除", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="アプリの特権的削除", できること="サイレント削除", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-106", "WRITE_SETTINGS", "設定変更", "special", "—", "原則不採用", "低", "原則不採用",
    概要="一部システム設定変更(appop)", できること="一部設定変更", できないこと="Special access・本要求外", 追加APIレベル="1"+TBD))
A(P("PRM-107", "WRITE_SECURE_SETTINGS", "セキュア設定変更", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="セキュア設定変更(特権)", できること="保護設定の変更", できないこと="一般APK不可", 追加APIレベル="3"+TBD))
A(P("PRM-108", "READ_LOGS", "ログ取得", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="システムログ取得(特権)", できること="logcat取得", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-109", "DEVICE_POWER", "電源管理", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="特権的電源管理", できること="電源制御", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-110", "REBOOT", "再起動", "priv", "—", "原則不採用", "低", "原則不採用",
    概要="端末再起動(特権)", できること="再起動要求", できないこと="一般APK不可", 追加APIレベル="1"+TBD))
A(P("PRM-111", "USE_SIP", "SIP通話(旧)", "dangerous", "F14", "原則不採用", "低", "原則不採用",
    概要="旧SIP通話API", できること="SIPセッション", できないこと="旧式・本要求はVoIP別実装", 追加APIレベル="9"+TBD,
    protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-112", "BIND_ACCESSIBILITY_SERVICE", "アクセシビリティ保護", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="AccessibilityServiceのシステム接続保護", できること="支援機能の提供", できないこと="通話自動化目的の濫用禁止・本要求外", 追加APIレベル="16"+TBD,
    関連サービス="AccessibilityService", Manifest宣言方法="Service の android:permission に宣言"))

# コンパニオン端末
for pid, nm, jp in [
    ("PRM-113", "REQUEST_COMPANION_RUN_IN_BACKGROUND", "外部機器BG実行"),
    ("PRM-114", "REQUEST_COMPANION_USE_DATA_IN_BACKGROUND", "外部機器BGデータ"),
    ("PRM-115", "REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND", "外部機器FGS起動"),
]:
    A(P(pid, nm, jp, "normal", "F15", "検証待ち", "低", "検証待ち",
        概要="CompanionDeviceManager連携(外部機器)", できること="ペア機器連携のBG動作", できないこと="版依存・要確認",
        protectionLevel="normal相当(main未抽出)" + TBD, 追加APIレベル="26-31帯か" + TBD, 対応機能ID="F15",
        関連API="CompanionDeviceManager", 技術検証状況="調査中（版/用途依存）"))

# ストレージ/メディア（SAF/PhotoPicker優先）
A(P("PRM-76", "READ_EXTERNAL_STORAGE", "外部ストレージ読取(旧)", "dangerous", "F03", "原則不採用", "低", "原則不採用",
    概要="外部ストレージ読取(legacy)", できること="旧API互換", できないこと="API33+はREAD_MEDIA_*/SAFへ", 追加APIレベル="16"+TBD,
    非推奨APIレベル="33"+TBD, 廃止状況="非推奨(maxSdk32運用)", protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-77", "WRITE_EXTERNAL_STORAGE", "外部ストレージ書込(旧)", "dangerous", "F03", "原則不採用", "低", "原則不採用",
    概要="外部ストレージ書込(legacy)", できること="旧API互換", できないこと="Scoped Storageで実質無効・CSVはSAF", 追加APIレベル="4"+TBD,
    非推奨APIレベル="30"+TBD, 廃止状況="非推奨", protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-78", "READ_MEDIA_IMAGES", "画像読取", "dangerous", "F02", "任意", "低", "未採用",
    概要="画像メディア読取(API33+)", できること="写真読取", できないこと="Photo Pickerで代替可(権限不要)", 追加APIレベル="33"+TBD,
    protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-79", "READ_MEDIA_VIDEO", "動画読取", "dangerous", "—", "任意", "低", "未採用",
    概要="動画メディア読取(API33+)", できること="動画読取", できないこと="本要求外", 追加APIレベル="33"+TBD,
    protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-80", "READ_MEDIA_AUDIO", "音声読取", "dangerous", "—", "任意", "低", "未採用",
    概要="音声メディア読取(API33+)", できること="音声ファイル読取", できないこと="本要求外", 追加APIレベル="33"+TBD,
    protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-81", "READ_MEDIA_VISUAL_USER_SELECTED", "選択画像読取", "dangerous", "F02", "任意", "低", "検証待ち",
    概要="ユーザー選択メディア部分許可(API34+)", できること="選択写真のみ読取", できないこと="全件アクセスではない", 追加APIレベル="34"+TBD,
    protectionLevel="dangerous(周知・main未抽出)" + TBD))
A(P("PRM-82", "MANAGE_EXTERNAL_STORAGE", "全ファイル管理", "special", "—", "原則不採用", "低", "原則不採用",
    概要="全ファイルアクセス", できること="広範なファイル操作", できないこと="Play審査極めて厳格・要求しない方針(AGENTS)", 追加APIレベル="30"+TBD))
A(P("PRM-83", "ACCESS_MEDIA_LOCATION", "メディア位置", "dangerous", "—", "原則不採用", "低", "原則不採用",
    概要="メディアの位置メタデータ", できること="EXIF位置取得", できないこと="本要求外", 追加APIレベル="29"+TBD))

# 認証/アカウント
A(P("PRM-27", "USE_BIOMETRIC", "生体認証", "normal", "F21", "任意", "中", "検証待ち",
    概要="生体認証の利用", できること="指紋/顔での本人確認", できないこと="資格情報の保存(Keystore別)", 追加APIレベル="28"+TBD,
    関連クラス="BiometricPrompt"))
A(P("PRM-84", "USE_FINGERPRINT", "指紋(非推奨)", "normal", "F21", "原則不採用", "低", "原則不採用",
    概要="指紋認証(旧)", できること="指紋認証", できないこと="API28非推奨→USE_BIOMETRIC", 追加APIレベル="23"+TBD))
A(P("PRM-85", "READ_SYNC_SETTINGS", "同期設定読取", "normal", "F16", "条件付き", "低", "検証待ち",
    概要="同期設定読取", できること="同期状態取得", できないこと="—", 追加APIレベル="1"+TBD))
A(P("PRM-86", "WRITE_SYNC_SETTINGS", "同期設定書込", "normal", "F16", "条件付き", "低", "検証待ち",
    概要="同期設定変更", できること="同期の有効化", できないこと="—", 追加APIレベル="1"+TBD))
A(P("PRM-116", "READ_SYNC_STATS", "同期統計", "normal", "F16", "任意", "低", "未採用",
    概要="同期統計の読取", できること="同期履歴/統計の取得", できないこと="本要求では任意", 追加APIレベル="1"+TBD))
A(P("PRM-87", "MANAGE_ACCOUNTS", "アカウント管理(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="アカウント管理(旧)", できること="アカウント追加/削除", できないこと="API22非推奨", 追加APIレベル="5"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-88", "AUTHENTICATE_ACCOUNTS", "認証(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="アカウント認証(旧)", できること="独自認証", できないこと="API22非推奨", 追加APIレベル="5"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))
A(P("PRM-89", "USE_CREDENTIALS", "資格情報(非推奨)", "normal", "F16", "原則不採用", "低", "原則不採用",
    概要="資格情報の使用(旧)", できること="トークン要求", できないこと="API22非推奨", 追加APIレベル="5"+TBD,
    protectionLevel="normal(周知・main未抽出)" + TBD))

# カメラ・サービス接続保護
A(P("PRM-28", "CAMERA", "カメラ", "dangerous", "F02", "任意", "低", "未採用（採用時のみ）",
    概要="カメラ(写真/QR採用時のみ)", できること="撮影/QR読取", できないこと="採用しない限り不要", 追加APIレベル="1"+TBD, 関連クラス="CameraX/Camera2"))
A(P("PRM-29", "BIND_INCALL_SERVICE", "通話UI接続保護", "signature", "F04,F05", "条件付き", "中", "検証待ち",
    概要="InCallServiceへシステム接続保護", できること="標準電話の通話UI提供", できないこと="アプリが取得する権限ではない", 追加APIレベル="23"+TBD,
    標準電話アプリの役割の必要性="ROLE_DIALER前提", 関連サービス="InCallService", Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-30", "BIND_SCREENING_SERVICE", "着信判定接続保護", "signature", "F04", "条件付き", "中", "検証待ち",
    概要="CallScreeningServiceの保護", できること="着信判定/発信者識別", できないこと="アプリが取得する権限ではない", 追加APIレベル="24"+TBD,
    標準電話アプリの役割の必要性="ROLE_CALL_SCREENING前提", 関連サービス="CallScreeningService", Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-90", "BIND_CALL_REDIRECTION_SERVICE", "発信リダイレクト保護", "signature", "F05", "原則不採用", "低", "原則不採用",
    概要="CallRedirectionServiceの保護", できること="発信の許可/再経路/取消", できないこと="過剰権限の可能性・要検討", 追加APIレベル="29"+TBD,
    標準電話アプリの役割の必要性="ROLE_CALL_REDIRECTION前提", 関連サービス="CallRedirectionService", Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-91", "BIND_TELECOM_CONNECTION_SERVICE", "通話接続保護", "signature", "F14", "条件付き", "中", "検証待ち",
    概要="ConnectionServiceの保護", できること="自己管理通話/通話継続", できないこと="アプリが取得する権限ではない", 追加APIレベル="23"+TBD,
    関連サービス="ConnectionService", Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-92", "BIND_VISUAL_VOICEMAIL_SERVICE", "VVM接続保護", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="VisualVoicemailServiceの保護", できること="VVM連携", できないこと="本要求外", 追加APIレベル="26"+TBD, Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-93", "BIND_CARRIER_SERVICES", "キャリアサービス接続", "signature", "—", "原則不採用", "低", "原則不採用",
    概要="キャリアサービスの保護(特権的)", できること="キャリア連携", できないこと="一般APK不可寄り" + TBD, 追加APIレベル="23"+TBD, Manifest宣言方法="Service の android:permission に宣言"))
A(P("PRM-24", "MANAGE_OWN_CALLS", "自己管理通話", "normal", "F14,F15", "条件付き", "中", "検証待ち",
    概要="自アプリ通話の自己管理(VoIP)", できること="自己管理ConnectionServiceの通話", できないこと="標準電話の置換ではない", 追加APIレベル="26"+TBD,
    関連クラス="ConnectionService,TelecomManager"))

# ── 欠番の記録（再利用しない）: PRM-35 は旧commit c7da2a0 で ANSWER_PHONE_CALLS に誤割当→PRM-14へ復元 ──
RETIRED = {"PRM-35": "旧commit c7da2a0 で ANSWER_PHONE_CALLS に誤割当。PRM-14 へ復元したため欠番（再利用しない）"}

# 検証：ID 重複・名称重複
ids = [p["権限ID"] for p in PERMS]
dup = sorted({i for i in ids if ids.count(i) > 1})
assert not dup, "duplicate PRM id: %s" % dup
names = [p["正式権限名"] for p in PERMS]
dupn = sorted({n for n in names if names.count(n) > 1})
assert not dupn, "duplicate name: %s" % dupn
assert "PRM-14" in ids and "PRM-35" not in ids, "ID integrity check failed"

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "docs")
with open(os.path.join(OUT, "permission_ledger.csv"), "w", encoding="utf-8-sig", newline="") as f:
    w = csv.DictWriter(f, fieldnames=FIELDS)
    w.writeheader()
    for p in PERMS:
        w.writerow({k: p.get(k, "") for k in FIELDS})
with open(os.path.join(OUT, "permission_ledger.json"), "w", encoding="utf-8") as f:
    json.dump({"fields": FIELDS, "as_of": TODAY, "count": len(PERMS),
               "retired_ids": RETIRED, "sources": {"main": SRC_MAIN, "release_tag": RELEASE_TAG},
               "permissions": [{k: p.get(k, "") for k in FIELDS} for p in PERMS]},
              f, ensure_ascii=False, indent=1)

if __name__ == "__main__":
    adopt = {}
    for p in PERMS:
        adopt[p["採用区分"]] = adopt.get(p["採用区分"], 0) + 1
    verified = sum(1 for p in PERMS if "[事実]" in p.get("protectionLevel", ""))
    print("権限総数:", len(PERMS))
    print("protectionLevel[事実](現行main):", verified)
    print("採用区分:", adopt)
    print("ANSWER_PHONE_CALLS:", [p["権限ID"] for p in PERMS if "ANSWER_PHONE_CALLS" in p["正式権限名"]])
    print("欠番(再利用禁止):", list(RETIRED))
