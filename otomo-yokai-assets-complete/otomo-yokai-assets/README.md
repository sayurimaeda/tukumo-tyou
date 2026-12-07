# つくも帖｜おとも妖怪 静止画・アニメーション素材

河童、化け狸、古帳面の付喪神、忘れ面・継ぎ布の妖怪の外見確定版です。アプリに正式採用するおとも妖怪の組み合わせは別途決定します。

## 使い方

- `characters/<識別名>/static/` に、Webアプリの画像タグで表示できる個別素材を格納しています。
- `base` は通常の立ち絵、`work` は安全帽を着用した仕事姿、`rest` は休息姿です。化け狸は仕事時に人型、休息時に狸型です。狸型の休息画像には、あご紐で安全帽を首の後ろに掛けた姿が含まれます。
- 新規のアニメーションPNGと鴉墨の基本静止画は512×512 px、RGBA、埋め込みsRGBプロファイル付きです。既存の承認済み静止画は元素材を維持しています。画像は横中央揃え、下端に44 pxの余白を取っています。表示を切り替える場合は同じ表示枠を使えます。
- `animation-manifest.json` の `staticFallbacks` に状態別の相対パスがあります。状態切り替えの条件はアプリ側で指定してください。
- `characters/<識別名>/reference/` と `previews/character-designs/` はデザイン見本です。
- `previews/light-mode/` と `previews/dark-mode/` に、明暗の背景とPC・スマートフォンを想定した縮小表示の見本を格納しています。実画面での組み込み確認は別途行ってください。
- `asset-list.csv` でファイルのパス・形式・画像サイズ・容量を確認できます。

## 動作素材

`animation-manifest.json` には、4体のおとも妖怪の共通17動作と専用14動作、および鴉墨の案内用6動作を登録しています。合計88アニメーションです。

共通動作ID：`idle, breathing, blink, walk, rest, sleep, wake_up, speaking, happy, cheer, attention, warning, confused, helmet_on, helmet_off, switch_to_work, switch_to_rest`。専用動作ID：河童 `eat_cucumber, proud, mischief_laugh`、化け狸 `transform_to_human, transform_to_animal, drink_sake, walk_helmet_behind_neck`、古帳面 `smoke_pipe, open_ledger, turn_page`、忘れ面 `drink_tea, sew, knit, cloth_sway`。各動作には個別PNGフレーム、PNGスプライトシート、動作確認用GIFを用意しています。

各アニメーションの `frames` 配列がフレーム順と座標、`spriteSheet` がシート寸法と並び順、`playback` が速度・ループ、`startState` と `endState` が再生前後の姿を示します。`staticFallbackPath` はGIFやフレームが読み込めない場合の静止画です。各パスはこのフォルダを基準とする相対パスです。

スプライトシートは指定されたセル寸法（512×512 px）で切り出してください。列・行数は動作により異なるため、固定の列数を仮定せず `spriteSheet.columns` と `rows` を参照します。個別フレームは左上から右方向、次の行へ進む順です。再生タイミングは個々の `frames[].durationMs` または `playback.frameDurationMs` を参照します。

仕事・休息・起床・安全帽の切り替えは、既存の承認済み姿から煙の演出を挟んで状態をつなぐ一回再生の遷移です。化け狸の型変化も同じく妖術の煙を使います。表示環境でGIFが使えない場合は、各フレームを順に描画するか静止画フォールバックを表示してください。

### HTML / CSS / JavaScriptでの簡易利用

GIFプレビューは通常の画像として表示できます。

```html
<img src="characters/kappa/previews/kappa-idle.gif" alt="河童の待機アニメーション">
```

フレーム制御を行う場合は、`animation-manifest.json` の相対パスを利用し、端末幅に合わせて表示枠の幅をCSSで調整します。画像は `width: 100%; height: auto; object-fit: contain;` を基本にし、512pxのセル比率を維持してください。背景は透過PNGなので、ライト／ダーク双方で表示できます。GIFは必要に応じて `prefers-reduced-motion` を確認して静止画に切り替えてください。

## 鴉墨（初回案内キャラクター）

`characters/karasumi/static/karasumi-base.png` は既存の全身立ち絵から背景を除去した512×512px透過PNGです。待機、呼吸、まばたき、音声読み上げ、呼びかけ、機能案内の6動作について、フレーム、シート、GIFを同じ管理構造で格納しています。元絵の色かぶりが出ないか、ライト／ダーク背景で確認してください。鴉墨はおとも妖怪共通の安全帽・仕事・休息切替の対象外です。
