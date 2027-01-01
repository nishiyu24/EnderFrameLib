# ほかの MOD との確認表

[EF7-2](MOD_IMPROVEMENT_PLAN.md#ef7-2) の結果。開発の起動（配布 JAR ではない）で、Minecraft 1.21.1・Java 21・Windows 11 の実機を使って確かめた。確かめた日は 2026-12-27（JEI との連携は 2026-12-29、画面の一部のページとツールチップ・EMI・REI・操作とツールチップを変える MOD は 2026-12-30、KubeJS と MOD の数が多いサーバー、速さは 2026-12-31）。

## 結果

| 相手 | 版 | NeoForge | 結果 |
| --- | --- | --- | --- |
| JEI | 19.76.1.484 | 21.1.248・21.1.269 | **動く**（[EF2-1](archive/01_mod_improvement_plan_through_ef2-19.md#ef2-1) を直した後）。レシピを 7 秒見て戻っても、機械の値が動き、ボタンが効く。アイテムの一覧は、コンテナ画面のページに重ならない。コードからも開ける（`showRecipes`） |
| JEI との連携（[EF6-5](archive/01_mod_improvement_plan_through_ef2-19.md#ef6-5)） | 19.8.5.119〜19.76.1.484 | 21.1.248 | **動く**。使う MOD は何も書かなくてよい。19.24 より前では、コンテナ画面のページのアイテムから R・U で引けない（ほかは効く） |
| JEI と、画面の一部のページ・ツールチップのページ（[EF8-7](archive/01_mod_improvement_plan_through_ef2-19.md#ef8-7)） | 19.76.1.484 | 21.1.248 | **動く**。アイテムの一覧は、持ち物の画面に置いたページを避ける。一覧のアイテムを指したときも、ページのツールチップが出て、JEI が足す行も入る |
| Sodium | 0.8.13 | 21.1.248 | **動く**。ワールドの画面の色はページのままで、前後関係も素の Minecraft と同じ |
| Sodium | 0.8.15 | 21.1.269 | **動く**（JEI と一緒に）。この版の Sodium は NeoForge 21.1.262 以上を求める |
| Iris（シェーダーなし） | 1.8.14-beta.1 と Sodium 0.8.13 | 21.1.248 | **動く**。色はページのまま |
| Iris + Complementary Reimagined | r5.10.1 | 21.1.248 | **動く**（白飛びを直した後。JEI と一緒に） |
| Iris + MakeUp Ultra Fast | 9.6b | 21.1.248 | **動く**。昼の灰色は、素の Minecraft の同じ板より暗い |
| EMI | 1.1.24 | 21.1.248 | **動く**（[EF7-4](archive/02_mod_improvement_from_ef10.md#ef7-4) を直した後）。一覧はページを避け、枠とページのアイテムから R・U でレシピを開いて戻れる。一覧のアイテムをページへ落とせ、ページの欄に打つ字も取られない（[EF7-5](archive/02_mod_improvement_from_ef10.md#ef7-5)）。サーバーが開いたページなど、コンテナの無い画面では、EMI は働かない。コードからも開ける（`showRecipes`。コンテナの画面だけ。[EF14-1](archive/02_mod_improvement_from_ef10.md#ef14-1)） |
| REI | 16.0.799（Cloth Config・Architectury と一緒に） | 21.1.248 | **動く**（同じ直しの後）。EMI と同じことに加えて、コンテナの無いページのアイテムからも R・U で引け、コードからも開ける（`showRecipes`） |
| Controlify（コントローラー） | 3.0.1（YACL 3.8.2 と一緒に） | 21.1.248 | **動く**。入れた状態で、ページの寿命・画面の一部のページ・ツールチップのスクリプトが全て合。コントローラーそのものは、つないで確かめていない |
| Legendary Tooltips | 1.5.5（Iceberg・Prism と一緒に） | 21.1.248 | **動く**。ページのツールチップも、Minecraft のツールチップの中のページも出る |
| Obscure Tooltips | 4.2.5（Fragmentum と一緒に） | 21.1.248 | **ページのツールチップは出ない**。この MOD が全てのツールチップを自分の物に置き換えるため。落ちたり重なったりはしない |
| KubeJS（[EF12-2](archive/02_mod_improvement_from_ef10.md#ef12-2)） | 2101.7.2-build.382（Minecraft 26.1.2 では 26.1.2-8.0.9） | 21.1.248 | **動く**。スクリプトからページ・HUD・ワールドの画面・コンテナのページを出せる。クライアントのスクリプトからも、キーで開く画面と手元だけの HUD を出せ、この MOD の無いサーバーでも動く（[EF12-4](archive/02_mod_improvement_from_ef10.md#ef12-4)）。KubeJS と一緒に入る Rhino で、手元のページの `<script>` も動く（[EF12-3](archive/02_mod_improvement_from_ef10.md#ef12-3)） |
| MOD の数が多い専用サーバー | サーバー 56 個、クライアント 58 個（下の一覧） | 21.1.269 | **動く**。2 人がつなぎ、ページ・HUD・ワールドの画面・欄の入力・追跡表示を同時に使えた。サーバーの記録に、この MOD の警告は無い |

## MOD の数が多いサーバーで入れたもの

Applied Energistics 2・Almanac・AppleSkin・Architectury・Athena・Balm・Better Advanced Tooltips・Biomes O' Plenty・Bookshelf・Carry On・CC: Tweaked・Cloth Config・Clumps・Cobblemon・Comforts・Create・Curios・Enchantment Descriptions・Explorer's Compass・Farmer's Delight・FerriteCore・GeckoLib・GlitchCore・GuideME・Immersive Engineering・Jade・JEI・JourneyMap・Kotlin for Forge・KubeJS・Lithium・Lithostitched・Lootr・Mekanism・Mezz Config・ModernFix・Moonlight・Oritech・Patchouli・Polymorph・Prickle・Refined Storage・Rhino・Sophisticated Backpacks・Sophisticated Core・spark・Supplementaries・Tectonic・TerraBlender・Terralith・Waystones・Xaero's Minimap・Xaero's World Map・YUNG's API・YUNG's Better Dungeons・YUNG's Better Mineshafts。クライアントには、これに Sodium と Iris を足した。2026-12-30 に取った、1.21.1 用の版。

- Sodium と Iris は、サーバーには入れない。Sodium はサーバーの起動を止める（この MOD とは関係ない）。
- Cobblemon の案内（画面の右）は、ページの画面の上にも出る。
- この組では、偽のプレイヤーを使う GameTest（`runPackagedGameTestServer`）は使えない。KubeJS や Carry On が、入ったプレイヤーへすぐに送り、偽の接続では失敗する。

## シェーダーの下での色

シェーダーは光と色を作り替えるので、ページの色とぴったり同じにはならない。合わせる相手は、Minecraft が最大の明るさで描く同じ灰色の板（`text_display` の背景 `#808080`）にした。値は画面の画素の赤・緑・青。

| シェーダー | 時刻 | 素の Minecraft の板 | 直す前のページ `#808080` | 直した後 |
| --- | --- | --- | --- | --- |
| なし | 昼・夜 | 126, 126, 126 | 128, 128, 128 | 128, 128, 128 |
| Complementary | 昼 | 130, 128, 127 | 233, 217, 209 | 137, 134, 133 |
| Complementary | 夜 | 114, 90, 82 | 245, 230, 219 | 121, 96, 87 |
| MakeUp | 昼 | 186, 161, 136 | 154, 124, 96 | 149, 116, 86 |
| MakeUp | 夜 | 245, 229, 183 | 245, 230, 178 | 243, 225, 168 |

直す前は、ページの板を「パーティクル」の形で描いていたので、Complementary が光を足しすぎて灰色がほぼ白になっていた。シェーダーパックが描いている間だけ、Minecraft が光る看板の字や地図を描くのと同じ形で描く。夜に画面の周りがにじんで光る見た目は、その分弱くなる。

## 影の描画

手に持った画面は、影のためにもう 1 度**貼られる**が、ページは**描き直されない**（動くページで、3 秒に 84 回。置いた画面の 81〜85 回と同じ）。足される費用は板 1 枚を貼る分だけ。

## 速さ

2026-12-31 に、開発機（i9-12900K・RTX 3070 Ti）で、[EF0-1](MOD_IMPROVEMENT_PLAN.md#ef0-1) の場面 B〜D と F を測った。Minecraft 1.21.1・NeoForge 21.1.248。値は、画面を出していないときとの差の中央値（ms）。「開くとき」と「映るまで」は、掛かった時間そのもの。線は、ほかの MOD の無い開発機のための見込みで、合否を決める物ではない。

| 場面 | 見込みの線 | ほかの MOD なし | JEI | Sodium | Iris + Complementary |
| --- | ---: | ---: | ---: | ---: | ---: |
| 静止した画面 20 枚（各 3×2 ブロック）を前に見る。CPU | 1 | 0.19 | 0.16 | 0.19 | 0.37 |
| 〃 GPU | 0.2 | 0.11 | 0.12 | 0.15 | 0.30 **超** |
| 同じ 20 枚に背を向ける。CPU | 0.25 | 0.04 | 0.01 | 0.21（未判定） | 0.43 **超** |
| 〃 GPU | 0.1 | 0.02 | 判定できず | 0.09（未判定） | 0.17（未判定） |
| 動く画面 4 枚、距離 3。CPU | 2 | 1.26 | 1.32 | 1.15 | 1.17 |
| 〃 GPU | 0.4 | 0.31 | 0.32 | 0.38（未判定） | 0.50 **超** |
| 距離 16。CPU | 2 | 1.12 | 1.10 | 1.04 | 1.06 |
| 〃 GPU | 0.4 | 0.31 | 0.32 | 0.21（未判定） | 0.46 **超** |
| 距離 48。CPU | 2 | 0.86 | 0.85 | 0.74 | 0.70 |
| 〃 GPU | 0.4 | 0.28 | 0.32（未判定） | 0.32 | 0.44（未判定） |
| 54 枠のコンテナ画面。CPU | 1.5 | 0.65 | 2.27（未判定） | 0.68 | 0.62 |
| 〃 開くときの最も長いフレーム | 50 | 21.3 | 59.5（未判定） | 21.3 | 28.9（未判定） |
| 〃 映るまで | 250 | 33 | 85 | 32 | 39 |
| 起動の後、最初に開く画面。最も長いフレーム | 125 | 41.8 | 43.0 | 41.5 | 37.0 |
| 〃 映るまで | 500 | 197 | 163 | 172 | 187 |

- **超** は、範囲の全てか 3 回の中央値が線の外。未判定は、ばらつきが線までの余裕より大きい。合になるまで測り直すことはしていない。
- 20 ms を超えるフレームの割合は、どの組でも増えなかった。
- **JEI**　コンテナ画面の CPU が増えたのは、JEI の一覧の分。Minecraft の普通の箱でも 0.65 → 2.56 ms になる。開くときの最も長いフレームは、普通の箱（7.5 ms）より長く、この MOD のページで増えている。背を向けた画面の GPU は、比べる側が 1 回だけ 75 fps に落ちたので、判定できない。
- **Sodium**　線を超えたものは無い。背を向けた画面の CPU が 0.04 → 0.21 ms に増えた。原因は調べていない。
- **Iris + Complementary**　ワールドの画面の GPU が、1.5〜2.8 倍になる。影のために画面をもう 1 度貼る分（上の「影の描画」）が入っているはずだが、内訳は測っていない。

## まだ見ていないこと

- 下の「速さ」で線を超えたところの原因。特に、背を向けた画面の CPU が Sodium と Iris で増えるわけ。
- JEI・Sodium・Iris のほかの MOD を入れたときの速さ。
- 画面の中のマイクラのサンプル（EF9）は、Sodium でも Iris + Complementary でも起動し、歩く・掘る・置くまで合だった。自動の確認を時間で止めたので、その後の項目（Sodium は壁の中から、Iris はピストンから）は見ていない。
- ほかの GPU・OS と、上に無いシェーダーパック。

## もう一度確かめる方法

動くかは、次の手順で見る。

1. 相手の MOD の JAR を `build/<場所>/mods/` に、シェーダーパックを `build/<場所>/shaderpacks/` に置く。パックの名前は `build/<場所>/config/iris.properties` に `enableShaders=true` と `shaderPack=<ファイル名>` で書く。
2. `./gradlew runMcworldClient -PefDir=<場所> "-PefJvm=compat.check=jei+recipe+world" -PefJei` を実行する。`jei` と `recipe` は JEI が要る。`world` だけなら `-PefJei` は要らない。JEI の版は `-Pjei_version=19.8.5.119` の形で替えられる。スクリプト `viewer` は、JEI・EMI・REI のどれか 1 つと一緒に流す（EMI・REI の JAR は、必要な MOD と一緒に `build/<場所>/mods/` へ置く）。
3. 自動でワールドを作り、1 分ほどで終わる。結果はログの `[compat] 合／否` と、`build/<場所>/compat/` の画像。
4. MOD の数が多いサーバーは、`scripts/duo-check.sh` を使う。サーバーの JAR を `build/duoServer/mods/`、クライアントの JAR を `build/duoDev/mods/` と `build/duoWatcher/mods/` に置いてから流す。ほかの MOD の動物にも板が出るので、「2 頭の頭の上に板が出る」と、その色は否になる。

速さは、`scripts/perf-check.ps1` に相手の MOD のフォルダーを渡す。中身（`mods/`・`shaderpacks/`・`config/`）を、場面ごとのゲームのフォルダーへコピーしてから測る。1 組 9 分ほどで、結果は `build/perf-check-<フォルダー名>.txt` に出る。測っている間は PC に触らない。

```
powershell -ExecutionPolicy Bypass -Command "& scripts\perf-check.ps1 -Only 'B C Cgpu D' -Mods build\efmods\sodium"
powershell -ExecutionPolicy Bypass -Command "& scripts\perf-check.ps1 -Only 'B C Cgpu D' -Mods build\efmods\jei -Gradle '-PefJei'"
```

JEI は Gradle が入れるので、`build\efmods\jei` は空のフォルダーでよい。
