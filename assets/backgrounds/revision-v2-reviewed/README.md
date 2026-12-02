# つくも帖 背景画像 v2 品質確認版

これはレビュー・採用判断用です。既存の `assets/backgrounds/` と初版 `assets/backgrounds/revision-v2/` は残しています。アプリには組み込んでいません。

- ImageGenを使用し、霧・パープルのスマートフォン背景だけ再生成しました。元の霧・パープル背景とv2 PC背景を参照し、紫の霧、灯籠、日本家屋、霧に隠れる妖怪、紙の質感を保った縦長構図にしています。
- 残り9枚は初版v2とSHA-256が一致することを確認し、そのままコピーしました。
- 生成PNGはImageMagickでWebPに書き出しました。再生成画像は1080×1920にごくわずかな縦横比差を調整して出力。大きな伸縮、切り取り、単色余白、ぼかし補完はありません。
- 比較一覧は各テーマ2枚ずつの順で配置しています。新旧比較は「ORIGINAL」「REVIEWED V2」の順です。旧画像は比較画像内だけにあり、ZIPに旧画像ファイル単体は含めません。
- アプリ適用画像は妖怪の里・ピンク背景を使用した静的モックアップです。元のアプリコードには変更を加えていません。

## ファイル一覧

| テーマ | PC（1920×1080 WebP） | スマートフォン（1080×1920 WebP） |
|---|---|---|
| 百鬼夜行・オレンジ | `background-hyakki-orange-v2.webp` | `background-hyakki-orange-mobile-v2.webp` |
| 霧・パープル | `background-mist-purple-v2.webp` | `background-mist-purple-mobile-v2.webp`（今回再生成） |
| 月夜・ブルー | `background-moon-blue-v2.webp` | `background-moon-blue-mobile-v2.webp` |
| 付喪神・グリーン | `background-tsukumogami-green-v2.webp` | `background-tsukumogami-green-mobile-v2.webp` |
| 妖怪の里・ピンク | `background-yokai-village-pink-v2.webp` | `background-yokai-village-pink-mobile-v2.webp` |

## 比較・適用イメージ

- `comparison-original-vs-reviewed-pc.png`：元PC画像／レビュー版PC画像（5テーマ）
- `comparison-original-vs-reviewed-mobile.png`：元スマートフォン画像／レビュー版スマートフォン画像（5テーマ）
- `comparison-reviewed-pc.png`：レビュー版PC画像一覧
- `comparison-reviewed-mobile.png`：レビュー版スマートフォン画像一覧
- `app-preview-desktop.png`：PCアプリ適用モックアップ
- `app-preview-mobile.png`：スマートフォンアプリ適用モックアップ

ZIPにはレビュー版WebP 10枚、上記比較・モックアップ、READMEのみを収録しています。個別の元画像や初版の不一致画像は含めていません。
