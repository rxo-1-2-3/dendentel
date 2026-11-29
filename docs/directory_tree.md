## 12. 現在のディレクトリと構築予定

現状：2026-11-29 にリポジトリ `dendentel`（ブランチ `TEL`）を確認。**実在するファイル一覧は本節末尾「現在の実ディレクトリ」を参照**。以下のツリーは新規構築時の推奨であり、現時点の実ファイルではない。名称・分割は暫定で、実リポジトリ名（dendentel）と不一致（所見 A-1/A-2 参照）。

```text
communication-suite/
├── README.md
├── AGENTS.md
├── .gitignore
├── .env.example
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
│           │   ├── java/com/example/communications/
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
├── SECURITY.md               # ※GitHub デフォルトテンプレートのまま（所見 A-4）
├── AGENTS.md                 # 本作業で追加：AI 共通開発ルール
├── CLAUDE.md                 # 本作業で追加：Claude 向けガイド
├── .gitignore                # 本作業で追加：秘密情報・鍵・個人情報除外
└── docs/
    ├── README.md
    ├── requirements.md
    ├── requirements_Q001_Q050.md
    ├── architecture.md
    ├── technology_stack.md
    ├── permissions.md
    ├── feature_matrix.md
    ├── file_catalog.md
    ├── directory_tree.md
    ├── error_catalog.md
    ├── fact_check.md
    ├── security.md
    ├── preparation.md
    ├── development_roadmap.md
    ├── test_plan.md
    ├── review_findings.md        # 本作業で追加：矛盾/不足/ファクトチェック
    ├── master_ledger.md          # 本作業で追加：一元管理台帳（Q-049）
    └── tech_verification_plan.md # 本作業で追加：技術検証ゲートとロードマップ
```

### 実態との不整合メモ（§12 の推奨ツリー vs 実態）
- **A-1**：推奨ツリーの root 名 `communication-suite/`・package `com.example.communications` は実リポジトリ名 `dendentel`・README「-Kun」と不一致。正式名/applicationId は未確定。
- **A-2**：推奨ツリーの `docs/` はハイフン名（`feature-matrix.md` 等）＋`release.md` を挙げるが、実ファイルはアンダースコア名で `release.md` は不在、逆に `requirements_Q001_Q050.md`/`fact_check.md`/`preparation.md`/`technology_stack.md`/`development_roadmap.md` 等が未記載。
- 命名規約（ハイフン/アンダースコア）とツリー更新はユーザー承認後に統一する。本メモでは実態を優先して記録し、推奨ツリーは削除せず保持。
