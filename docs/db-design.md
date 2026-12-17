# DB設計書

## 文書の位置づけ

この文書は、現行アプリケーションと採用済み要件を反映した設計概要です。SQL例と移行スクリプトは環境ごとの確認が必要であり、この文書の編集はDBへDDLを実行しません。

現行構造の参照元は `docs/deployment/portfolio-schema.sql` と `docs/migrations/` です。fresh schemaは空の新規DB専用で、既存検証DBには適用しません。既存検証DBでは、承認済み機能用 `add-adopted-feature-schema.sql` の後にFR-052用 `add-trash-retention.sql` を必要な場合だけ適用します。両SQLはこの作業で実行しておらず、適用状態は `UpdateVerification.java` が読み取り検査します。不整合時は自動修復せず停止します。

## 現行のデータ分離

- `app_users.user_id` が利用者の内部IDです。ログインID `username`、表示名、任意の所属、パスワードハッシュ、有効状態、認証バージョンを保持します。
- `persistent_logins` はログイン保持用の系列・トークン・最終使用時刻を保持し、利用者削除時に連動します。生の認証情報を業務データへ保存しません。
- `todos`、`todo_templates`、`app_settings`、`notice_history`、`todo_operation_history`、`workday_override`、`construction_workspace`、`user_genres` は `owner_id` で利用者に結び付きます。利用者ごとの設定は `app_settings.owner_id` の一意制約で1行に分離します。
- `todo_template_items` は所有者を直接持たず、所有者付きの `todo_templates` に従属します。
- `account_restore_receipt` は所有者とバックアップ内容のハッシュ単位で復元受付を記録します。
- `todo_repeat_rule`、`todo_repeat_occurrence` は2026-12-17正式採用。現行実装範囲の列をfresh schemaと既存DB移行SQLに反映します。
- `template_suggestion_state` は2026-12-17正式採用。全DBでテーブルを利用可能にし、未移行DBでは機能を安全に隠します。

旧案にあった「利用者テーブルを設けない」「設定を単一の全体レコードで管理する」「利用者別管理を行わない」という記述は現行実装に該当しません。これらは初期設計の変更履歴としてのみ扱います。

## 主なテーブル

| テーブル | 役割・主な関係 |
| --- | --- |
| `app_users` | アカウント。`user_id` が業務データの所有者キー。 |
| `persistent_logins` | ログイン保持トークン。`username` をアカウントへ参照。 |
| `todos` | お務め、予定、進捗、削除状態、分類、現場作業期間を保持。`owner_id` 必須。 |
| `todo_templates` | 利用者ごとの雛形本体。`owner_id` 必須。 |
| `todo_template_items` | 雛形内のお務め項目。親テンプレートに従属。 |
| `app_settings` | 表示・進捗・曜日等の設定と共有設定JSON。`owner_id` は一意。 |
| `notice_history` | 朝夕のお触れ履歴。利用者・日本時間の日付・種別の組合せで一意。 |
| `todo_operation_history` | お務め操作履歴。利用者とお務めに関連付ける。 |
| `account_restore_receipt` | 同一バックアップの重複復元を抑止。 |
| `workday_override` | 利用者ごとの日付別勤務設定。 |
| `construction_workspace` | 現場・作業時間・日報等のJSONと版番号。利用者ごとに1行。 |
| `user_genres` | 利用者ごとの分類名・色。名称は所有者内で一意。 |
| `template_suggestion_state` | 利用者・ジャンル・正規化名称単位の登録回数、個別停止、未回答のお務め。承認前に雛形を作らない。 |
| `todo_repeat_rule` / `todo_repeat_occurrence` | 利用者ごとの繰り返し条件と生成日識別子。生成済み日を主キーで保持し二重生成を防ぐ。 |
| `tukumo_schema_migrations` | 検証DBのFR-052適用識別子と適用日時。 |

## お務め・忘れ処

`todos.deleted_at` が忘れ処へ移した日時です。FR-052の `trash_expires_at` は日本時間で管理する完全削除期限で、30日保存を基準にします。期限を過ぎても物理削除が行われるまでは復元できます。削除日時または期限が不明な既存行を推測で削除しません。通常行、復元済み行、他利用者の行は自動削除対象にしません。

自動完全削除は明示的に有効化されるまで停止します。導入時の既存忘れ処データには導入時点から最低30日の猶予を設定します。現在のFR-052移行SQLは検証DB `tukumo_stage3_verify` 専用で、既存データの削除SQLを含みません。手動削除と自動処理の実装も所有者・忘れ処状態・期限を条件にします。

雛形、ジャンル、作業現場と日報、操作履歴の外部キーは、親データの所有者と削除動作を考慮します。DB設計資料を更新するだけでスキーマを変更しません。

## `app_settings` の管理

設定はアプリ全体で1件ではなく、`owner_id` ごとに1行です。表示形式、明るさ、背景、テーマ、相棒、進捗方式、勤務曜日、祝日設定、ボタン形式等の列に加え、音声・通知・地域・提案機能など拡張可能な利用者別設定を `shared_preferences` JSON に保持します。設定競合は `settings_revision` で検出します。

## 検証・試作仕様と正式仕様

| 機能 | 状態 | データ設計 |
| --- | --- | --- |
| アカウントと所有者分離 | 現行実装 | `app_users` と各所有者テーブルの `owner_id`。 |
| FR-052忘れ処の保存期限 | 正式採用 | `todos.deleted_at`、`todos.trash_expires_at`、`tukumo_schema_migrations`。実環境の移行・自動削除有効化は別の承認と安全確認を要する。 |
| ジャンル | 正式採用（2026-12-17） | `user_genres` とお務め・雛形の任意参照。 |
| 現場・勤務時間・日報 | 正式採用（2026-12-17） | `construction_workspace`、`workday_override`、お務めの作業日時。日報本文はworkspace JSON内。 |
| 雛形の自動提案 | 正式採用（2026-12-17） | `template_suggestion_state`。本人のON/OFF・回答状態を利用者別に保存。 |
| 繰り返し予定 | 正式採用（2026-12-17） | `todo_repeat_rule`、`todo_repeat_occurrence`。既存実装範囲を維持。 |

## 初期案からの変更履歴

- 初期案ではアカウント・利用者別所有者管理を含めず、設定を単一行とする案があった。現行のアカウント導入と所有者分離により置き換えた。
- FR-052導入により、忘れ処の期限列と適用履歴を追加する設計になった。DDLの適用状況は環境ごとに確認し、資料更新だけで移行しない。
- 2026-12-17採用分の既存DB移行は、暗号化バックアップ・隔離復元・隔離事前検証・整合性確認後に初回検証タスクから適用する。fresh schemaを既存DBへ流用しない。今回の作業ではDB移行を実行していない。

## 関連資料

- [正式要件](requirements.md)
- [画面設計](screen-design.md)
- [FR-052検証手順](migrations/fr052-verification-procedure.md)
- [FR-052検証DB移行SQL](migrations/add-trash-retention.sql)
- [正式採用機能の検証DB移行SQL](migrations/add-adopted-feature-schema.sql)
