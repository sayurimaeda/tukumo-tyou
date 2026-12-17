# FR-052 検証DB移行・復旧手順

この手順は、本人がVS Codeで既存の専用タスク「つくも帖｜初回DB移行・検証・更新」を明示的に選んだ場合にだけ、検証DBへ移行します。通常タスク「つくも帖｜検証・更新」は従来どおり読み取り確認だけで、migrationを実行しません。初回タスクは既存タスクを更新して使用し、新しいVS Codeタスクは追加しません。

対象はコンテナ `tukumo-stage3-verification`、DB `tukumo_stage3_verify`、loopback `127.0.0.1:33383`、既存MySQL volume hash `01652da67e37aa5e33a228f33c9603e6e46bdb1862647c9e94ff10ba68f559c9` の一致時だけです。通常DB、3306番、8080番、別volumeは対象外です。PowerShell実行ポリシーは変更しません。

`docs/deployment/portfolio-schema.sql` は空の新規DB専用です。既存検証DBへは適用しません。既存DBには正式採用機能用 `add-adopted-feature-schema.sql`、次にFR-052用 `add-trash-retention.sql` の順で、実際に不足しているSQLだけを初回タスクが適用します。どちらのSQLもタスクが対象DBを確認した後、暗号化バックアップと隔離復元の検証を通過した場合に限り実行します。

## 初回タスクの自動手順

1. Docker context/Engine、既存コンテナ・volume・ポートを確認し、登録済みコンテナ環境内の認証情報で `SELECT 1` を行う。認証値はログや引数へ出さない。
2. 正式採用機能SQLの全テーブル・列・索引・外部キーとFR-052の期限列・索引・markerをinformation_schemaで照合する。未移行、一部移行、移行済みを分け、両方完了なら重複移行しない。既存列・索引の型や構造が異なる場合、またはFR-052 markerと実構造が食い違う場合は自動修正せず停止する。
3. 未移行の場合、Git管理外の `%LOCALAPPDATA%\Tsukumo\verification-backups` へ暗号化バックアップを作る。AES-GCMでデータを暗号化し、鍵はWindows DPAPI CurrentUserで保護する。バックアップ、DPAPI鍵、run ID、JST以外のUTC実行時刻、SHA-256、状態をmanifestに保存する。DPAPI保護のため復旧には同じWindowsユーザーが必要。
4. 現行MySQLと同じローカルDocker imageを `--pull=never`、`--network none`、一時tmpfsで起動する。外部ネットワークや既存volumeを使わずにバックアップを復元し、全ベーステーブルの行数を元DBの移行前スナップショットと照合する。
5. 隔離環境で不足する正式採用機能SQLを先に実行し、その構造を照合する。続いて不足するFR-052 SQLを実行する。両SQLの結果・列型・索引構成・外部キーを検査し、実際の外部キー参照に孤児行がないこと、通常行に期限がないこと、既存テーブルの行数が保たれることを確認する。移行SQLの適用記録と構造が不一致、または一部構造が修復対象外の場合はソースDBへ進まず停止する。
6. 移行直前に元DBの全テーブル行数を再照合する。不一致なら移行せず停止する。
7. 検証DBに不足する正式採用機能SQL、次に不足するFR-052 SQLだけを適用する。各SQLの直後に該当構造を再確認する。移行前後で非空テーブルの行数、実際の外部キー参照、通常行の期限状態を照合する。新設された空テーブルは比較上の差として数えない。自動完全削除は明示的に `false` を指定する。
8. 最新ソースの全テストを一度実行し、全件成功した場合にだけ同じMaven `package` を完了する。過去の件数には固定しない。
9. package成功後だけ既存の8083 managed listenerを切り替え、起動と `/login` のHTTP 200を確認する。管理外プロセスは停止しない。起動に失敗した場合は既存managed JARの復旧処理を使う。

バックアップ、復元、隔離SQL試験、整合性確認のどれかが失敗した場合は、migrationを実行せず停止します。MavenテストやHTTP確認の失敗でもDBバックアップは保持します。

## 移行後の障害対応

- migration SQLにはDDLがあり、MySQLのDDLは暗黙commitされるため、途中失敗時に自動逆DDLや自動バックアップ上書きをしません。FR-052は追加列・索引・期限値・markerのみで、既存行を完全削除しません。自動削除も無効です。
- タスクは障害後も暗号化バックアップとDPAPI鍵、manifestを保持し、元のvolumeを削除・初期化・自動復元しません。必ず同じWindowsユーザーでバックアップを別の隔離MySQLへ復元し、manifestのSHA-256、テーブル行数、アカウント・認証保持・お務め・雛形・ジャンル・現場等を照合してください。
- 専用タスクが出力した32桁run IDを使い、同じWindowsユーザーのJava 21から `java.exe scripts/UpdateVerification.java --restore-backup-to-isolated <runId>` を実行すると、manifest/hashを検査後、新規のnetwork-none containerとvolumeへ復元できます。新規バックアップ名は `initial-migration-<runId>`、過去の `fr052-<runId>` 名も復旧互換のため受け付けます。元volumeへの接続やport publishはありません。復旧先container/volumeは自動削除せず、以降の調査に使えます。
- 隔離復元に成功した後、元DBの列・索引・marker・期限値を読み取り確認します。元DBが利用可能なら、データを上書きせず、marker未記録の部分適用は検証結果を確認してから専用タスクを再実行できます。元DBへバックアップを直接流し込む操作は行わず、復旧先の切替や行単位の復旧は別途レビューして実行します。
- 既存volumeの削除/初期化、通常DBへの復元、自動完全削除の有効化、認証値の変更は禁止です。復旧に費用が必要な場合は停止し、費用をかけません。

## 安全な診断

テスト失敗時の診断要約は `target/verification-update/diagnostics/<runId>.properties` に保存します。ここは `.gitignore` の `target/` 配下です。記録するのは日時、run ID、テストクラス/メソッド、失敗種別、ソース行、期待/実際値を省略した旨のみです。入力値、期待値・実際値の生データ、例外メッセージ、認証情報を記録しません。処理後はSurefireのXML/TXT生レポートを消去します。

## 今回未実施

この手順とタスク実装は準備のみです。Docker、検証DB、バックアップ、migration、自動完全削除、全テスト、package、8083反映は利用者が専用タスクを明示実行するまで行いません。
