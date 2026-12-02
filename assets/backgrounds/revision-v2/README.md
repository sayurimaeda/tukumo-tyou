# つくも帖 背景画像 v2

元の `assets/backgrounds/` の画像は変更していません。既存名のテーマ部分を維持し、`-v2` を付けた派生素材です。旧名のPC版・`-mobile` 版と並行して配置する想定です。今回アプリ本体や参照コードは変更していません。

## ファイル対応表

| テーマ | 用途 | ファイル | サイズ |
|---|---|---|---|
| 百鬼夜行・オレンジ | PC | `background-hyakki-orange-v2.webp` | 1920×1080 |
| 百鬼夜行・オレンジ | スマートフォン | `background-hyakki-orange-mobile-v2.webp` | 1080×1920 |
| 霧・パープル | PC | `background-mist-purple-v2.webp` | 1920×1080 |
| 霧・パープル | スマートフォン | `background-mist-purple-mobile-v2.webp` | 1080×1920 |
| 月夜・ブルー | PC | `background-moon-blue-v2.webp` | 1920×1080 |
| 月夜・ブルー | スマートフォン | `background-moon-blue-mobile-v2.webp` | 1080×1920 |
| 付喪神・グリーン | PC | `background-tsukumogami-green-v2.webp` | 1920×1080 |
| 付喪神・グリーン | スマートフォン | `background-tsukumogami-green-mobile-v2.webp` | 1080×1920 |
| 妖怪の里・ピンク | PC | `background-yokai-village-pink-v2.webp` | 1920×1080 |
| 妖怪の里・ピンク | スマートフォン | `background-yokai-village-pink-mobile-v2.webp` | 1080×1920 |

## 比較・適用イメージ

- `comparison-desktop.png`：PC背景5種
- `comparison-mobile.png`：スマートフォン背景5種
- `app-previews/application-preview-desktop.png`：PCレイアウト。左ナビ、ホーム・ToDo・カレンダー・設定要素、和紙ライト面／妖怪ダーク面を重ねた参考画像
- `app-previews/application-preview-mobile.png`：縦スクロールと開閉メニューを想定したスマートフォン参考画像。ライト面／ダーク面を併記

適用イメージは背景の上にUI面を合成した静的な比較用モックです。アプリへの組み込みやCSS変更は含みません。

## 生成・書き出し

既存テーマの各PC画像・スマートフォン画像を参照し、それぞれの画面比率に合わせて構図を新規生成しました。生成画像を指定寸法のWebPに書き出しています。素材の命名は既存の `background-{theme}.webp`／`background-{theme}-mobile.webp` に合わせて `-v2` を追加しています。
