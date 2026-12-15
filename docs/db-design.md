# つくも帖 DB設計書（確認用案）

## 1. 文書の位置づけ

- 文書の状態：確認用案（正式未採用）
- 対象データベース：MySQL
- 作成日：2026年11月12日
- 目的：正式確定済みの要件を満たすためのデータベース構成を提案する。

この文書に記載するテーブル名、カラム名、データ型、制約、関連付けは、今回の設計提案である。要件定義書で未決定の内容を正式決定したものではない。正式採用の指示があるまでは確認用案として扱う。

ここに記載する `CREATE TABLE` 文は設計書上の例であり、MySQLでは実行していない。

## 2. 参照した正式確定資料

| 資料 | 確認した内容 |
|---|---|
| `requirements.md`（2026年11月12日正式確定版） | MySQL利用、タスク・進捗・テンプレート・表示設定・ゴミ箱の要件、未決定事項 |
| `proposal.md`（2026年11月11日正式確定版） | アプリの目的、機能の背景 |
| `sitemap.md`（2026年11月11日正式確定版） | 9画面と各画面の役割 |
| `wireframe.md`（2026年11月11日正式確定版） | タスク入力項目、テンプレート項目、設定項目、ゴミ箱の操作と削除日時の扱い |

## 3. 正式確定済みの要件と今回の提案

### 正式確定済みの要件

- データ保存にはMySQLを基本として使用する。
- タスクを登録・取得・更新・削除し、検索・絞り込み・並べ替え・期限管理を行う。
- 進捗は2段階または3段階で管理できる。
- 進捗率と遅延状況を確認できる。
- テンプレートを登録・編集・管理し、複数タスクを一括追加できる。
- 管理方式、表示モード、テーマカラー、背景、明るさ、相棒妖怪を扱う。
- 削除したタスクはゴミ箱へ移動し、編集後もゴミ箱に残す。利用者の復元操作で通常のToDoへ戻し、手動または一定期間経過後に完全削除する。
- ゴミ箱へ移動した時点を自動削除期間の起点とする。
- テーブル構成、カラム名、データ型、関連方法などは未決定である。

### 今回の設計提案

- タスクの通常状態とゴミ箱状態を同じ `todos` テーブルで管理し、ゴミ箱へ移動した日時を `deleted_at` に保存する。
- テンプレート本体とテンプレート内のタスクを別テーブルに分ける。
- 進捗率や遅延状態は保存せず、タスクの状態・日付から計算する。
- 表示・進捗管理の設定は、単一のアプリ設定レコードに保存する案とする。
- アカウントや複数利用者による共有は制作対象外のため、利用者テーブルは設けない案とする。

## 4. テーブル間の関係（提案）

```text
todo_templates 1 ─── 複数 todo_template_items

todos（通常のToDoとゴミ箱の両方を保持）

app_settings（アプリ全体の設定を1件保持する案）
```

テンプレート本体1件に複数のタスク項目を関連付ける。`todos` は `deleted_at` が未設定なら通常のToDo、設定済みならゴミ箱内として扱う案である。

## 5. テーブル一覧

| テーブル | 役割 |
|---|---|
| `todos` | タスク名、予定日、期限、毎日設定、進捗状態、ゴミ箱への移動日時を保存する。 |
| `todo_templates` | 利用者が登録するテンプレート名を保存する。 |
| `todo_template_items` | 各テンプレートに含めるタスク名と並び順を保存する。 |
| `app_settings` | 進捗管理方式と表示設定、選択中の相棒妖怪を保存する。 |

## 6. カラム設計案

### 6-1. `todos`（タスク）

