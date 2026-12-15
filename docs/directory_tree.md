> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> ツリーは「構築予定」で、実在しないファイル（`ContactDetailScreen.kt`・`GroupsScreen.kt` 等）を含む。実在するファイルの台帳は [`FILE_REFERENCE.md`](FILE_REFERENCE.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

## 12. 現在のディレクトリと構築予定

現状：2026-11-29 にリポジトリ `dendentel`（ブランチ `TEL`）を確認。**実在するファイル一覧は本節末尾「現在の実ディレクトリ」を参照**。以下のツリーは新規構築時の推奨であり、現時点の実ファイルではない。名称・分割は暫定で、実リポジトリ名（dendentel）と不一致（所見 A-1/A-2 参照）。

> 注（D-007）：構築予定ツリーのルート名は `dendentel/` に統一（旧案 `communication-suite/`）。package/applicationId は候補のみ（AP-02・decision_log.md §1）。

```text
dendentel/                    # ルート＝リポジトリ名に統一
├── README.md
├── AGENTS.md
├── CLAUDE.md
├── CHANGELOG.md
├── CONTRIBUTING.md
├── SECURITY.md
├── .gitignore
├── .env.example
├── reports/                  # environment / progress / known_issues / change
├── docs/
│   ├── requirements.md
│   ├── architecture.md
│   ├── permissions.md
│   ├── feature-matrix.md
│   ├── error-catalog.md
│   ├── security.md
│   ├── test-plan.md
│   └── release.md
├── android/
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   ├── gradle.properties
│   ├── gradlew
│   ├── gradlew.bat
│   ├── gradle/
│   │   ├── libs.versions.toml
│   │   └── wrapper/
│   │       ├── gradle-wrapper.jar
│   │       └── gradle-wrapper.properties
│   └── app/
│       ├── build.gradle.kts
│       ├── proguard-rules.pro
│       └── src/
│           ├── main/
│           │   ├── AndroidManifest.xml
│           │   ├── java/<applicationId候補>/   # 例 com/dendentel/app（AP-02 で確定）
│           │   │   ├── MainActivity.kt
│           │   │   ├── CommunicationApp.kt
│           │   │   ├── ui/
│           │   │   │   ├── DashboardScreen.kt
│           │   │   │   ├── ContactsScreen.kt
│           │   │   │   ├── ContactDetailScreen.kt
│           │   │   │   ├── GroupsScreen.kt
│           │   │   │   ├── DialerScreen.kt
│           │   │   │   ├── CallScreen.kt
│           │   │   │   ├── HistoryScreen.kt
│           │   │   │   ├── MessagesScreen.kt
│           │   │   │   ├── TemplatesScreen.kt
│           │   │   │   ├── PresetsScreen.kt
│           │   │   │   ├── DevicesScreen.kt
│           │   │   │   └── SettingsScreen.kt
│           │   │   ├── contacts/ContactsRepository.kt
│           │   │   ├── telephony/CallGateway.kt
│           │   │   ├── telephony/DialerService.kt
│           │   │   ├── telephony/CallOutcome.kt
│           │   │   ├── messaging/MessageGateway.kt
│           │   │   ├── messaging/SmsGateway.kt
│           │   │   ├── messaging/RcsGateway.kt
│           │   │   ├── automation/AutomationPolicy.kt
│           │   │   ├── automation/OperationState.kt
│           │   │   ├── inference/DeviceEvidence.kt
│           │   │   ├── voip/VoipGateway.kt
│           │   │   ├── lines/LineRepository.kt
│           │   │   ├── sync/SyncRepository.kt
│           │   │   ├── remote/RemoteCommandHandler.kt
│           │   │   ├── security/PermissionManager.kt
│           │   │   ├── security/ApprovalPolicy.kt
│           │   │   ├── data/AppDatabase.kt
│           │   │   ├── data/Entities.kt
│           │   │   ├── data/Daos.kt
│           │   │   ├── stats/StatisticsRepository.kt
│           │   │   └── export/CsvExporter.kt
│           │   └── res/
│           │       ├── values/strings.xml
│           │       ├── values/themes.xml
│           │       └── xml/network_security_config.xml
│           ├── test/
│           │   ├── AutomationPolicyTest.kt
│           │   └── StatisticsTest.kt
│           └── androidTest/
│               └── PermissionFlowTest.kt
├── server/
│   ├── pyproject.toml
│   ├── app/
│   │   ├── main.py
│   │   ├── config.py
│   │   ├── auth.py
│   │   ├── models.py
│   │   ├── policy.py
│   │   ├── audit.py
│   │   ├── devices.py
│   │   ├── contacts.py
│   │   ├── operations.py
│   │   └── statistics.py
│   ├── migrations/
│   └── tests/
├── desktop/
│   ├── package.json
│   ├── tsconfig.json
│   └── src/
│       ├── main.tsx
│       ├── App.tsx
│       ├── api.ts
│       └── CallPanel.tsx
├── mcp/
│   ├── pyproject.toml
│   ├── server.py
│   ├── tools_read.py
│   └── tools_request.py
├── integrations/
│   ├── sheets/Code.gs
│   └── excel/README.md
├── contracts/openapi.yaml
├── infra/compose.yaml
└── .github/workflows/ci.yml
```

## 12b. 現在の実ディレクトリ（2026-11-29 時点・確認済み）

リポジトリ：`dendentel` / ブランチ：`TEL`（開発用）。アプリ本体ソースは未作成。

```text
dendentel/
├── README.md                 # 「-Kun / すごい電話帳」
├── SECURITY.md               # 本プロジェクト用に整備（A-4 解消）
├── AGENTS.md                 # AI 共通開発ルール
├── CLAUDE.md                 # Claude 向けガイド
├── CHANGELOG.md              # 変更履歴
├── CONTRIBUTING.md           # 貢献ガイド
├── .gitignore                # 秘密情報・鍵・個人情報除外
├── .env.example              # 環境変数の雛形
├── reports/
│   ├── environment_report.md # 開発環境レポート（Part 5）
│   ├── progress_report.md    # 進捗
│   ├── known_issues.md       # 課題・承認待ち（AP）
│   └── change_report.md      # 変更レポート
└── docs/
    ├── README.md
    ├── requirements.md
    ├── requirements_Q001_Q050.md
    ├── architecture.md
    ├── technology_stack.md
    ├── permissions.md
    ├── permission_matrix.md      # 権限×機能×配布方式
    ├── feature_matrix.md
    ├── file_catalog.md
    ├── directory_tree.md
    ├── error_catalog.md          # 既存（再作成せず流用）
    ├── fact_check.md
    ├── security.md
    ├── preparation.md
    ├── development_roadmap.md
    ├── release.md                # リリース手順
    ├── test_plan.md
    ├── review_findings.md        # 矛盾/不足/ファクトチェック
    ├── master_ledger.md          # 一元管理台帳（Q-049）
    ├── tech_verification_plan.md # 技術検証ゲートとロードマップ
    ├── decision_log.md           # 名称/ID/命名規約/参照関係/決定
    ├── compatibility_matrix.md   # ツール版互換
    ├── dependency_matrix.md      # 依存関係
    ├── api_catalog.md            # EP カタログ
    ├── database_catalog.md       # TBL カタログ
    └── screen_catalog.md         # SCR カタログ
```

### 実態との不整合メモ（§12 の推奨ツリー vs 実態）
- **A-1**：推奨ツリーの root 名 `communication-suite/`・package `com.example.communications` は実リポジトリ名 `dendentel`・README「-Kun」と不一致。正式名/applicationId は未確定。
- **A-2**：推奨ツリーの `docs/` はハイフン名（`feature-matrix.md` 等）＋`release.md` を挙げるが、実ファイルはアンダースコア名で `release.md` は不在、逆に `requirements_Q001_Q050.md`/`fact_check.md`/`preparation.md`/`technology_stack.md`/`development_roadmap.md` 等が未記載。
- 命名規約（ハイフン/アンダースコア）とツリー更新はユーザー承認後に統一する。本メモでは実態を優先して記録し、推奨ツリーは削除せず保持。
