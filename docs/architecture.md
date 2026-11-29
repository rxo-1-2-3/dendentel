## 18. DB・API・画面の横断台帳（設計案）

DB候補：contacts、contact_numbers、groups、group_members、call_events、message_events、templates、presets、operation_requests、devices、lines、device_evidence、consents、audit_events。端末間の一意ID、タイムゾーン、作成・更新時刻、削除同期、データ保持期間を設計。
API候補：連絡先・履歴・統計・回線・端末の読取、CSV出力、発信/送信要求、承認、状態確認、停止。AI用MCPは読み取りと操作要求を分離し、人間の承認なしに実発信・送信を行わない。
画面候補：ホーム、連絡先一覧/詳細、グループ、ダイヤル、通話、履歴、メッセージ、テンプレート、セット、端末・回線、統計/CSV、外部連携、安全設定。画面・API・DBはF01〜F22に紐付ける。
