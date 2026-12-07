# Washi-style texture source

- File: `washi-fibers.jpg` (2K JPEG, used without changing the image file)
- Asset: Natural washi paper texture, made with an ambientCG asset.
- Source and license: https://www.meshy.ai/textures/paper/natural-washi-paper
- Download: https://cdn.meshy.ai/landing-assets/textures/paper/natural-washi-paper/natural-washi-paper-2k.jpg
- License: CC0 1.0 Universal (commercial use and modification permitted; no attribution required).
- License text: https://creativecommons.org/publicdomain/zero/1.0/
- The asset is stored locally and displayed with CSS filters. No image service or generative API is used at runtime.
- Accessed: 2026-11-05.
# シンプルモード背景（追加素材）

利用者提供の `tsukumo-simple-background-assets.zip` 内の和紙テクスチャ2点、千代紙風透過模様、和風縁飾りを使用。元README・素材一覧は `assets/backgrounds/simple/` に保存し、配信用素材は `src/main/resources/static/images/backgrounds/simple/` に配置。参考CSSは既存style.cssへ必要部分のみ統合。

配色は既存の妖怪背景原版の色系統と比較。オレンジ・パープル・ブルー・ピンクは提案値を採用し、グリーンは付喪神背景のくすんだ草木色に合わせ、アクセントを `#648569` から `#7c8564` へ調整。本文・カード・ダーク表示の既存色は維持する。

背景選択欄の修正時に、プロジェクト直下の `tsukumo-simple-background-assets/tsukumo-simple-background-assets/` と配信用4素材のSHA-256一致を確認した。比較画像・参考CSS・管理一覧は配信用フォルダに置かない。

今回の確認対象は利用者が指定した `otomo-yokai-assets-complete/otomo-yokai-assets/`。README・asset-list.csv・animation-manifest.jsonを照合した。管理一覧871件（出力済み18件・制作済み853件）、88動作（4体82動作・新規鴉墨6動作）の参照先が存在する。フォルダ名や制作記録を根拠に品質承認済み・正式採用とは扱わない。採用枠と動作品質は未確定のため、今回アプリへ追加しない。新規鴉墨も不採用とし、既存Codex Pet由来の `kasumi-assets.zip` は保持する。現在のテーマ5色も採用未決定の確認用実装であり、上記のグリーン調整は過去の実装経緯である。