| カラム | 型（提案） | 役割・対応要件 |
|---|---|---|
| `todo_id` | BIGINT UNSIGNED | タスクを区別する番号（主キー）。 |
| `task_name` | VARCHAR(255) | タスク名。必須要件 FR-001〜FR-003。文字数と必須扱いは要確認。 |
| `scheduled_date` | DATE NULL | 予定日。カレンダー・予定確認 FR-017〜FR-020。 |
| `due_date` | DATE NULL | 期限。期限管理・遅延判定 FR-009、FR-015〜FR-016。 |
| `is_daily` | BOOLEAN NOT NULL DEFAULT FALSE | 毎日行うタスクかどうか。自動登録は行わない。 |
| `progress_status` | VARCHAR(20) | 進捗状態。FR-010〜FR-013。候補値は `COMPLETED`、`NOT_COMPLETED`、`NOT_STARTED`、`IN_PROGRESS`。 |
| `pinned` | BOOLEAN NOT NULL DEFAULT FALSE | お務め帖の印。既存のお務めは印なしで開始する。 |
| `deleted_at` | DATETIME NULL | ゴミ箱へ移動した日時。通常のToDoとゴミ箱の区別、復元、自動削除の期間起点。 |
| `created_at` | DATETIME | 作成日時（運用上の記録として追加する提案）。 |
| `updated_at` | DATETIME | 最終更新日時（運用上の記録として追加する提案）。 |

`deleted_at` をNULLに戻すことを復元、レコードを削除することを完全削除とする案である。自動削除の日数や実行方法はこの設計では決めない。

今回正式決定した「方式切り替えだけでは元の進捗状態を保持し、3段階へ戻したときに復元する」要件は、現行の todos.progress_status だけでは切り替え中に状態操作した場合の元状態保持を表現できない可能性がある。DB設計は確認用案のため、追加保存項目の設計と既存DBへの移行方法は別途決定が必要であり、この資料ではDDLを正式変更しない。

進捗率と遅延状態は、`progress_status`、`scheduled_date`、`due_date` などから計算する案であり、別カラムには保存しない。2段階・3段階それぞれで許可する状態はアプリ側で制御する案である。

### 6-2. `todo_templates`（テンプレート）

| カラム | 型（提案） | 役割・対応要件 |
|---|---|---|
| `template_id` | BIGINT UNSIGNED | テンプレートを区別する番号（主キー）。 |
| `template_name` | VARCHAR(100) | テンプレート名。FR-021〜FR-024。文字数は要確認。 |
| `created_at` | DATETIME | 作成日時（運用上の記録として追加する提案）。 |
| `updated_at` | DATETIME | 最終更新日時（運用上の記録として追加する提案）。 |

### 6-3. `todo_template_items`（テンプレート内のタスク）

| カラム | 型（提案） | 役割・対応要件 |
|---|---|---|
| `template_item_id` | BIGINT UNSIGNED | テンプレート内の項目を区別する番号（主キー）。 |
| `template_id` | BIGINT UNSIGNED | 所属するテンプレート番号（外部キー）。 |
| `task_name` | VARCHAR(255) | 一括追加するタスク名。FR-021、FR-024。 |
| `is_daily` | BOOLEAN NOT NULL DEFAULT FALSE | 一括追加するタスクが毎日設定かどうか。 |
| `sort_order` | INT UNSIGNED | テンプレート内の表示順（提案）。 |

テンプレートの期限日は一括追加時に指定する扱いとし、この案ではテンプレート項目に日付カラムを設けない。毎日設定はテンプレート項目に保存する。

### 6-4. `app_settings`（アプリ設定）

| カラム | 型（提案） | 役割・対応要件 |
|---|---|---|
| `settings_id` | TINYINT UNSIGNED | 設定行を識別する番号。1件だけ保持する案。 |
| `progress_mode` | VARCHAR(20) NULL | `TWO_STEP` または `THREE_STEP` の進捗管理方式。FR-010。 |
| `display_mode` | VARCHAR(20) NULL | シンプル／妖怪の表示モード。FR-036。 |
| `theme_color` | VARCHAR(50) NULL | 選択したテーマカラー。FR-037。 |
| `background_key` | VARCHAR(50) NULL | 選択した背景。FR-038。 |
| `brightness_mode` | VARCHAR(10) NULL | `LIGHT` または `DARK`。FR-039。 |
| `companion_code` | VARCHAR(50) NULL | 選択した相棒妖怪を識別する値。FR-040〜FR-041。 |
| `updated_at` | DATETIME | 設定の最終更新日時（運用上の記録として追加する提案）。 |

