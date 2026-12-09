# つくも帖｜シンプルモード背景素材

## アプリで使用する着物の地紋

Work納品の背景タイル10点を `src/main/resources/static/images/backgrounds/simple/kimono/` に配置しています。各テーマにライト用とダーク用の1024×1024 WebPがあり、PCとスマートフォンで共用します。画面背景と設定画面のプレビューは、同じテーマ・明るさの素材を参照します。

| 表示名 | ファイル名の接頭辞 |
| --- | --- |
| 柿色（花唐草） | `kakiiro-floral-arabesque` |
| 藤鼠（菱文様） | `fujinezumi-diamond` |
| 藍鼠（青海波） | `ainezumi-seigaiha` |
| 利休鼠（流水文様） | `rikyu-grey-flowing-water` |
| 灰桜（七宝） | `haizakura-shippo` |

接尾辞は `-light.webp` または `-dark.webp` です。以下の和紙素材の説明は旧版の資料です。

シンプルモード専用の和紙背景素材一式です。妖怪モード用背景やアプリのソースコードは含まず、変更していません。

## フォルダ構成

- `textures/washi-light-neutral.webp`：ライト表示用の和紙繊維テクスチャ（1024×1024、継ぎ目を目立ちにくくしたタイル）
- `textures/washi-dark-neutral.webp`：ダーク表示用の和紙繊維テクスチャ（1024×1024）
- `overlays/chiyogami-corners.png`：千代紙風の透過模様（1024×1024、周辺装飾）
- `decorations/washi-corner-ornament.svg`：拡大縮小可能な和風縁飾り。`currentColor`で色を指定
- `css/simple-mode-backgrounds.css`：5色、ライト／ダーク、カード表示、狭幅画面のCSS例
- `previews/comparison-pc.jpg`：5色×ライト／ダークのPC比較。和紙カードを配置
- `previews/comparison-mobile.jpg`：5色×ライト／ダークのスマートフォン縦長比較。和紙カードを配置
- `asset-list.csv`：ファイルごとの素材名、パス、サイズ、形式、容量、透過、対応表示を記載

## テーマカラー

CSSでは以下の属性値を使います。

- `hyakki-orange`
- `mist-purple`
- `moon-blue`
- `tsukumogami-green`
- `yokai-village-pink`

「つくも帖 背景素材セット五景.png」の一覧画像を色系統の参照にしました。個別の元背景ファイル（PC・スマートフォン差分）は素材一覧にないため、厳密な色採取や個別ファイルの破損確認はできていません。これらの色値は一覧画像に沿った比較用の提案値です。色値は `css/simple-mode-backgrounds.css` の各 `[data-theme]` ルールで調整できます。

## CSSでの使用例

```html
<div class="simple-mode light" data-theme="hyakki-orange">
  <section class="paper-card">カードの内容</section>
</div>
```

```css
@import url("./css/simple-mode-backgrounds.css");
```

ライト用テクスチャはテーマ色の上に `multiply` で重ね、繊維の明暗を残します。ダーク用はテーマ色に合わせた暗色の上に `multiply` で重ね、深い紙色の濃淡を出します。千代紙模様は透過PNGで、背景の最上層に配置します。黒い半透明画像をかぶせる方式ではありません。

CSSファイルの例では、カードに淡い不透明背景を指定しています。画面中央に本文や操作領域を置く場合はカード背景を保ち、細かな模様が文字の裏に直接出ないようにしてください。縁飾りSVGは必要な画面だけに重ね、色は親要素の `color` で指定できます。

## PC・スマートフォンへの適用

テクスチャは背景全体へ引き伸ばさず、CSSで反復表示します。これによりPC・スマートフォンで模様の大きさが極端に変わりにくく、画面比率にも追従します。CSS例では狭幅画面で反復サイズを小さくしています。PNG模様は表示領域に合わせて拡縮する周辺装飾です。

比較画像は配色・カード視認性・縦横比の確認用です。PC／スマートフォンの実画面での組み込み確認ではありません。文字色、実際のカード寸法、使用フォントとの最終確認はアプリ画面で行ってください。

## 素材の性質と未確認事項

- 和紙タイル2点は不透明WebPです。CSSでテーマ色を与えるため、5色分を個別に描き直す構成ではありません。
- 千代紙模様は透過PNGです。角飾りの細部は小さな画面で強くならないよう、低い不透明度にしています。
- SVGはベクター形式なので表示サイズを変えても輪郭が荒れにくい素材です。
- 5景の一覧画像で色系統を確認し配色を調整しています。個別背景のPC/スマートフォン元ファイルによる厳密な照合は未確認です。
