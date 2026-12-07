# 制作状況

## 制作済み

- 河童・化け狸・古帳面の付喪神・忘れ面：共通17動作（idle, breathing, blink, walk, rest, sleep, wake_up, speaking, happy, cheer, attention, warning, confused, helmet_on, helmet_off, switch_to_work, switch_to_rest）。
- キャラクター専用14動作：
  - 河童：eat_cucumber, proud, mischief_laugh
  - 化け狸：transform_to_human, transform_to_animal, drink_sake, walk_helmet_behind_neck
  - 古帳面の付喪神：smoke_pipe, open_ledger, turn_page
  - 忘れ面・継ぎ布の妖怪：drink_tea, sew, knit, cloth_sway
- 鴉墨：透過基本静止画、待機・呼吸・まばたき・音声読み上げ・呼びかけ・機能案内の6動作。
- すべてのアニメーションに個別フレーム、スプライトシート、実再生GIF、静止画フォールバック、manifest登録あり。
- アニメーション合計：88件（4体×17共通 + 14専用 + 鴉墨6）。
- 忘れ面はお面の表情・模様を固定。休息では首の傾きと身体・袖の揺れを追加し、仕事姿は前傾と帳面を持つ姿で休息姿と区別。
- 化け狸の型変化と仕事・休息・安全帽切替は、既存の承認済み姿を煙の演出でつなぐ一回再生の遷移。
- 河童の既存ノイズ入りフレーム一覧は破棄し、承認済み静止画を基準にした透過フレームで再制作。

## 確認事項・制約

- 個別の妖怪モード背景原版（PC・スマートフォン別）はこの作業フォルダでは確認できず、5景の比較一覧画像を色系統の参照に使用。シンプル背景の色は比較一覧に基づく提案値で、厳密な色採取は未実施。
- PSD等のレイヤー分けデータは確認できず、承認済み静止画から透過処理・局所変形・煙等の追加演出を行ってフレームを制作。
- 実アプリへの組み込み確認は未実施（アプリソースは変更していない）。
