# ローカルDB接続の復旧

2026年12月14日。パスワードの変更ではなく、既存の値を起動プロセスへ渡す手順。

## 接続先

| 用途 | コンテナ | 接続先 | DB | ボリューム |
|---|---|---|---|---|
| 通常 | tukumo-mysql | 127.0.0.1:3306 | tukumo_db（設定上） | tukumo-tyou_tukumo-db-data |
| 検証 | tukumo-stage3-verification | 127.0.0.1:33383 | tukumo_stage3_verify（接続確認済み） | 01652da67e37aa5e33a228f33c9603e6e46bdb1862647c9e94ff10ba68f559c9 |

検証DBは登録済みコンテナ設定をプロセス内だけで使用して接続復旧。通常DBとは別の既存コンテナ・ボリュームを使用している。

## 以前との違い

過去のapplication.propertiesにはパスワード直接記載があったが、現行は `${MYSQL_ROOT_PASSWORD}` を参照する。Composeは.envを読むが、Spring Bootは.envを自動読込しない。検証起動には接続URLの33383番指定も必要。127.0.0.1への公開制限は接続元を制限する設定で、MySQL内部のパスワードは変更しない。前回の通常コンテナ再作成で空の環境変数が渡されても、既存ボリュームのパスワードは更新されない。旧パスワードを正規に入力する必要がある。Git履歴やシェル履歴から値を回収して使わない。

## 通常DBに本人が既存の値を設定する手順

1. Docker Desktopを開き、tukumo-mysqlが起動中か確認する。Volumesの削除やResetは使わない。
2. Windows PowerShellを開き、次を実行する。

```powershell
Set-Location C:\yue_nightmare\tukumo-tyou
$dbPasswordSecure = Read-Host '現在のMySQLパスワードを入力（表示されません）' -AsSecureString
$env:MYSQL_ROOT_PASSWORD = [System.Net.NetworkCredential]::new('', $dbPasswordSecure).Password
```

3. 通常DBへのログインだけを確認する。docker execは起動中のコンテナ内で実行するコマンド。-pの後に値を記入せず、表示されるプロンプトへ同じ既存パスワードを入力する。

```powershell
docker exec -it tukumo-mysql mysql -uroot -p
```

MySQL画面になったら `SELECT DATABASE();` と `SHOW DATABASES;` を実行する。`exit` で終了。認証拒否の場合はパスワードを変更せず作業を止める。値はチャットに送らない。

4. 通常アプリの起動はバックアップ・復元確認・所有者確認・適用対象の採用確認後に限る。今回は試作が含まれるため8080番へ切り替えない。
5. 設定したPowerShellを閉じると、そのプロセスの環境変数も失われる。必要なら `Remove-Item Env:MYSQL_ROOT_PASSWORD` で先に破棄する。

ファイル保存を選ぶ場合は、VS Codeで `C:\yue_nightmare\tukumo-tyou\.env` を開き `MYSQL_ROOT_PASSWORD=` の値を本人が入力して保存する。`.env.example` は変更しない。`git check-ignore .env` が `.env` を表示することを確認する。値を含むファイルの画面・内容を共有しない。これはCompose用で、Spring Boot用には上記のPowerShell設定も必要。今回.envは作成・変更していない。

## 訓練校での制限

Wi-Fiプロファイル・ファイアウォール・ネットワーク設定を変更しない。スマートフォンLAN接続は対象外。PCの `http://localhost:8083/login` で確認する。

## 現在の公開履歴の対応

application.propertiesの過去コミット `7005fd0` と `f3a63f2` にDBパスワード直接記載がある。値を本資料へ転記しない。現在の公開リポジトリの履歴・既存クローン・配布物への残存を前提に、本人がパスワードの失効/変更と使い回しの有無を確認する必要がある。変更するときはMySQLの正規管理接続で変更し、起動環境・.env等の参照元を更新して接続を再確認する。今回は変更の承認がないため実施しない。

履歴対応は、認証情報の失効を先に行ったうえで、履歴書き換えと既存クローンの扱い、GitHub上のキャッシュや参照の削除要否を別途判断する。現在のファイルが環境変数参照でも過去の値は除去されない。今回、履歴書き換え・公開設定変更・pushは実施していない。

## 検証DBのプロセス設定を再利用する手順（2026年12月15日）

通常DBの `.env` / `tukumo-mysql` / 3306番とは別手順。パスワードは変更しない。検証コンテナ `tukumo-stage3-verification` の登録済みランタイム設定をメモリー上だけで読み、秘密値をコンソールやファイルに出さず、そのPowerShellプロセスへ渡す。

```powershell
$containerSettings = docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' tukumo-stage3-verification 2>$null
if ($LASTEXITCODE -ne 0) { throw '検証コンテナ設定を読み取れません。' }
$credentialSetting = $containerSettings | Where-Object { $_ -like 'MYSQL_ROOT_PASSWORD=*' } | Select-Object -First 1
if (-not $credentialSetting -or $credentialSetting -eq 'MYSQL_ROOT_PASSWORD=') { throw '登録済み検証用設定が見つかりません。' }
$env:MYSQL_ROOT_PASSWORD = $credentialSetting.Substring('MYSQL_ROOT_PASSWORD='.Length)
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify'
$env:SPRING_DATASOURCE_USERNAME = 'root'
$env:SPRING_DATASOURCE_PASSWORD = $env:MYSQL_ROOT_PASSWORD
```

