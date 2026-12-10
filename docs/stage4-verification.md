# 第4段階 PWA・MCP・週間集計の確認記録

確認日 2026年12月10日（日本時間）。第1～3段階の機能を引き継ぎ、既存DBと8080番には反映していない。分離済み検証MySQLと8083番を使う。公開、Git操作、PDF更新は行わない。

スマートフォンの同一Wi-Fi接続は未確認。PCのWi-FiはPublicプロファイルで、現在のIPv4アドレスは `192.168.10.11`。限定した8083番の受信規則の追加は、自動承認審査で継続的な受信許可として却下された。規則を追加せず、最新版は `127.0.0.1:8083` のみに起動した。物理端末からの接続URLは現時点で有効化されていない。

## PWA

`/manifest.json` に名前「つくも帖」、standalone表示、テーマ色、開始URLを設定した。アイコンは既存の封じた巻物512pxを再利用し、同じ絵柄を192pxへ縮小した。画像のデザインは変更していない。新規キャラクター素材は制作していない。ManifestはJSONとして配信する。全14画面のheadにManifestとアイコン、登録スクリプトを追加した。

Service Workerは同一オリジンのCSS・JavaScript・公開画像と、個人情報を含まないオフライン案内だけを保存する。画面遷移は毎回サーバーから取得し、通信失敗時は専用の案内を表示する。API、CSV、利用者設定、ログイン画面、お務め画面、認証情報は保存しない。公開静的ファイルだけを更新取得する。更新版を検出しても編集中の入力を自動再読み込みせず、利用者が開き直す。30秒ごとの接続確認とオンライン復帰時の案内で最新データの再取得を促す。オフラインでの書き込み・同期は追加していない。

Spring Securityの画面とAPIの応答には `Cache-Control: no-store` が付き、Service Workerも個人データを保存しない。Chromeの検証用アカウントで、ログアウト後の戻る操作に前の利用者のお務めが現れず、APIは401、Cache Storageに個人画面・APIがないことを確認した。物理端末では追加確認する。

