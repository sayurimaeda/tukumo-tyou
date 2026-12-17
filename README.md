# つくも帖 ～声で使えるToDoアプリ～

2026年12月17日付で、ジャンル、雛形提案・日数計算、天気・地域検索、現場・勤務設定・空き時間候補、一括・繰り返し登録、日報・申し送り、CSV出力、および確認付き音声進捗変更を正式採用しました。JSONバックアップ・復元、操作履歴・取り消し、PWAは検証継続機能として区別しています。採用範囲と未確認事項は[追加機能仕様](docs/feature-expansion-spec.md)と[最新進捗](docs/feature-expansion-progress.md)を参照してください。既存DBへの今回の採用機能スキーマ移行は未実施です。

第4段階でPWAの公開静的資源とオフライン案内、停止中のMCPに `summarize_week` を追加しました。PWAの安全な接続条件、週間集計の暫定条件、MCPの停止理由、検証範囲は [第4段階の確認記録](docs/stage4-verification.md) を参照してください。同じWi-Fiでの手順は [スマートフォン実機確認](docs/stage4-phone-check.md) にまとめています。既存DB、外部公開、完成済みPDFには反映していません。

第5段階では認証画面の文言・表示を確認用案として改善し、初回案内とMySQLのローカル接続設定を整備中です。通常DBへの接続、データ移行、8080番への反映、物理スマートフォン接続は未確認です。進捗と保留理由は [第5段階の確認記録](docs/stage5-verification.md) を参照してください。

音声の端末確認手順は [音声機能の実機確認](docs/voice-device-check.md)、公開前の構成と安全対策は [ポートフォリオ用公開環境](docs/deployment/README.md) を参照してください。

事務所のPCと現場のスマートフォンから、同じアプリサーバーに同じアカウントでログインすると、お務め・進捗・設定を共有できます。実データを扱う環境と公開用の閲覧デモを分離し、公開方法は講師への相談結果を待ちます。既存DBには [共有設定の追加SQL](docs/migrations/add-shared-preferences.sql) を初回のみ適用します。

お触れの履歴を使用する既存DBには、[お触れ履歴の追加SQL](docs/migrations/add-notice-history.sql) を適用します。履歴は本日を含む直近30日分で、同じサーバーを利用する端末で既読と消去が共有されます。

お務め帖の印付けを使用する既存DBには、[お務めの印の追加SQL](docs/migrations/add-todo-pinned.sql) を一度適用します。

`/register` では架空のログインIDを作成し、PCとスマートフォンで同じIDを使用します。数字だけのIDも使え、先頭の0はそのまま保持されます。所属は任意の架空会社名・部署名、呼び名はニックネームを使い、しつらえで変更できます。所属が同じでも帳面は共有されません。既存環境の認証スキーマ移行は、バックアップと [利用者認証の移行手順](docs/deployment/account-security.md) を確認して実施してください。本人のアカウントに割り当てるまで、既存データは新規アカウントから参照できません。