認証確認は、コンテナ内の登録済み環境値をMySQLクライアントへ渡して `SELECT 1` を実行する。次のコマンドは成功時に `1` だけを出す。値を `docker exec -p` の引数やコマンド履歴へ書かない。

```powershell
$probeScript = @'
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql -uroot --batch --skip-column-names -e 'SELECT 1'
'@
$probeScript | docker exec -i tukumo-stage3-verification sh
```

認証確認済み（2026-12-15）：VS Code PowerShellで手入力した値はERROR 1045だった一方、検証コンテナの既存ランタイム設定を使う上記の方法で認証成功。rootパスワード変更・コンテナ再作成・volume変更はなし。通常DB用の値と混同せず、接続URLを33383番へ固定する。作業後は `Remove-Item Env:MYSQL_ROOT_PASSWORD,Env:SPRING_DATASOURCE_PASSWORD,Env:SPRING_DATASOURCE_URL,Env:SPRING_DATASOURCE_USERNAME -ErrorAction SilentlyContinue` でプロセス環境を消去できる。

## 2026-12-16 起動前チェックと実行環境の診断

Docker Desktopのプロセスは起動中で、CLIも存在するが、`docker info` は失敗し、サーバー側Docker versionを取得できない。画面プロセスの存在だけではEngine利用可能とは判定しない。WSL状態照会は `WSL/E_ACCESSDENIED`、Windowsサービス照会もアクセス拒否となったため、根本原因・サービス状態は未確認。Dockerログの取得や権限変更はしていない。

Docker Desktopの `settings-store.json` を読み取りだけで確認し、サインイン時自動起動 `AutoStart` は `false`。設定変更はしていない。利用者が有効化を希望する場合は Docker Desktop → Settings → General → “Start Docker Desktop when you sign in to your computer” を選ぶ。自動起動はGUI起動の設定であり、Engine利用可能やDB起動を保証しない。

次回の順序：
1. 利用者がDocker Desktopを起動し、画面上でEngineが起動済みになるまで待つ。`docker info` が成功するまでMavenを始めない。
2. `docker context show` が意図したローカルcontextであることを確認する。
3. `docker inspect` で既存コンテナの有無・状態・Mountsを読み取り、記録済み検証volumeと一致することを照合する。不一致または不明なら停止する。
4. 一致確認後だけ停止中コンテナを `docker start tukumo-stage3-verification` で起動する。削除・再作成・volume変更はしない。
5. `docker inspect` のPortBindingsと `Test-NetConnection 127.0.0.1 -Port 33383` を確認する。通常用3306番に接続しない。
6. 既存手順で登録済みの検証コンテナ設定をメモリー上だけで環境変数へ渡し、値を表示せずに認証確認する。認証失敗時は停止し、推測値で試さない。
7. 以上すべて確認してからMaven全件テストを開始する。

自動化できるのは、Engineが利用可能な後の読み取りチェック、既存設定からの一時的なプロセス環境設定、接続確認、テスト実行。Docker Desktopの初回起動、サインイン時自動起動設定、WSLアクセス拒否の解消、既存volumeとの照合ができない場合の判断は利用者操作が必要。現在はEngineに接続できないため、コンテナ・volume・33383待受の状態はいずれも未確認。コンテナ起動、MySQL認証、Mavenテストは今回未実施。通常DB・既存volumeの操作なし。

### Codexと利用者側の接続差

利用者側PowerShellでは desktop-linux と docker info の成功を確認済み（利用者報告）。Codexは codexsandboxoffline で、同じインストール先のCLIを実行できる。DOCKER_HOST・DOCKER_CONTEXT・DOCKER_CONFIG は未設定。利用者の .docker/config.json と context metadata の読み取りが拒否され、既定contextへのフォールバック先のNamed Pipeもアクセス拒否。desktop-linux の明示指定もメタデータで拒否される。VS Code統合ターミナルの実行ユーザーと設定は未照合。Engine起動待ちだけでこの権限差は解消しない。

利用者のPowerShellまたは同じ確認が通るVS Code統合ターミナルで、前節の検証手順を実行する。エンジン確認は docker --context desktop-linux info とし、後続の inspect・start・exec にも同じcontextを指定する。以降のチェックと一時環境変数の設定は同じプロセスで実施する。Codex側のACLや接続先の変更は行っていない。

### 実行アカウントの再確認

Codexの実行アカウントは codexsandboxoffline。desktop-linux を明示しても利用者のDocker設定とcontextメタデータの読み取りでアクセス拒否となる。利用者側と同じ権限を前提とせず、利用者が開いたPowerShellまたはVS Code統合ターミナルで docker --context desktop-linux info が成功する環境を検証手順の入口とする。Codexからその端末でコマンドを実行できる正式な接続経路は未確認。
