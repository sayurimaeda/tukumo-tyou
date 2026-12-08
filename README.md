# つくも帖 ～声で使えるToDoアプリ～

## アプリの目的

仕事中にスマートフォンを操作しにくい利用者も、画面操作と音声で予定・進捗を確認できるToDoアプリを目指しています。日本の妖怪をモチーフにした表示と、シンプルな表示を切り替えられます。本リポジトリは学習・仮提出用のWebアプリです。

## 主な機能

- ToDoの登録・確認・編集・検索・期限順並べ替え・論理削除
- 2段階／3段階の進捗管理、状態変更、状態別件数、全件の完了率、期限超過の確認
- 月・週カレンダー、土日・祝日表示、祝日名、予定日のToDo
- テンプレートの登録・編集・削除・タスク一括追加
- ゴミ箱の一覧・詳細・編集・復元・確認付き完全削除
- 和紙／巻物表示、ライト／ダーク、背景5種、ボタン3種の設定
- 対応ブラウザで音声入力・読み上げ。アプリを開いている間の朝7時・夕方16時30分の通知

## 使用技術・開発環境

- Java 21（確認時：21.0.12）
- Spring Boot 4.0.9、Maven Wrapper（Maven 3.10.0）
- MyBatis 4.0.1、MySQL 8.0、Thymeleaf
- HTML、CSS、JavaScript
- 開発・確認環境：Windows、PowerShell、Chrome系ブラウザ

## 起動方法

勤務曜日設定（FR-058）を含む版では、既存DBに [勤務曜日の変更SQL](docs/migrations/add-workday-mask.sql) を初回のみ適用してから起動します。既存設定の初期値は全曜日勤務です。

MySQL 8とアプリ用テーブルを準備してください。Docker ComposeでMySQLだけを起動する場合は、`.env.example`を参考にGit管理対象外の`.env`を作成します。Spring Bootは`.env`を自動では読み込まないため、PowerShellの環境変数も設定します。

```powershell
docker compose up -d db
$env:MYSQL_ROOT_PASSWORD = "<ローカルMySQLのパスワード>"
.\mvnw.cmd spring-boot:run
```

ブラウザで <http://localhost:8080/> を開きます。8080番が使用中の場合は、次のように別ポートで起動できます。

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=18080"
```

接続先は `src/main/resources/application.properties` の `jdbc:mysql://localhost:3306/tukumo_db` です。パスワードにソースコード上の既定値はなく、`MYSQL_ROOT_PASSWORD`が必要です。新規DBに対するテーブル作成は自動実行しません。`docs/db-design.md`のDDLは確認用案で正式採用されていないため、提出前に採用スキーマと初期化手順を確定してください。

## 実装・確認状況（2026年12月3日）

### 実装済み

- 9画面：ホーム、ToDo一覧、登録、編集、カレンダー、進捗確認、テンプレート、設定、ゴミ箱
- ToDo登録・編集・検索・期限並べ替え・論理削除・状態変更
- 状態別件数、全件集計の進捗率、遅延表示と状態フィルター
- ゴミ箱の編集・復元・手動完全削除
- テンプレート管理と一括追加
- 月・週カレンダー、ToDo・土日・祝日表示
- 2段階／3段階、シンプル／妖怪、ライト／ダーク、背景・ボタン設定
- 対応ブラウザでの音声タスク名認識と、確認後の登録。今日の予定・進捗・通知文の読み上げ
- アプリを開いている間の朝7時・夕方16時30分の通知処理

### 今回の確認内容

- Java 21でビルドし、自動テスト8件を実行。画面/APIの読み取り、ToDo期間検索、進捗・ゴミ箱・テンプレート操作、設定保存はテスト終了時にDBトランザクションをロールバックして確認。
- MySQLへの接続と既存ToDoの取得を確認。
- 全9画面、月・週カレンダー、ToDo API、祝日APIの表示・応答を確認。代表画面はPC・スマートフォンの幅で確認。
- 実際のマイク入力、音声出力、ブラウザ通知の許可ダイアログは自動確認していません。後述の操作で確認してください。

## 未実装・未確定

- ゴミ箱の自動完全削除：日数・実行方式が未決定
- 進捗の対象期間と、対象0件の場合の正式表示：未決定。現状は全ToDo集計で、0件の率は計算上0%です。
- テンプレートの日付指定方式：未決定。現在の一括追加では日付を設定しません。
- 正式な音声コマンド一覧：未決定。現在は「予定」「進捗」の語句による簡易判定です。
- 音声認識・読み上げ・ブラウザ通知：ブラウザ機能と利用許可に依存。アプリを閉じている間のプッシュ通知はありません。
- 鴉墨の初回案内は未実装または未確定。相棒妖怪は4体の静止画選択・表示に対応し、82動作は開発確認専用です。FR-037に基づくテーマカラーは確認用の5色選択・保存を実装済みですが、5色の正式採用は未決定です。シンプル背景は同じテーマカラーを使った和紙の5配色から選択し、明暗はライト／ダークに連動します。妖怪背景は従来の5景から選択します。
- 2段階中に状態を操作して3段階に戻した場合の状態復元：未決定。

