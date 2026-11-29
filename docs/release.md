# release — リリース手順（計画）

作成：2026-11-29。**現段階では未実施（アプリ本体未実装）。** 手順は計画であり、各ゲート（tech_verification_plan.md）合格が前提。

---

## 1. 前提（リリース判定）
- G7 合格：署名 APK を実機にインストール・起動できる（POC-020）。
- 未検証機能（RCS/VoIP/複数端末）は「利用不可」表示とし、実装済み扱いにしない。
- 未確定の配布方式（Q-043/Q-047）・applicationId（AP-02）が確定済みであること。

## 2. バージョニング
- セマンティックバージョニング `MAJOR.MINOR.PATCH`。初回開発中は `0.y.z`。
- `versionName`（表示）と `versionCode`（整数・単調増加）を対応付け、CHANGELOG.md と同期。

## 3. リリースビルド手順（案・直接配布を想定）
1. `.gitignore` 済みの署名鍵（keystore）を安全に用意（Git 外・バックアップ）。
2. `gradlew :app:assembleRelease`（または bundleRelease）で署名付き成果物を生成。
3. ProGuard/R8 設定（proguard-rules.pro）を適用し、動作確認。
4. 実機インストール（`adb install`）と回線・権限・停止の最終確認。
5. CHANGELOG.md 更新、タグ付け、reports/change_report.md に記録。

## 4. Play 公開を選ぶ場合の追加要件（未確定）
- targetSdk 要件（`[事実]` 2026-08-31 以降 API 36）。
- CALL_LOG/SMS を使うならデフォルトハンドラ役割の取得・権限宣言ポリシー順守（permission_matrix.md §1）。
- データセーフティ申告・プライバシーポリシー・審査。

## 5. ロールバック/鍵管理
- 署名鍵を紛失するとアプリ更新不可（直接配布でも署名一致が必要）。鍵は複数箇所に安全保管。
- 不具合時は前版 APK を保持し再配布できるようにする。

## 6. 未確定
- 配布経路（直接配布/Play/社内）、更新通知方式、署名鍵保管ポリシー。確定は M2/M5。