`localhost` は安全な接続として扱われるが、通常のLAN内HTTP IPではService Workerを登録できない。したがってPCでのPWA模擬確認と、スマートフォンからのHTTP画面確認は別項目とする。端末のホーム画面への実際の追加は未確認。 [PWAのインストール条件](https://developer.mozilla.org/en-US/docs/Web/Progressive_web_apps/Guides/Making_PWAs_installable)・[安全な接続](https://developer.mozilla.org/en-US/docs/Web/Security/Defenses/Secure_Contexts)

Chromeのローカル検証では、Manifestの日本語名と192/512px、Service Workerの登録・有効化・`update()`、インストール可否エラー0件、公開静的ファイルのみの保存、通信切断バナーを確認した。CDPのページ単位の通信模擬ではService Worker側の通信が切れず遷移を再現できなかったため、検証アプリを一時停止した。実際の接続断で `/` を開くと、個人データのない専用オフライン案内が表示された。検査後に同じ最新版を再起動した。更新版が待機している際の切替操作、OSのホーム画面追加は実機確認待ち。

## MCPの採用範囲と安全性

通常構成と閲覧デモの `spring.ai.mcp.server.enabled=false`、`/mcp` と `/sse` の拒否を維持する。ローカルのMCP登録テストだけサーバーを有効にして8道具を検査する。外部AIからの接続・呼び出しは未確認であり、外部用の認証方式も未確定。引数に利用者IDはない。各道具のToDoアクセスは `TodoService` → `TodoMapper` の `AccountScope.id()` でログイン中の所有者に限定される。通常検索と個別取得は `deleted_at IS NULL`。閲覧デモもMCPを拒否する。

| 道具 | 引数 | 返却 | 操作 |
|---|---|---|---|
| `list_todos` | `keyword?`, `from?`, `to?` | お務めDTOの一覧 | 読み取り |
| `get_todo` | `id` | 1件のDTOまたはnull | 読み取り |
| `add_todo` | `taskName`, `dueDate?`, `daily?` | 作成後のDTO | 追加 |
| `update_todo` | `id`, `taskName?`, `scheduledDate?`, `dueDate?`, `daily?`, `progressStatus?` | 更新後のDTOまたはnull | 更新 |
| `complete_todo` | `id` | 完了後のDTOまたはnull | 更新 |
| `delete_todo` | `id` | 成否 | 忘れ処へ移動 |
| `find_free_days` | `from`, `to` | 日付の一覧 | 読み取り。既存コードを維持、正式採用待ち |
| `summarize_week` | `from?`, `to?` | 期間、総数、進捗別件数、期限超過件数 | 読み取り、新規 |

DTOはお務めID、名前、予定日、期限、毎日、進捗、作成・更新・完了日時を返す。外部AIが指定した利用者IDを信用しない設計だが、MCP輸送経由でセッションを安全に結ぶ認証方式は未確定のため停止を解除しない。既存7道具の名称と基本処理は変更していない。`find_free_days` の新規採用判断や空き日検索画面の実装は行っていない。

## `summarize_week` の集計仕様

説明文は「指定した期間のお務めの総件数、進捗状態別件数、期限超過件数を返す読み取り専用の集計。個別一覧はlist_todosを使用。両日省略時は日本時間の今週（日曜～土曜）。片日だけの省略は未定義のため拒否。」とし、一覧道具との違いを明示した。

両引数は `@McpToolParam(required = false)`。両日省略時は東京時間の今週の日曜から土曜。片日だけの省略は正式な期間仕様がないためエラーとし、採用判断待ちにする。日付はISO `YYYY-MM-DD`、開始日が終了日より後ならエラー。期間の両端を含める。既存検索と同じく、毎日のお務め、期間内に期限または予定日のあるお務めを1行につき1件として数える。毎日のお務めを7日分へ水増ししない。毎日のお務めは勤務曜日に関係なく既存検索の対象となるため、この区別も将来の採用判断で再確認する。

進捗内訳は利用者設定の表示方式に従い、2段階なら未完了・完了、3段階なら未着手・進行中・完了。期限超過は既存進捗帖と同じく「今日より前の期限、未完了、毎日でない」場合だけ数える。保存された過去の日付だけで毎日のお務めを遅延にしない。忘れ処は検索SQLから除外。所有者の異なるデータは検索SQLのowner_id条件で除外する。

## アプリを閉じている間のお触れ

現行のお触れは開いている画面で動く。Web Pushを追加するには、信頼できるHTTPS、端末からの通知許可、端末ごとの購読先の利用者紐付けと無効化、サーバーの時刻ジョブと継続稼働、送信履歴による重複防止、Pushサービスへの送信が必要。iPhone/iPadのWeb Pushは対応OSのホーム画面アプリが条件。無料で実装できる構成はあり得るが、継続稼働できる安全な公開環境と費用条件が未確定のため実装していない。Service Workerの追加だけで時刻指定通知や自動読み上げは成立しない。 [Push API](https://developer.mozilla.org/en-US/docs/Web/API/Push_API)・[iOS/iPadOSのWeb Push](https://webkit.org/blog/13878/web-push-for-web-apps-on-ios-and-ipados/)

## 教科書条件の確認

| 条件 | 確認結果 |
|---|---|
| コントラスト4.5以上 | 主要文字色と紙面色の計算では明色11.72、暗色13.76。小さい見出しの旧アクセントは明色紙面上で3.62だったため、見出し文字色へ変更し10.20に改善。画像背景を含む全組合せの実機測定は未確認。 |
| 絞り込み・並び替えのURL保持 | `/todos` の検索・状態・順序・ページはURLパラメータ。印付け後の復帰にも渡す。既存コードで確認。 |
| SQLの10件分割 | `countPage` と `searchList` の `LIMIT ... OFFSET ...`、`TodoService.searchPage` の10件計算を確認。 |
| 初期SQLの `completed_at` | `docs/deployment/portfolio-schema.sql` の `todos.completed_at` を確認。 |
| APIの `completedAt` | `TodoDto` に含み、既存 `TodoFeedbackTest` で値と解除を確認。 |
| API・MCPの削除済み除外 | `TodoMapper.xml` の通常検索と個別取得で `deleted_at IS NULL`。第4段階の集計テストで忘れ処を除外。API個別取得は既存認証テストと同じ所有者条件。 |

## 保留

既存DBへの反映、外部公開、外部AI接続、アプリを閉じた状態でのPush、片日省略の正式仕様、空き日検索の新規実装、物理スマートフォンでの確認、信頼済みHTTPS環境の整備を保留する。費用の発生するサービスは契約・使用していない。

## テスト・ビルド・起動

`Stage4IntegrationTest` 4件、`McpRegistryTest` 1件を含む関連7クラス、合計20件を分離済み検証MySQLで実施し、失敗・エラー・スキップは0。既存7道具の基本操作、認証、天気、CSVと印、完了日時、閲覧デモの関連テストを含む。旧JARを使用中の検証アプリで初回のパッケージ化が止まったため、その旧プロセスを終了してから最終 `mvn -o -DskipTests package` が成功した。最新版は `http://127.0.0.1:8083/login` で稼働し、ログイン・登録、Manifest、Service Worker、アイコン、オフライン案内がHTTP 200、未認証のお務めAPIが401。MCPは通常起動で無効。

## 第4段階で変更したファイル

- `src/main/java/com/example/tukumo_tyou/mcp/TodoTools.java`: 週間集計の道具、引数検証、本人の進捗方式による内訳。
- `src/main/java/com/example/tukumo_tyou/AccountSecurity.java`: 個人データを含まないPWA公開資源だけを認証なしで配信。
- `src/main/resources/static/manifest.json`, `sw.js`, `offline.html`, `js/pwa.js`: インストール情報、静的キャッシュ、オフライン案内、更新と再接続の表示。
- `src/main/resources/static/images/companions/sealed/companion-sealed-scroll-192-with-seal.png`: 既存512px絵柄の縮小版。`css/style.css`: 接続案内と小文字見出しのコントラスト。
- `src/main/resources/templates/` の `calendar.html`, `create.html`, `edit.html`, `index.html`, `login.html`, `progress.html`, `register.html`, `settings.html`, `template-edit.html`, `templates.html`, `todos.html`, `trash-detail.html`, `trash-edit.html`, `trash.html`: Manifest、テーマ色、アイコン、共通スクリプトの読み込み。
- `src/test/java/com/example/tukumo_tyou/Stage4IntegrationTest.java`, `McpRegistryTest.java`: 集計・既存道具・所有者分離・登録・公開静的資源の検証。
- `README.md`, `additional_spec.md`, `docs/requirements.md`, `docs/deployment/README.md`, `docs/voice-device-check.md`, `docs/stage4-phone-check.md`, `docs/stage4-verification.md`, `requests.http`, `test-spec.html`: 第4段階の仕様、API確認、試験、利用条件。`docs/stage3-verification.md` など先行の未コミット差分は維持した。

ブラウザー検査用のPowerShell・ログはGit管理外の `target/stage4/` にのみ置いた。スクリーンショットは保存していない。