今後は未決定事項の確定、音声・通知の実機確認、初回案内、正式なキャラクター素材の反映、DB初期化手順と公開環境の整備を行います。テンプレート自動提案、高度なAI対話、アプリを閉じた状態のプッシュ通知は今回の実装対象外です。

## 音声機能の手動確認

1. Chrome系ブラウザでホームを開き、「音声操作を開始」を押します。
2. マイク使用を尋ねられた場合は、確認用ブラウザで許可します。話した内容が表示されることを確認します。
3. タスク名を話した場合は、認識結果を確認してから「このタスクを登録」を押します。予定・進捗を尋ねた場合は画面と読み上げを確認します。
4. 「今日の予定を読み上げる」「進捗を読み上げる」「読み上げを停止」を試します。
5. Speech Recognition非対応のブラウザでは、開始ボタンを押した際に非対応案内が表示されることを確認します。音声認識はブラウザ対応状況やマイク許可により利用できない場合があります。
6. 通知はメニューの「朝夕通知を有効にする」を押して許可します。時刻処理はアプリを開いている間のみ動きます。時刻を待たずにテストする方法は用意していません。

## GitHub・提出物

GitHubに登録するソースは、README、`pom.xml`・Maven Wrapper、`src/`、正式資料の`docs/`、`assets/`、`test-spec.html`、`docker-compose.yml`、`.env.example`、`ATTRIBUTION.md`などです。`.env`、ブラウザプロファイル、一時キャッシュは `.gitignore` 対象です。秘密のDBパスワードは `.env` または環境変数で渡し、Gitへ登録しないでください。

GitHub Pagesは静的ファイルのみ公開できます。`assets/`、`src/main/resources/static/`のCSS・JavaScript・画像、静的な資料は公開候補です。Thymeleafテンプレート、Spring BootのController/API、MySQL連携を含むアプリ本体はGitHub Pagesだけでは動作せず、Java/MySQLを動かす別サーバーが必要です。現リポジトリにはPages用の静的アプリ入口・公開ワークフロー・バックエンド公開設定はありません。

仮提出前に不足しているもの：採用済みDBスキーマと新規DB初期化手順、テスト仕様書の全項目の実施記録、実機音声の確認、GitHub Pages向け静的入口と公開設定、バックエンドの公開先、提出用URL・画面記録の整理。

## Recent UI additions

- The standalone theme color control was consolidated into simple mode background selection; the existing five accent values are retained.
- Holiday work policy is stored in `app_settings.holidays_off`. Apply `docs/migrations/add-holidays-off.sql` before deploying the updated application; the migration preserves the existing weekday-following behavior.
- The home companion panel includes an animation inspection control for all four delivered companions. Normal companion selection uses four manifest character IDs and base still images; all 82 motions remain development-only. Assets are copied from the complete delivery into `src/main/resources/static/images/companions`.

## 相棒妖怪4体の静止画選択（2026-12-08仕様変更）

- 通常の選択肢は河童（kappa）、化け狸（bake-tanuki）、古帳面の付喪神（old-ledger）、忘れ面・継ぎ布の妖怪（patchwork-mask）の4体とする。鴉墨は案内役であり選択肢に含めない。
- 設定画面では通常静止画と名称を表示し、画像ボタンとプルダウンの選択を同期する。PCは4列、スマートフォンは折り返す。選択中は枠線とaria-pressedで示す。
- 識別名を既存app_settings.companion_codeへ保存し、再読込・ホームの立ち絵・名称へ反映する。DB構造は変えない。
- A/B/C等の旧値は任意の妖怪へ自動変換しない。既存設定は保持し、画像から選び直して保存するよう案内する。他の設定のみの保存で旧値を保持できる。
- animation-manifest.jsonのstaticFallbacks.baseに対応する既存静止画を使用する。画像を新規制作・上書きしない。
- 82動作は /?companionDebug=1 の開発確認専用。要修正25動作と未採用57動作を通常表示では再生しない。管理ファイル全88件と鴉墨は維持する。
- ワイヤーフレームの画像1〜4は上記順のプレビュー領域を示す。実画面の名称は省略しない。初回案内の実装状態とは区別し、9画面構成とスマホの音声カード優先表示を維持する。