相棒妖怪の実際の名称・識別値、カラーや背景の選択肢は、この資料だけでは確定できないため、保存値を仮のコードとしている。鴉墨は相棒妖怪の選択肢に含めない。

## 7. 要件とテーブル・カラムの対応

| 要件 | 対応するテーブル・カラム（提案） |
|---|---|
| FR-001〜FR-003 タスク登録・一覧・編集 | `todos.task_name`、`scheduled_date`、`due_date`、`progress_status` |
| FR-004〜FR-005、FR-043〜FR-052 ゴミ箱・復元・完全削除 | `todos.deleted_at` とタスク各カラム。自動削除期間の起点は `deleted_at`。 |
| FR-006〜FR-008 検索・絞り込み・並べ替え | `todos` のタスク名、日付、期限、進捗状態を検索・並べ替えに利用する案。具体条件は未決定。 |
| FR-009 期限管理 | `todos.due_date` |
| FR-010〜FR-013 進捗方式・状態・件数 | `app_settings.progress_mode`、`todos.progress_status`。件数は集計して表示する案。 |
| FR-014〜FR-016 進捗率・遅延 | `todos.progress_status`、`scheduled_date`、`due_date` を使って計算する案。 |
| FR-017〜FR-020 カレンダー | `todos.scheduled_date`、`due_date` |
| FR-021〜FR-024 テンプレート・一括追加 | `todo_templates`、`todo_template_items` |
| FR-036〜FR-042 表示設定・相棒妖怪 | `app_settings` の各設定カラム |
| FR-025〜FR-035 音声・通知 | 朝夕に生成したお触れを `notice_history` に保存する。音声認識履歴は保存しない。 |

## 8. CREATE TABLE 文（設計案・未実行）

以下は上記の案をMySQLのDDL（テーブル作成命令）で表したものである。実際のデータベースでは実行していない。

```sql
CREATE TABLE todos (
    todo_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_name VARCHAR(255) NOT NULL,
    scheduled_date DATE NULL,
    due_date DATE NULL,
    is_daily BOOLEAN NOT NULL DEFAULT FALSE,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    progress_status VARCHAR(20) NOT NULL,
    deleted_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (todo_id),
    CONSTRAINT chk_todos_progress_status
        CHECK (progress_status IN ('COMPLETED', 'NOT_COMPLETED', 'NOT_STARTED', 'IN_PROGRESS')),
    INDEX idx_todos_scheduled_date (scheduled_date),
    INDEX idx_todos_due_date (due_date),
    INDEX idx_todos_progress_status (progress_status),
    INDEX idx_todos_deleted_at (deleted_at)
);

CREATE TABLE todo_templates (
    template_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_name VARCHAR(100) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (template_id)
);

CREATE TABLE todo_template_items (
    template_item_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_id BIGINT UNSIGNED NOT NULL,
    task_name VARCHAR(255) NOT NULL,
    is_daily BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (template_item_id),
    CONSTRAINT fk_template_items_template
        FOREIGN KEY (template_id) REFERENCES todo_templates (template_id)
        ON DELETE CASCADE,
    INDEX idx_template_items_template_order (template_id, sort_order)
);

CREATE TABLE app_settings (
    settings_id TINYINT UNSIGNED NOT NULL DEFAULT 1,
    progress_mode VARCHAR(20) NULL,
    display_mode VARCHAR(20) NULL,
    theme_color VARCHAR(50) NULL,
    background_key VARCHAR(50) NULL,
    brightness_mode VARCHAR(10) NULL,
    companion_code VARCHAR(50) NULL,
    workday_mask TINYINT UNSIGNED NOT NULL DEFAULT 127,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (settings_id),
    CONSTRAINT chk_app_settings_single_row CHECK (settings_id = 1),
    CONSTRAINT chk_app_settings_progress_mode
        CHECK (progress_mode IS NULL OR progress_mode IN ('TWO_STEP', 'THREE_STEP')),
    CONSTRAINT chk_app_settings_display_mode
        CHECK (display_mode IS NULL OR display_mode IN ('SIMPLE', 'YOKAI')),
    CONSTRAINT chk_app_settings_brightness_mode
        CHECK (brightness_mode IS NULL OR brightness_mode IN ('LIGHT', 'DARK')),
    CONSTRAINT chk_app_settings_workday_mask CHECK (workday_mask <= 127)
);
```

