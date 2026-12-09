# ポートフォリオ用公開環境

利用者の承認後に準備する公開先と、ローカルで用意した閲覧用デモの運用手順。既存のローカルMySQLとデータは公開対象から除外する。

## 公開先の比較

料金は公式ページ確認時の米ドル表示。税、帯域、選択するリージョンやサービスの追加費用を含めない。

| | Render（第一候補） | Railway（比較候補） |
|---|---|---|
| Java 21・Spring Boot | GitHubと連携し、DockerfileでJava 21をビルド・実行 | GitHubと連携し、同じDockerfileを使用可能 |
| MySQL・永続化 | 同一リージョンの非公開サービスでMySQL 8を起動し、`/var/lib/mysql` に永続ディスクを接続。アップグレードやバックアップは運用者が管理 | 同一プロジェクトの非公開MySQL、永続ボリューム。テンプレートで構築できるが、権限分離と復元試験は別途必要 |
| 無料・月額の目安 | Web無料枠＋非公開MySQLは月$7から、ディスク月$0.25/GB。1GBの仮定で月$7.25から。Webも有料Starterにする場合は同条件で月$14.25から | 無料は月$1分の利用枠をCPU・RAM・ディスクで共有。Hobbyは月$5最低、$5を超えた利用料は従量。JavaとMySQLの実測前は合計額を確定できない |
| スリープ | 無料Webは15分無通信で休止し、復帰は約1分。採用担当者の待ち時間を避けるなら有料Webを検討 | 無料サービスはアイドル時に休止。枠を使い切ると停止するため、面接期間中の可用性は要計測。Hobbyは常時稼働を選択できる |
| HTTPS・音声 | 標準HTTPS URLを利用。ブラウザー・マイク許可・言語対応は端末側で確認 | 標準HTTPS URLを利用。同じ条件で音声の実機確認が必要 |

講師提案のRenderを優先する。Spring Boot、MySQL、MyBatisの変更は不要。閲覧のしやすさを優先した推奨構成はWebの `0.5c-512mb`（旧Starter）と非公開MySQL。予算・保守責任の承認後に進める。GitHub Pages単体ではサーバー処理・DBを動かせない。

