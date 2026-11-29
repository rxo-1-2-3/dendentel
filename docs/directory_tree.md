## 12. 現在のディレクトリと構築予定

現状：要求仕様書のみ確認済み。ソースコード、Gitリポジトリ、実機のファイル一覧は未確認。以下は新規構築時の推奨ツリーであり、既存ファイルではない。名称・分割は暫定。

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