「しつらえ」で現場の地域を選ぶと、空模様と暦に日本時間の7日間予報を表示できます。サーバーから [Open-Meteo予報API](https://open-meteo.com/en/docs) と [地域検索API](https://open-meteo.com/en/docs/geocoding-api) に接続します。利用はAPIキー不要の非商用枠で、公式上限は600回/分、5,000回/時、10,000回/日、300,000回/月です。気象データを日本語・指定単位に整形して [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.ja) に基づき表示します。商用利用には別途確認が必要です。 [Open-Meteo利用条件](https://open-meteo.com/en/terms)

## アプリの目的

空模様の日別予報は天気、最高・最低気温（℃）、最大降水確率（%）、最大風速（m/s）です。現在の気温・湿度・風速は推定値、該当時間帯の降水確率は予報として表示します。「今日の天気」「天気予報を教えて」「今日の空模様」「今週の天気」で読み上げられます。朝のお触れに追加した予報は当時の内容を履歴に保存します。地域設定には既存の共有設定を使うため、専用の追加SQLはありません。 [空模様APIの仕様](additional_spec.md#空模様-api)

仕事中にスマートフォンを操作しにくい利用者も、画面操作と音声で予定・進捗を確認できるToDoアプリを目指しています。日本の妖怪をモチーフにした表示と、シンプルな表示を切り替えられます。本リポジトリは学習・仮提出用のWebアプリです。

## 主な機能

- ToDoの登録・確認・編集・検索・期限順並べ替え・論理削除
- 2段階／3段階の進捗管理、状態変更、状態別件数、全件の完了率、期限超過の確認
- 月・週カレンダー、土日・祝日表示、祝日名、予定日のToDo
- テンプレートの登録・編集・削除・タスク一括追加
- ゴミ箱の一覧・詳細・編集・復元・確認付き完全削除
- 和紙／巻物表示、ライト／ダーク、背景5種、ボタン3種の設定
- 対応ブラウザーで音声入力・読み上げ。朝夕のお触れはアプリを開いている間に届き、時刻はしつらえで変更できます。初期時刻は朝7:00・夕16:30（日本時間）です。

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
- しつらえで保存した朝夕の時刻に、アプリを開いている間だけお触れを表示

### 今回の確認内容

- Java 21でビルドし、自動テスト8件を実行。画面/APIの読み取り、ToDo期間検索、進捗・ゴミ箱・テンプレート操作、設定保存はテスト終了時にDBトランザクションをロールバックして確認。
- MySQLへの接続と既存ToDoの取得を確認。
- 全9画面、月・週カレンダー、ToDo API、祝日APIの表示・応答を確認。代表画面はPC・スマートフォンの幅で確認。
- 実際のマイク入力、音声出力、ブラウザ通知の許可ダイアログは自動確認していません。後述の操作で確認してください。

## 未実装・未確定

- FR-052の30日自動完全削除：仕様は確定済み。既存DB移行、実DB確認、自動処理の有効化は未実施で、現在は無効状態を維持。
- 進捗の対象期間と、対象0件の場合の正式表示：未決定。現状は全ToDo集計で、0件の率は計算上0%です。
- 雛形の作業日数・終了日計算：2026年12月17日正式採用。現行の暦日・勤務日計算を含む。雛形からの日付なし追加も維持。
- FR-029の音声進捗変更：正式採用。読み取り・確認画面と状態ポリシーのテストはあるが、実マイク・読み上げを含む端末動作は未確認。
- 音声認識・読み上げ・ブラウザ通知：ブラウザ機能と利用許可に依存。アプリを閉じている間のプッシュ通知はありません。
- 鴉墨の初回案内は未実装または未確定。相棒妖怪は4体の静止画選択・表示に対応し、82動作は開発確認専用です。FR-037に基づくテーマカラーは確認用の5色選択・保存を実装済みですが、5色の正式採用は未決定です。シンプル背景は同じテーマカラーを使った和紙の5配色から選択し、明暗はライト／ダークに連動します。妖怪背景は従来の5景から選択します。
- 2段階中に状態を操作して3段階に戻した場合の状態復元：未決定。

今後は既存DBの安全なスキーマ移行・動作確認、音声・通知の実機確認、初回案内、正式なキャラクター素材の反映、公開環境の整備を行います。雛形自動提案は正式採用済みです。高度なAI対話、アプリを閉じた状態のプッシュ通知、外部MCP接続は今回の正式採用範囲外です。

## 音声機能の手動確認

1. Chrome系ブラウザでホームを開き、「音声操作を開始」を押します。
2. マイク使用を尋ねられた場合は、確認用ブラウザで許可します。話した内容が表示されることを確認します。
3. タスク名を話した場合は、認識結果を確認してから「このタスクを登録」を押します。予定・進捗を尋ねた場合は画面と読み上げを確認します。
4. 「今日の予定を読み上げる」「進捗を読み上げる」「読み上げを停止」を試します。
5. Speech Recognition非対応のブラウザでは、開始ボタンを押した際に非対応案内が表示されることを確認します。音声認識はブラウザ対応状況やマイク許可により利用できない場合があります。
6. しつらえの「お触れのしつらえ」で、朝夕の有効・無効と日本時間の時刻を設定し、「設定を保存」を押します。同じサーバーを開く端末に設定が反映されます。「お触れの受け取りを許可する」は、ブラウザー通知を利用する端末で押してください。

## GitHub・提出物

GitHubに登録するソースは、README、`pom.xml`・Maven Wrapper、`src/`、正式資料の`docs/`、`assets/`、`test-spec.html`、`docker-compose.yml`、`.env.example`、`ATTRIBUTION.md`などです。`.env`、ブラウザプロファイル、一時キャッシュは `.gitignore` 対象です。秘密のDBパスワードは `.env` または環境変数で渡し、Gitへ登録しないでください。

GitHub Pagesは静的ファイルのみ公開できます。Thymeleaf・Spring Boot・MySQLを含むアプリ本体の公開候補はRenderです。閲覧用の `portfolio` 設定とDockerfileを用意しました。公開前に認証情報と公開対象を確認し、ローカルDBと分離したデモDBで検証します。

提出前に残るもの：PC・スマートフォンの音声実機確認、公開前の認証情報対応、公開先での動作確認、提出用URLの確定。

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
