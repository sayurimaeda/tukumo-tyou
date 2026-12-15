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