公式情報：[Render Web Services](https://render.com/docs/web-services)、[Render無料枠](https://render.com/docs/free)、[Render MySQL](https://render.com/hosting/mysql)、[Render料金](https://render.com/pricing)、[Railway Dockerfile](https://docs.railway.com/builds/dockerfiles)、[Railway MySQL](https://docs.railway.com/databases/mysql)、[Railway無料枠](https://docs.railway.com/pricing/free-plan)、[Railway料金](https://docs.railway.com/pricing)、[Railway HTTPS](https://docs.railway.com/networking/public-networking)。

## GitHubと認証情報

1. 認証情報が過去のコミットで追跡されたことを確認した。現在のファイルを直すだけでは履歴、クローン、フォーク、配布物に残る。公開やGit連携の前に、利用者の承認を得て該当パスワードを変更・無効化し、使い回しがあれば対象も確認する。依存するローカル設定を差し替えて接続を確認する。
2. 既存リポジトリを公開する場合は、GitHub上の参照、PR、フォーク、クローンへの残存を確認し、履歴の書き換えが必要か利用者と判断する。共有用には、審査済みファイルだけを新規の公開リポジトリに入れる方式を優先する。既存の履歴は別の非公開リポジトリとして管理できる。
3. ソースだけでなく、公開候補の資料、画像、アーカイブ、GitHubの公開範囲を確認する。既存のPDF・ZIPは公開判定が済むまで配布しない。検証ログ、DBダンプ、認証を含む履歴やバックアップは公開しない。Dockerのビルド対象を限定していても、GitHubに載せたファイルの公開範囲は別に管理する。

手順の根拠：[GitHubの漏えい対応](https://docs.github.com/en/code-security/tutorials/remediate-leaked-secrets/remediating-a-leaked-secret)、[Git履歴から機密データを取り除く場合の注意](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository)。

### ローカル監査の結果

- 現在の追跡テキスト165件、HEADの同範囲、取得済み履歴のテキスト330件、読み取れたPowerShell履歴、検証ファイル、候補PDF・ZIP内の抽出可能なテキストを対象に、DB値との照合と認証値のパターン検査を実施した。現行のアプリ設定とComposeは環境変数を参照する。検査範囲の現行テキストに該当値の代入や既知形式のキーは検出しなかった。
- 過去のアプリ設定・Composeの両方でDB認証値を検出した。対象コミットは手元のリモート追跡参照からたどれる。現在のGitHub上の公開範囲や残存先は未確認。認証値の変更と公開リポジトリの選定は保留中。
- ローカルMySQLはホストの全インターフェースに3306を公開する設定で動作していた。外部から到達できるかは未調査。ローカル専用なら、承認後に別途ループバックへの限定またはポート公開自体の取り止めを検討する。公開DBではポートを公開しない。
- 追跡画像、出力候補、候補ZIP内の画像は、取得可能なEXIF等を1,812点確認し、認証値のパターンは検出しなかった。画像の画素や画像化されたPDFの文字、網羅的な個人情報・権利確認は未実施。PDF、スクリーンショット、画像は公開対象を確定した段階で目視する。Dockerのビルド対象から既存PDF・ZIP・検証ログ・Git履歴を除外する。

## 閲覧用デモの準備と接続

1. 承認後、同一リージョンにWebサービスと非公開MySQL 8を別々に作る。DBへの公開TCPプロキシや公開ポートを設けない。新規のDB名は `tukumo_portfolio` とし、文字セットは `utf8mb4` を選ぶ。
2. 管理者権限を使う作業者が、接続ホストと `SELECT DATABASE()` を確認した新規デモDBに [スキーマ](portfolio-schema.sql) と [架空データ](portfolio-seed.sql) を一度だけ適用する。スキーマには既存の4本の差分SQLに相当する列を含む。同じ列を追加する差分SQLは新規デモDBに重ねて実行しない。既存デモDBを更新するときは、バックアップを取得して実在列を確認した後、未適用分だけを順番に適用する。ローカルDBからコピーしない。
3. アプリ専用ユーザーにはデモDBへの `SELECT` だけを付与する。管理者用パスワード、ローカル認証値、共有トークンをWebサービスに設定しない。Webサービスの実行時シークレットとして `PORTFOLIO_DB_HOST`、`PORTFOLIO_DB_USERNAME`、`PORTFOLIO_DB_PASSWORD`、必要に応じて `PORTFOLIO_DB_PORT` を指定する。Dockerfileの既定どおり `SPRING_PROFILES_ACTIVE=portfolio` を明示する。DB接続はTLS必須を既定とし、信頼できるCAと証明書名を構成できる場合は `PORTFOLIO_DB_SSL_MODE=VERIFY_IDENTITY` にする。
4. 公開を承認したソースからルートのDockerfileを使ってWebサービスを作る。初回は自動デプロイを無効にし、ヘルスチェックは `/healthz` にする。アプリはプラットフォームの `PORT` で待ち受ける。ヘルスチェックはサンプル設定行の取得可否を200／503で判定し、DBエラー詳細を返さない。ヘルスチェックだけでは全テーブルの整合性を保証しない。
5. 公開前の検証用環境で、HTTPSと証明書、`/healthz`、9画面、読み取りAPI、端末の音声を確認する。更新系API、設定保存、削除・完全削除は403、MCPは無効、DBポートは外部非公開であることを確認する。PCとスマートフォンで初回アクセス、画像、表示速度を確認後、URLを共有する。

既存のローカル版は認証・利用者別のデータ分離を持たない。無制限に書き込みを開放すると、共有の設定行とタスクを別の閲覧者が変更・削除できる。今回のデモはアプリでGET/HEADを許可し、DBの権限でも書き込みを防ぐ。音声認識・確認欄・読み上げは体験できる。保存まで試してもらう場合は、承認を得て別の短命な書き込み環境を用意する。招待制のアクセス制御、参加者ごとのデモDBまたは面接ごとの使い捨てDB、架空データからの再投入、終了時の停止を条件にする。閲覧用URLの制限を外さない。

## バックアップと復元

- 閲覧用デモには架空データのみを入れる。初期状態は上記のSQLから再現できる。
- 更新がある場合は、権限を分けた作業者が非公開ネットワーク内から `mysqldump --single-transaction --no-tablespaces` で論理バックアップを取得する。認証値をコマンド行やログに載せず、ダンプを暗号化した非公開ストレージに保管する。
- 復元はまず別の非公開インスタンスへ行い、件数・列・ヘルスチェック・画面を照合してから接続を切り替える。MySQLの稼働データをディスクスナップショットで直接戻さない。 [Renderのデータベース復元手順](https://render.com/docs/disks#restoring-a-custom-database)

公開は、利用者による費用と公開形式の承認、認証情報の変更・公開範囲の確認、公開候補素材の最終確認、HTTPSでの検証後に行う。

## ローカルでの検証結果

Mavenの関連テストとパッケージ作成、Dockerイメージのビルドが成功した。DBに接続できないローカル環境で、512MB制限のコンテナが非rootで起動し、設定保存が403、MCPが404、ヘルスチェックが503になることを確認した。別のローカル検証でも登録API・完全削除が403になることを確認した。公開用MySQLでのスキーマ適用・復元・正常時の接続確認、HTTPSの実機試験は公開先を承認した後に行う。