## 9. 設計上の未決定事項・確認事項

以下は要件定義書・画面資料で未決定のため、この案でも正式には決めていない。

1. タスク名やテンプレート名の必須・任意、最大文字数。DDLでは仮に必須・上限付きとした。
2. 予定日と期限を別々に持つか、どちらを必須にするか。
3. 2段階・3段階の切替時に、既存タスク状態をどう変換するか。
4. 進捗確認の対象期間と、タスク0件の場合の表示。
5. テンプレートに日付を保存するか、一括追加時に日付を指定するか。
6. テーマカラー・背景の具体的な選択肢、相棒妖怪3体の識別値。
7. ゴミ箱から自動完全削除するまでの日数と、実行方法。
8. 1件の設定行をどのタイミングで作成するか。
9. PC・スマートフォン間で同じデータを使う場合の利用者識別・共有方法。現案はユーザーアカウントを持たない単一設定を前提にしている。
10. 朝夕のお触れと声のしつらえは `app_settings.shared_preferences`（JSON）に共有保存する。NULLは未移行。朝夕の有効フラグと時刻、音声・口調モード、速度・高さを格納し、調整値のNULLは初期値を表す。
11. `app_settings.settings_revision` は設定保存時に更新する版番号。旧ブラウザー設定の初回取り込みと通常保存で、表示した版を行ロック下で照合する。通知許可状態と端末の音声名はDBに保存しない。列の追加には [共有設定マイグレーション](migrations/add-shared-preferences.sql) を使う。
12. `notice_history` の主キーは日本時間の通知日と種類（朝・夕）。最初の発生日時、本文、読み上げ用の情報と既読状態を共有する。個別消去時は本文と読み上げ用情報を消去し、同じ日の再登録を防ぐための行を残す。本日を含む直近30日分を表示し、次のお触れ保存時に期間外の行を削除する。適用するSQLは [お触れ履歴の追加](migrations/add-notice-history.sql)。お務めや設定を更新する処理は含まない。
13. APIのURL、データ形式、具体的な検索・絞り込み・並べ替え条件。

印の追加には [お務めの印の追加SQL](migrations/add-todo-pinned.sql) を使う。印の保存は `pinned` だけを変更し、通常の編集と進捗更新から独立させる。端末間共有の変更検出には印も含める。

## 10. この案で追加していない機能

- 異なる利用者間でのお務めの共同管理、権限の委任。
- タスクの詳細・メモ・優先度・カテゴリ。既存画面資料では未確定または今回は追加しない項目として扱われている。
- 音声認識履歴、分析履歴。
- 繰り返し予定やテンプレート自動提案。

## 11. 正式採用について

この設計書は確認用案であり、正式確定版ではない。テーブル・カラム・データ型・制約は確認後に変更する可能性がある。正式採用の指示があるまでは、正式な仕様として扱わない。

### FR-058 採用差分
既存の app_settings に workday_mask（TINYINT UNSIGNED、NOT NULL、既定127）を追加する。日・月・火・水・木・金・土の順に1、2、4、8、16、32、64を割り当て、選択曜日の合計を保存する。0は全曜日休み、127は全曜日勤務。既存DBには新バージョン起動前に docs/migrations/add-workday-mask.sql を1回適用する。todosへの更新は不要。

### 祝日勤務設定の追加

`app_settings.holidays_off`（BOOLEAN NOT NULL DEFAULT FALSE）を追加する。FALSEは祝日も曜日マスクに従い、TRUEは既存の祝日APIに含まれる日を休日とする。既存行はFALSEで移行し、ToDoデータは変更しない。適用するSQLは `docs/migrations/add-holidays-off.sql`。

### 相棒なし状態の保存（2026-12-09追記）

相棒なしを明示的に選んだ場合、既存の `app_settings.companion_code`（VARCHAR(50) NULL）に `sealed` を保存する。列追加や移行は不要。NULLは未選択のまま、旧値A/B/C等も保持し、相棒へ自動変換しない。


## 利用者認証・所有者の追加
2026-12-15 の登録項目分離に伴い、`app_users` には [所属列の差分](migrations/add-account-affiliation.sql) だけを追加する。

| 列 | 保持する値 |
| --- | --- |
| `user_id` | 内部主キー。業務データの `owner_id` が参照する。 |
| `username` | ログインID。従来の ASCII VARCHAR(32) UNIQUE。英字を小文字にそろえ先頭の0を保持。 |
| `affiliation` | 新設。VARCHAR(120) utf8mb4 NULL。既存行と未入力はNULL。重複可。 |
| `display_name` | 呼び名。従来の VARCHAR(60) NOT NULL。重複可。 |
| `password_hash`、`enabled`、`auth_version` | BCryptの保存値、有効状態、認証情報の版。所属・呼び名の変更では更新しない。 |

`persistent_logins` は端末を再認証するためのランダムなトークンを保持する。`todos`、`todo_templates`、`app_settings`、`notice_history`、現場・日報を含む `construction_workspace` は内部IDで所有者を判定する。所属と呼び名による検索・共有権限は設けない。雛形の明細は親の所有者に従う。設定は利用者ごとに1行、お触れの重複防止キーは所有者・日本時間の日付・朝夕の組み合わせとする。移行で所有者が空の既存行は、本人を確定するまでアプリが取得しない。


## 地域と空模様の設定
地域設定専用の差分SQLはない。既存環境は先に認証・共有設定・お触れ履歴の差分の適用状況を確認する。予報の一時保存には地域の座標と日本時間の日付を使い、設定の所有者情報を含めない。

既存の `app_settings.shared_preferences` のJSONに `weather` を追加する。表示フラグ、暦フラグ、朝のお触れフラグ、地域の表示名と座標を利用者の所有行に保存し、既存の版番号で競合を防ぐ。旧JSONは表示と暦が有効、朝のお触れは無効、地域未設定として読み取る。スキーマと新規構築SQLの追加は不要。お触れの天気も既存の `notice_history.speech_facts` に保存する。

### 開発版の雛形提案状態（2026-12-15）

分離検証DB専用の [追加SQL](deployment/verification-template-suggestions.sql) で template_suggestion_state を設けた。所有者IDと前後の空白を除いた名前のSHA-256（名前の照合用の値）が主キー。登録回数・個別停止・提案中のお務めIDを保持する。アカウント削除時は連動削除、お務め完全削除時は提案中IDを解除する。提案回答は所有者・現存する登録・名前・未回答状態を再確認して一度だけ処理する。全体オン／オフは既存の app_settings.shared_preferences に templateSuggestions として保存。従来の設定は未指定ならオン。回数・個別停止・回答待ちはバックアップ復元で作成しない。通常DBは変更しない。

### 検証DBの分類と作業期間（2026-12-15）

追加SQLは deployment/verification-genres.sql。user_genres は UUID と所有者ID、所有者内で一意の名前、任意の識別色を持つ。todos と todo_templates の genre_id は未設定可。削除時は所有者ロックと影響件数を確認して関連を解除し、お務めの更新番号を進める。契約解除では本人の分類も外部キーで削除。todos.work_end は scheduled_date と対になる日付で due_date とは別。todo_templates に detail_memo、standard_days、day_method を追加。日報利用は共有設定JSONの reportsEnabled。v4は任意項目を拡張し、復元先で分類IDを付け直す。
