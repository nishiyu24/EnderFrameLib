# EnderFrameLib 改善計画（MOD だけで直せるもの）

**作成 2026-12-23・整理 2026-12-30**　Minecraft の中で「便利・速い・落ちない・軽い」にするため、エンジン（Bulix）を変えずに MOD 側だけで直すことと、足すことをまとめる。エンジンを変えないと直らないことは、[エンジンとの関係](#engine)に置く。

ここに書くのは、**残っていることと、これからも守る決まりだけ**。済んだ件の原因・直し方・計測の値・日ごとの記録は、[2026-12-30 までの計画書の全文][記録]にある（以下「記録」）。`EF…` の番号のリンクは、残っている件ならこの文書の中、済んだ件なら記録へ飛ぶ。

[現在地](#summary) ｜ [計画](#list) ｜ [確かめていないこと](#unchecked) ｜ [分かっている制限](#limits) ｜ [エンジンとの関係](#engine) ｜ [進め方](#rules) ｜ [調べて問題が無かったもの](#cleared) ｜ [済んだ件の索引](#done)

<a id="summary"></a>

## 1. 現在地

- **残っている件は 20 件。** [1 つの順番](#list)で進める。前からの残りが 4 件（[EF0-1] の一部・[EF7-2]・[EF7-3]・[EF9-9]）、相手の MOD を上回るために 2026-12-30 に足した件の残りが 15 件（EF11〜EF18）、本体の登録を 0 にする件が 1 件（[EF10-5]）。
- **済んだのは 120 件。** 番号の一覧は[索引](#done)。
- **公開の前に形を決めるもの**は、全て済んだ。開発用の部品とコマンドは本体に無い（[EF13-11]。DevTools の JAR は [EF13-7]、`/ef` に足す口は [EF13-10]、KubeJS の画面のブロックは [EF12-5]）。ほかの MOD が使う型は全て `api/` にあり、NeoForge の型を含まない（[EF10-2]）。通信は、MOD の無い相手ともつながる（[EF10-1]）。
- **実用に足るかの判断は「条件つき」のまま。** 3 つの条件のうち、[EF2-5] の修正と、2 人でつないだ実機の確認（`scripts/duo-check.sh`。4 つの版で合）は済んだ。残りは、低性能 PC で全ての線を満たすこと（[EF0-1]）。
- エンジンは `2.0.0-rc.12` に固定している。次に取り込むのは rc.13 で、MOD の最初の beta に載せる（2026-12-30 の利用者の決定）。

<a id="list"></a>

## 2. 計画

**目標**　Minecraft の中で「便利・速い・落ちない・軽い」にし、同じ役割の MOD「ApricityUI」（以下「相手」）を、全ての面で上回る（2026-12-30 の利用者の決定）。直し残した件と、2026-12-30 に実機とソースで相手と比べて見つけた件を、1 つの順番で進める。

**進め方**

- 順の小さい方から進める。1 件ごとに、試験と実機の確認まで終えてから次へ移る。「順不同」の件は、いつ始めてもよい。
- **★ は、最初の beta に必ず入れる。**「目標」は、beta までに直すことを目指す。ほかは、間に合った分だけ入れる。beta は NeoForge 1.21.1 を必須とし、Fabric は間に合えば同時に出す。
- **rc.13 が出たら、順のどこにいても、作業中の件を終えてから「rc.13」の行を行う。** 済んだら beta を出し、残りの順へ戻る。★ が残っていれば、beta の前に済ませる。
- **HTML と CSS に、MOD 独自の要素・属性・プロパティ・値を新しく足さない。例外は作らない**（2026-12-30 の利用者の決定）。相手が独自の要素で出している機能（レシピ、材料の候補、エンティティの向きなど）は、Java と KubeJS の API で出す。
- **本体は純粋なライブラリにし、開発用の物は別の JAR「EnderFrameLib DevTools」（以下「DevTools」）に置く**（2026-12-31 の利用者の決定）。分け方は [EF13-7] と [EF13-11]。
- エンジンを変えないと直らない差は、[5.1](#engine-open) に置く。

「前提・状態」が「—」の件は、まだ始めておらず、今すぐ始められる。各件の節は、番号の順に並べる。

| 順 | 件 | できるようになること | beta | 前提・状態 |
| --- | --- | --- | :---: | --- |
| rc.13 | [5.2](#engine-next) | エンジンの rc.13 を取り込み、要らなくなる避け方を外す | 前に行う | rc.13 を待つ |
| 〃 | [EF0-1] | 低性能 PC での合否 | 前に行う | 1 回目は済み。rc.13 の候補が出たとき |
| 3 開発ツール | [EF13-6] | AI 用の手引きと、日本語・英語・中国語の文書 | | — |
| 〃 | [EF10-5] | EnderFrameLib の無い NeoForge のクライアントも、入れたサーバーに入れる | | — |
| 4 表示と部品 | [EF14-1] | レシピと、材料の候補の切り替え | | — |
| 〃 | [EF14-2] | エンティティの向きと静止、ワールドの画面の傾きと追従 | | — |
| 〃 | [EF14-3] | ほかの画面の手前に出る HUD と通知 | | — |
| 〃 | [EF14-4] | ページごとの拡大と縮小 | | — |
| 〃 | [EF15-1] | 窓・右クリックのメニュー・ツールチップ・色とファイルの選択 | | — |
| 〃 | [EF15-2] | テーマを増やし、切り替えて見比べる | | [EF15-1] の後 |
| 5 広げる | [EF16-1] | Modrinth・CurseForge・Maven への公開と、中国語の表示 | ★ | — |
| 〃 | [EF16-2] | 配布 JAR を小さくする | | — |
| 〃 | [EF17-1] | Fabric 1.21.1 で、画面と HUD が動く | | — |
| 〃 | [EF17-2] | Fabric で、通信とワールドの画面が動く | | [EF17-1] の後 |
| 〃 | [EF17-3] | Fabric で、コンテナと設定の画面が動く | | [EF17-2] の後 |
| 〃 | [EF18-1] | 素の Minecraft に入れるためのインストーラー | | [EF17-1] の後 |
| 6 新しい Minecraft | [EF7-3] | 26.1.2・26.2・26.3 で、1.21.1 と同じ機能が動く | | 試作（ページが映り、操作でき、2 人でもつながる）。大半は rc.13 の後 |
| 〃 | [EF18-2] | ローダーなしで動かす試作（26.x） | | [EF7-3] の後 |
| 最後 | [EF9-9] | 開発用のサンプル: 元のワールドへ保存する | | [EF9-8] で問題が出ないことが前提 |
| 順不同 | [EF7-2] | よく一緒に使う MOD と動くことを確かめた表 | | 一部済。終わりとせず、順次足す |
| 順不同 | [EF11-6] | サンプルの MOD と KubeJS のサンプルを、もっと良くする | | いつでも。直す所は、始めるときに利用者に聞く |

**やらないと決めたもの**

| もの | 理由 |
| --- | --- |
| JavaScript の実行系を JAR に入れる | 重くなる。KubeJS か Rhino が入っているときだけ、口をつなぐ（[EF12-3]） |
| Windows の部品（WebView2）で本物の Web ページを映す | Windows でしか動かない |
| Forge 1.20.1 とそれより前 | エンジンに Java 21 が要る |
| DevTools を本体の JAR に入れて、設定で切る | 使わない人にも、外から操作する口を配ることになる（[EF13-7]） |
| DevTools を、本体の配布のページに追加のファイルとして付ける | Modrinth の決まりに合わない（[EF16-1]） |

<a id="ef0-1"></a>

### EF0-1　計測の場面と基準の値を固定する

**残り**　**rc.13 の候補で、低性能 PC の合否を出す。** 1 回目（2026-12-30。公開前のエンジンにつないだコピー）は、33 項目のうち合が 30、未判定が 2（どちらも場面 D）、否が 1（上の B1）。値と手順の元は、エンジンの計画書の「Surface での計測」と M6a-21。

**「20 ms を超えるフレームの割合」の測り方は直した**（2026-12-30）。1 回目で B1 だけが否（差 3.1%、線は 1%）になったが、画面が 1 つも無くても 31.5〜33.8% が 20 ms を超えていた。Minecraft の FPS の上限は OS の時計の刻みで待つので、間に合ったフレームも 20 ms を超える。計測の間は上限を外し、フレームの始まりをスクリプトが 60 分の 1 秒ごとにそろえる（`PerfPace`。`PerfPaceTest`）。開発機では、画面があってもなくても 0.00% になった。線の 1% は動かしていない。低性能 PC では、まだこの測り方で測っていない。

開発機の最も新しい値（2026-12-30。[速さの表][速さの表]）では、否の項目はどの版にも無い。1.21.1 の C の GPU は 0.31 ms（線は 0.4）。2026-12-28 の値は 0.42〜0.48 ms で、未判定だった（[記録][EF0-1 記録]）。低性能 PC で C の GPU が線を超えたら、ミップマップを変わった範囲だけ作り直す案（[EF3-2] の「残した案」）を初めに試す。

**合格の線（2026-12-27。測る前に決めた）**　値を見てから線を動かさない。動かすなら、理由と前の値をここに残す。`PerfCheck` の `LINES` はこの表のコピーなので、片方だけを変えない。

時間は、同じ起動・同じ場所で画面を出していないときとの差（1 フレームあたりの中央値）。CPU は Minecraft の描画のスレッドの時間、GPU はフレームの間隔。

| 記号 | 場面 | 見るもの | 低性能 PC（合格の線） | 開発機（見込みの線） |
| :---: | --- | --- | ---: | ---: |
| A | 画面なし（MOD を入れただけ） | MOD の CPU | 0.2 ms | 0.1 ms |
| B1 | 静止した 3×2 の画面 20 枚（1152×768）を前に見る | CPU・GPU | 2 ms・2 ms | 1 ms・0.2 ms |
| B2 | 同じ 20 枚に背を向ける | CPU・GPU | 0.5 ms・0.5 ms | 0.25 ms・0.1 ms |
| C | 動く 3×2 の画面 4 枚。距離 3・16・48 ブロック | CPU・GPU（描き直したフレーム） | 4 ms・4 ms | 2 ms・0.4 ms |
| D | 54 枠のコンテナ画面 | 開いた後の CPU | 3 ms | 1.5 ms |
| D | 〃 | 開くときの最も長いフレーム・映るまで | 100 ms・500 ms | 50 ms・250 ms |
| E1 | 追跡表示とモブ 30 体 | CPU・GPU・サーバーの tick | 4 ms・2 ms・2 ms | 2 ms・0.2 ms・1 ms |
| E2 | 追跡表示とモブ 100 体 | 〃 | 8 ms・4 ms・5 ms | 4 ms・0.4 ms・2.5 ms |
| F | 起動の後、最初に開く画面 | 最も長いフレーム・映るまで | 250 ms・1000 ms | 125 ms・500 ms |
| G | 閲覧者 40 人のページで、毎 tick 50 個の値を変える | 1 人あたりの量・サーバーの tick | 1 tick 1 パケット・25 KB/秒・2 ms | 同じ・同じ・1 ms |
| 共通 | A〜E を 60 FPS に限って動かす | 20 ms を超えるフレームの割合（画面なしとの差） | 1% | 1% |

- **低性能 PC**　Surface Pro 8（i7-1185G7・内蔵 GPU）。合否はこの機械で決める。
- **開発機**　i9-12900K・RTX 3070 Ti。線は CPU を 1/2、GPU を 1/10 にした見込みなので、結果も「見込み」とだけ書く。

**判断の仕方**

| 判断 | 条件 |
| --- | --- |
| 実用に足る | 低性能 PC で全ての線を満たし、[EF2-5] が直り、2 人でつないだ実機の確認も通る |
| 条件つき | 届かない線があるが、原因が計画にある件で、直した後に測り直して満たせる見込みがある |
| 足りない | 原因がエンジンや設計の根にあり、計画にある件を直しても届かない |

- **前に見ている画面（B1・C）**　画面の「あり」と「なし」を 16 フレームごとに切り替え、隣どうしの差の中央値と、その 95 % の範囲を出す。範囲の全てが線の内なら合、全てが外なら否。
- **ほか（切り替えられないもの）**　出す前と後に比べ、3 回の中央値で決める。3 回のばらつき（最大 − 最小）が線までの余裕より大きければ未判定。
- 決まらなければ「未判定」と書き、合になるまで測り直さない。

**いつ測るか**　窓で時間を測るのは、低性能 PC での判断と、エンジンの版か描画そのものを変えたときだけ。普段は、描き直しの枚数と回数を単体試験（`RepaintSequenceTest`・`StateTrafficTest`・`SessionRestTest`）で見る（2026-12-28 の利用者の決定）。測り方の中身と、こう決めた理由は[測り方の記録][測り方の記録]。

**低性能 PC で測る手順**

1. このリポジトリの `dev` を置く。要るのは JDK 21 以上（`java` が PATH にある）、Git for Windows、初回のネットワーク。
2. 充電器をつなぎ、ほかのアプリを閉じる。測っている間は触らない。
3. PowerShell をリポジトリの直下で開き、初めに短い試し（値は使わない）、次に本番を走らせる。

   ```
   powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1 -Low -Smoke
   powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1 -Low
   ```
4. 最後に出る `build\perf-check.txt` を 1 つ持ち帰る。入るのは機械の型番・OS とドライバの版・測った値だけで、名前やファイルの場所は入らない。
5. `undecided` が出た場面だけを `-Only "Cgpu E"` のように 1 度だけ取り直し、それでも決まらなければ未判定と書く。

<a id="ef7-2"></a>

### EF7-2　よく一緒に使う MOD との確認表

結果は[確認表](MOD_COMPATIBILITY.md)に置く。JEI・EMI・REI・Sodium・Iris・Controlify・ツールチップの 2 つ・KubeJS・MOD の数が多い専用サーバーは済み（[記録][EF7-2 記録]）。

**進め方**　終わりとせず、順次行う（2026-12-31 の利用者の決定）。確かめるたびに、結果を確認表へ足す。

速さは、JEI・Sodium・Iris + Complementary の 3 組を 2026-12-31 に測った（[結果](MOD_COMPATIBILITY.md)）。

**次に行うもの**

- 背を向けた画面 20 枚の CPU が、Sodium で 0.04 → 0.21 ms、Iris で 0.43 ms に増える原因を調べる（線は 0.25 ms）。見えない画面まで描く所に入っていないかを、呼ばれた回数で見る。
- JEI を入れたときに、コンテナのページを開くフレームが 21 → 59 ms に延びる原因を調べる（線は 50 ms。ばらつきが大きく未判定）。
- Iris で、ワールドの画面の GPU が線を超える分（静止した画面 20 枚で 0.30 ms。線は 0.2 ms）の内訳を調べる。

<a id="ef7-3"></a>

### EF7-3　新しい Minecraft（26.1.2・26.2・26.3）で動かす

ソースはコピーせず、`src/main` を元に、違う所だけを `src/mc` に置く。組み方と起動の仕方は `CONTRIBUTING.md`、決めた形・直した不具合・確かめたことは[記録][EF7-3 記録]。`scripts/check.sh` と CI は 26.1.2 と 26.2 も流し、26.3 は固定したエンジンが 2.0.0 になるまで飛ばす。

**まだの機能（26.x）**　場所は空くか、何も出ない。

- アイテム・エンティティ・場面（`<mc-entity>`・`<mc-scene>`）・Minecraft の書体・`item:` の画像。
- 手に持ったアイテムと地図のページ。
- HTML を保存したらすぐ出す仕組み。

**エンジンの次の版（rc.13）を待つもの**　公開されるまで着手しない（2026-12-29 に決めた）。上から順に行う。

1. **全ての Minecraft の版を、次のエンジンにそろえる。** 1.21.1 も一緒に替える。替えるときにやることは [5.2](#engine-next)。`src/mc/26.3.properties` の `engine` を消し、26.3 を `scripts/check.sh` と CI に入れる。
2. **アイテムと Minecraft の書体を描く。** エンジンと GL を分け合う口（`HostGpu`）の形が変わるので、1 の後にする。
3. **エンティティ・場面・手に持ったアイテム・地図。**

26.x の JAR は、2 が済むまで配らない（案）。アイテムの絵が空くページを、プレイヤーに渡さないため。

**待たずにできるもの**

- HTML を保存したらすぐ出す仕組み。
- 26.3 で窓を広げると、HUD が 1 フレームだけ、前の窓の大きさの場所に出る（再現。2027-01-01、スクリプト `place`。広げるたびに出る。1.21.1 と 26.1.2 では出ない）。ページの画面・アイテムの枠・画面の一部は、26.3 でも合。
- 26.3 の、文字のほかのキー（矢印・F キーなど）を本物のキーボードで押して確かめる。
- 26.x の、ほかの画面に置いたページ（[EF8-7]）での日本語の入力を確かめる。

<a id="ef9-9"></a>

### EF9-9　元のワールドへ保存する（開発用のサンプル）

**目的**　[EF9-8] のワールドをコピーせずに開き、遊んだ分を元のワールドへ残す。

**サンプルの決まり**　置き場所は開発の起動だけ（`src/devTest` の `devtest/mcworld`。配布 JAR には入らない）。いつでも別のリポジトリへ移せる形に保つ（`McWorldBoundaryTest`）。Minecraft のファイルを、リポジトリにも JAR にも入れない。段が終わったら止まり、見せてから次へ進む。

**調べたこと**（2026-12-27。コードを読んだだけ）

- `LevelStorageSource#createAccess` で開くと、`session.lock` を取る。同じワールドを 2 重に開けない（外で遊んでいるワールド自身も選べない）。
- **今の書き方のままだと、元のワールドを壊す**。`PrimaryLevelData#createTag` は、地形の作り方を今のサーバーの登録簿から書くので、スーパーフラットなどの設定が外のワールドの物に替わる。
- 1 人遊びの人の記録は、`playerdata` より `level.dat` の `Player` が優先される。両方に書かないと、次に開いたとき前の持ち物に戻る。
- 上の 2 つは、[EF9-8] のコピーでは済んでいる（地形の作り方は読んだ物をそのまま書き、記録は両方へ書く）。`level.dat` の知らない欄は、まだ残らない。
- **MOD の画面のブロックは、中身が消える**。中のワールドでは EnderFrameLib の画面のブロックを飾りとして扱うので（[EF9-7]）、そのまま保存すると、元のワールドにあった画面の設定が失われる。元へ書く前に、読んだ中身を残す形が要る。
- 得点（`/scoreboard`）は読んでいないので、元へ書くと消えうる。

**作る物**

1. `level.dat` は、開いたときの中身を土台にし、遊んで変わる欄（時刻・天気・ゲームルール・`Player` など）だけを替えて書く。知らない欄は残す。
2. 人の記録を `Player` と `playerdata` の両方へ書く。進捗と統計も、そのワールドのフォルダーへ書く。

**合格の条件**　全て、試し用のワールドかコピーで確かめる。**通るまで、元のワールドへの保存は有効にしない。**

- 開いて何もせずに閉じたワールドを普通の Minecraft で開くと、ブロック・エンティティ・持ち物・`level.dat` の欄が元と同じ（時刻のように必ず進む欄を除く）。
- 中で掘る・置く・拾う・次元を移るをした分が、普通の Minecraft で開いても残る。
- 遊んでいる途中でゲームを強制終了しても、ワールドが開ける。
- ほかで開いているワールドは、理由を出して断る。外のワールドのファイルは変わらない。

<a id="ef10-5"></a>

### EF10-5　EnderFrameLib の無い NeoForge のクライアントも、入れたサーバーに入れる

[EF13-11] で本体の登録が 2 つだけになり、残りも無くせる見込みがついたので足した（2026-12-31）。

**今**（確認）　本体が登録する物は、ページのメニューの型 `enderframelib:page` と、コマンドの引数の型 `enderframelib:id` の 2 つ。NeoForge は、サーバーと両方の登録を照らし、足りないクライアントを断る。素の Minecraft のクライアントは入れる。

**見込み**（ソースを読んだだけ。試していない）

- **引数の型**　自分の型を登録せずに、送るときだけ Minecraft の型（`minecraft:resource_location` など）として送る。`ArgumentTypeInfos.registerByClass` は型ごとの表なので、Minecraft の型の情報を結べる見込み。替わりに、打っている最中の赤い表示が、Minecraft の型の決まり（大文字と `,` を断る）になる。
- **メニューの型**　ページのコンテナを開くときに、Minecraft の「画面を開く」パケットを使わず、自分の荷で開く。メニューは型を持たない（Minecraft の持ち物の画面と同じ）。開閉のイベントと、開いている番号の扱いを、`ServerPlayer#openMenu` とそろえる。

**終わりの条件**　本体が登録する物が 0 になる（`LibraryOnlyGameTest` の一覧を空にする）。`scripts/join-check.py` の `from-neo` が、入れて切断されない組に替わる。コンテナの試験（`PageMenu`）と、Tab の候補・間違えた ID の返事が今までどおり。どちらか 1 つでも無くせなければ、効き目が無いので、理由を書いて止める。

<a id="ef11-6"></a>

### EF11-6　サンプルを良くする

**今**　[EF11-4] のサンプル 2 つ（`examples/tiny-quarry` と `examples/kubejs`）は動き、検査も通る。利用者が見て、改善の余地があると判断した（2026-12-31）。

**決めること**　どこを直すか。まだ聞いていないので、始めるときに利用者に聞き、ここに書く。

**終わりの条件**　利用者が両方のサンプルを動かし、良いと認める。`scripts/check.sh` と実機のスクリプト `example` が通る。

<a id="ef13-6"></a>

### EF13-6　文書と AI 用の手引き

使い始め、API の一覧、よくある作り方を、日本語・英語・中国語で置く。AI 用の手引き（使える HTML と CSS、決まり、例）も、1 つのファイルにまとめる。[EF13-8] のツールからも読めるようにする。例のコードは CI で組む。

<a id="ef14-1"></a>

### EF14-1　レシピと材料の候補

**今**　相手は、レシピと、材料の候補が順に替わる絵を、独自の要素で出せる。こちらには無い。

**作る物**　Java と KubeJS の API。レシピの番号から、材料・結果・時間をページに渡せる形で返す。候補が 2 つ以上ある材料（タグ）は、名前を 1 つ付けて渡すと、絵が順に替わる（[EF11-2] のアイテムと同じ引き方）。JEI があれば、押してレシピへ飛べる（[EF6-5]）。

**終わりの条件**　作業台・かまど・石切台のレシピのページが作れる。同じ画面の候補は、そろって替わる。候補が替わるときに描き直すのは、その絵の所だけ（回数で見る）。

<a id="ef14-2"></a>

### EF14-2　エンティティの向きと、ワールドの画面の傾き

**今**（確認）　ページの中のエンティティはいつも回り、向きを決められない。ワールドに浮かぶ画面（`Hologram`）は、左右の向きと、見る人の方を向く設定だけ。

**作る物**　Java と KubeJS の API。エンティティは、要素の `id` を指して、向き・静止・大きさを決める。ワールドの画面は、上下の傾き、ひねり、エンティティへの追従を足す。

**終わりの条件**　傾けた画面でも、押した所とページの座標が合う。止めたエンティティのページは、描き直しが 0 になる。

<a id="ef14-3"></a>

### EF14-3　ほかの画面の手前に出る HUD と通知

**今**（確認）　HUD は、持ち物などの画面を開くとその後ろになる。相手は手前にも出せる。

**作る物**　手前に出す指定と、数秒で消える通知。手前のページは、既定ではクリックを受けない。サーバーから送られたページが、プレイヤーの画面を塞いで操作できなくすることは無いようにする（大きさか時間の上限と、消すキー）。

<a id="ef14-4"></a>

### EF14-4　ページごとの拡大と縮小

**今**（確認）　拡大率は、全体に 1 つ（`uiZoomPercent`）。相手は、Ctrl とホイールでページごとに変え、覚えている。

**作る物**　同じ操作と、ページごとの記憶、元に戻すキー。ページの側が Ctrl とホイールを使うときは、ページを優先する。ほかの画面に置いたページ（[EF8-7]）の大きさは変えない。

<a id="ef15-1"></a>

### EF15-1　よく使う部品

**作る物**　動かせる窓、右クリックのメニュー、ツールチップ、色の選択、ファイルの選択。普通の HTML と CSS に、Java と KubeJS から動きを付ける形にする。ファイルの選択は、手元のページ（[EF10-4]）だけが使え、本人が選んだファイルしか渡さない。

**終わりの条件**　全ての部品が、キーボードだけで使え、画面の端ではみ出さず、ナレーターで読める。

<a id="ef15-2"></a>

### EF15-2　テーマを増やす

**今**（確認）　テーマは 3 つ（dark・vanilla・brass）。相手は 18 以上。

**作る物**　全てのテーマで同じ名前のクラスを決め、ページを直さずに切り替えられるようにする。全ての部品を並べて見比べるページを置く。数は、部品と名前が決まってから決める。ほかの作者の見た目をコピーするときは、使ってよい条件を先に確かめる。

**終わりの条件**　見比べるページが、全てのテーマで、読めない文字の色（明るさの差が小さい組）を含まない。

<a id="ef16-1"></a>

### EF16-1　公開を自動にし、中国語で表示する ★

**今**（確認）　公開の仕組みは、手元の Maven へ出す分だけ。表示は英語と日本語。相手は、Modrinth・CurseForge・公開の Maven にあり、文書は中国語と英語。

**作る物**　版の印を付けると公開の候補ができ、確認の後に、その同じ JAR を Modrinth・CurseForge・Maven へ出す仕組み。説明のページと変更点の文。表示の中国語（簡体字）。

**2 つの JAR の出し方**（2026-12-31 の利用者の決定）　本体と DevTools（[EF13-7]）を、同じサイトの別のページで出す。1 回の操作で、同じ版の番号の 2 つを出す。

- 本体のページに、ページを作る人のための DevTools への案内を書く。DevTools のページは `EnderFrameLib DevTools` とし、本体を必須の MOD に登録し、プレイヤーには要らないと書く。
- 1 つのページにまとめない理由: Modrinth の[追加のファイル](https://support.modrinth.com/en/articles/8793363-additional-files)は、ソースの JAR など決まった用途だけ。[決まり](https://modrinth.com/legal/rules)でも、機能の違うファイルは別のプロジェクトにすべきとされている。CurseForge の決まりには、可否が書かれていない。
- Maven では、2 つを同じ場所に置く。

**利用者が用意・決めること**　各サイトのアカウントと鍵、Maven の場所、公開の時期。**実際の公開は、毎回、利用者の確認を得てから行う。**

**終わりの条件**　公開しない練習が通る。公開した 2 つの JAR が、手元の JAR と 1 バイトも違わない。公開の Maven から引いたサンプルの MOD（[EF11-4] か、最小の物）が組める。

<a id="ef16-2"></a>

### EF16-2　配布 JAR を小さくする

**今**（確認。2026-12-31 の手元の JAR）　6,961,410 バイトで、約 5.6 MB がエンジンの本体。試験とサンプルの分は [EF13-11] で外した（約 0.35 MB）。相手の軽い版は約 1.9 MB。エンジンの中身はほぼ全てクラスで、MOD の側だけで外せる大きい資源は無い。

**見当**（2026-12-30 の夜。7,274,989 バイトの JAR で測った。どれも、まだ試作していない）

| 減らし方 | 減る量 | 失う物・確かめること |
| --- | ---: | --- |
| 内側のエンジンの JAR を、圧縮せずに入れる（二重の圧縮をやめる） | 約 1.3 MB | 起動の時間とメモリーは未計測 |
| ローカル変数の名前を外す | 約 0.6 MB | デバッガーで名前が見えない。行番号は残る |
| 使わないエンジンのクラスを外す | 多くて 0.25 MB | エンジンの側の対応が要る |

合わせて約 4.8 MB になる。行番号も外すと、さらに約 0.4 MB 減るが、不具合の報告から場所が分からなくなるので勧めない。サンプルの MOD とスクリプト（`examples/`）は、JAR に入らない。

**着手の初めに調べること**（要計測）　圧縮のし直しで減る量。MOD が使わない部分（3D・動画・Vulkan など）を、エンジンが別の JAR に分けられるか。固定した SHA-256 と合わなくなる加工（組んだ後にクラスを削るなど）はしない。

**終わりの条件**　減らせる量と失う物を表にし、するかを利用者が決める。効果が小さければ、理由を [7](#cleared) に書いてやめる。

<a id="ef17-1"></a>

### EF17-1　Fabric 1.21.1: 画面と HUD

**目的**　Fabric でも同じ MOD が動く。相手は動くが、Fabric API を別に入れる必要があり、KubeJS の連携は動かない。

**形**　ソースはコピーせず、`src/main` を共に使い、ローダーで違う所（[EF10-3]）だけを差し替える。Fabric API の要る部品は JAR に含め、別に入れなくてよい形にする（含めてよい条件と、別に入っている版との重なりは、着手の初めに確かめる）。

**終わりの条件**　クライアントだけで動く画面・HUD・日本語の入力・動画が動く。`scripts/check.sh` と CI が、Fabric も流す。

<a id="ef17-2"></a>

### EF17-2　Fabric 1.21.1: 通信とワールドの画面

サーバーから開く画面、値の同期、ワールドの画面のブロックとホログラムが動く。[EF10-1] の 4 組が、Fabric でも入れる。2 人でつなぐスクリプト（`scripts/duo-check.sh`）が通る。NeoForge のクライアントと Fabric のサーバーをつなげるかも、ここで調べて決める。

<a id="ef17-3"></a>

### EF17-3　Fabric 1.21.1: コンテナと設定

コンテナの画面（[EF11-3]）、設定の画面、JEI の連携が動く。NeoForge とできることの差が 0 か、差の表が [4](#limits) にある。

<a id="ef18-1"></a>

### EF18-1　素の Minecraft に入れるためのインストーラー

**目的**　NeoForge も Fabric も自分で入れずに、素の Minecraft の人が使える。

**形**　実行すると、Minecraft のランチャーに専用の起動構成を 1 つ足す。中では Fabric Loader を使うが、入れる人は意識しない（シェーダーの Iris と同じやり方）。クライアントだけで動く機能が対象。

**守ること**　今ある起動構成・ワールド・設定を変えない。足した物だけを消せる。Minecraft のファイルを配らない。

**終わりの条件**　まっさらな環境で入れて画面が出る。消すと、入れる前と同じになる。

<a id="ef18-2"></a>

### EF18-2　ローダーなしで動かす試作（26.x）

**目的**　ローダーを全く使わず、Minecraft を直接書き替えて動かせるか（OptiFine と同じやり方）を確かめる。

**先に確かめること**　26.1 から Minecraft の名前の難読化が無くなったとみているが、まだ確かめていない。書き替えて動かすことが、Minecraft の利用規約に触れないか。

**終わりの条件**　画面が 1 つ出て、版が変わるたびに直す量の見積もりがある。続けるかは、それを見て利用者が決める。

<a id="unchecked"></a>

## 3. 確かめていないこと

### 3.1 直したが、実機で見ていないもの

| 件 | 見ること |
| --- | --- |
| [EF1-6] | 設定画面で、日本語の変換中の検索 |
| [EF1-10] | 描けない面に貼る「表示できません」の板の見た目 |
| [EF1-13] | 文字の欄のある画面で、入力の感じが変わらないこと |
| [EF2-7] | 大きい画面の端のクリックと、離れて近づいたときに画面が出ること |
| [EF2-10] | 追跡表示と一緒に出した照準の HUD がちらつかないこと |
| [EF2-12] | 資源パックを替えると、アイテムの絵も替わること |
| [EF3-1]・[EF3-2]・[EF3-3] | シェーダーパックを入れたときの、描き直しの順番・休むページ・追跡表示の板 |
| [EF3-7] | ほかの MOD のアイテムの絵 |
| [EF3-9] | GPU の描画が使えず、CPU の塗りに落ちる環境 |
| [EF5-1] | 見るだけの画面（`isInteractive()` が false） |
| [EF5-2] | 動画の音を耳で聞くこと。低性能 PC で、描き直しの回数と細かさを下げたときの効き目 |
| [EF5-3]・[EF5-4] | 本物の YouTube、マルチプレイのサーバー、Linux と macOS |
| [EF5-6] | ナレーターの声（渡る文だけを見た） |
| [EF6-5] | 配布 JAR のクライアントでの JEI の連携（開発の起動では合） |
| [EF9-11] | Surface Pro 8 での、壊した・置いたブロックがサンプルのページに出るまでの時間（`mcworld.check=lag`。この PC では中央 23 ms） |
| [EF13-7] | 普通のランチャーに入れた DevTools で、開発者モードを入れると F12 が効くこと |

人の手での確認の手順は `docs/TEST_SPEC_MANUAL_7H7.html`。サンプル（EF9）の分は、記録の各段の「確かめていないこと」。

### 3.2 コードを読んで見つけた恐れ（再現はまだ）

着手するときは、先に落ちる試験で再現する。

| 元の件 | 起きうること |
| --- | --- |
| [EF3-13] | ワールドの画面の欄を編集している間にブロックが壊されると、次のキーか「離す」で空のページを作る（`InvisibleInputScreen` は、今も「無ければ作る」で引く） |
| [EF3-14] | 貼り付けと、論理の側からビューを作る口が、Minecraft のスレッドの答えを待つ（`ClientLogicThreads.fromGame`）。重なると 1 秒止まり、貼り付けは空になる |
| [EF2-19] | 動く画像のあるページで続けて打つと、値の順が入れ替わる。描くときに、エンジンが自分で列に仕事を入れるため。MOD の側からは塞げない（[5.1](#engine-open)） |
| [EF2-20] | 画像が届いたとき・替わったときの知らせ（`McImages`・`ClientViews` の `invalidate().images()`）は、ダウンロードのスレッドか Minecraft のスレッドから、ページの列の番を取らずにビューへ渡している。ページの処理がそのスレッドで動きうる |

<a id="limits"></a>

## 4. 分かっている制限

直す予定は無い。理由は記録の各件の「残ること」。

| 件 | 制限 |
| --- | --- |
| [EF3-10] | 手前どうしは守らない。重い HUD が 2 枚あると、開いた画面はその仕事 1 つ分を待ちうる |
| [EF4-5] | 1 つの要素に文字を足し続けるページは止めない |
| [EF5-3] | 許したサイトが別のサイトへ転送した動画と、私的なネットワークの宛先は、ログにだけ書く。失敗した外部の GIF は、許してもページを読み直すまで出ない |
| [EF5-4] | 公式の yt-dlp が YouTube の変更に追い付くまでは、取り直しても解けない |
| [EF5-5] | サーバーの描画距離より先の画面は見えない。`Surfaces.drawPage` を自分のレンダラーから呼ぶ MOD は 64 ブロックで止まる。見えているページだけで画素の上限を超えると、大きいページが消えたり戻ったりしうる |
| [EF5-6] | 読み上げるのは、フォーカスのある要素だけ。英語と日本語のほかの言語は、英語で出る |
| [EF6-1] | MOD の開発の起動では、新しく作ったファイルは、資源をビルドするまで見つからない（[EF11-1] のフォルダーでは、すぐ見つかる） |
| [EF6-3] | pub/sub の上限（1 人 64 チャンネル、全体 256）は決め打ち。[EF1-12] の合計の値と、ページ・状態の新しい上限は見積もりで、実際のサーバーでは測っていない |
| [EF7-3] | 26.2 で Vulkan を選ぶと、起動の途中で落ちることがある（NeoForge の起動中の窓のため。`config/fml.toml` の `earlyWindowControl` を `false` にすると落ちない） |
| [EF8-5] | `id` の無い欄に打った値は、`data-model` を書いてもストアに入らない |
| [EF8-6] | `client` と `client.renderer` の循環は残す |
| [EF8-7] | バンドルの中身のような絵の行は、`whole` のページに渡せない |
| [EF11-1] | フォルダーの書体は使えない。CSS の `@import` の相対の名前は、その CSS でなくページから数える。ファイルの名前は `a-z0-9_-.` と `/` だけ |
| [EF11-2] | エンチャントの光とコンパス・時計の針は、動かない 1 枚の絵になる |
| [EF12-2] | スクリプトの置いたワールドの画面とホログラムは残るが、値と `on` の受け手は、サーバーを起動し直すと無くなる（出来事 `opened`・`action` で書けば済む） |
| [EF13-1] | パネルで CSS を直せないもの: `@import` の先のファイル（エンジンが、1 度読んだ先を読み直さない）。保存できないもの: データパックのページ（開発中の MOD の `data/` も） |
| [EF13-3] | 別の PC のサーバーのデータパックのページは、名前が届かないので、一覧に出ない |
| [EF13-5] | ページの「開くまで」は、ページの入れ物（セッション）ができてからの時間。ワールドの画面が初めてサーバーに頼む分は入らない（読み直すと入る）。「計測」のタブを離れると、測った「開くまで」は消える |
| [EF13-9] | パネルで HTML を直すと、子がどれも前と対にならない要素では、スクリプトがそこへ足した物が消える。JavaScript を打てるのは、手元のファイルのページで、Rhino があるときだけ。レイヤーの図は初めの 600 要素 |
| [EF13-15] | AI の `play` の `at` で名前を書いて押せるのは、開いている画面のページだけ。HUD と、画面の一部に貼ったページは `click`、ワールドに貼ったページは `look` と `control` |
| [EF10-1] | この MOD の無い NeoForge のクライアントは、MOD 入りのサーバーに入れない（NeoForge が両方の登録を照らす。[EF10-5] で無くす見込み）。素の Minecraft のクライアントは入れる。ブロックやアイテムを足す MOD（DevTools も）がサーバーにあれば、それが見えたときに切断される |

<a id="engine"></a>

## 5. エンジンとの関係

エンジンの段の順序と進み具合は、エンジンの計画書（`../Bulix/docs/plan/ENGINE_REARCHITECTURE_PLAN.md`。以下、段の番号はその中のもの）が正で、ここにはコピーしない。頼むときは、先に MOD の計測の値を付ける。形は、Minecraft に依らないものにする。エンジンに入り、MOD が使い始めたら行を消す。

<a id="engine-open"></a>

### 5.1 頼んでいること

2 度目の要望は、エンジンの側で 2026-12-30 に採否が決まった（エンジンの計画書の §1.5）。3 度目の要望の採否は、2026-12-31 に決まった（同じ §1.5）。「次の版」は rc.13 の次の版に入れたいもので、「後の版」は時期が決まっていない。

| 頼むこと | 理由（MOD で困っていること） | 行き先 |
| --- | --- | --- |
| ビューの列を、ホストの実行器だけで動かす | 描くときに、Minecraft のスレッドが列を受け持ち、打った値の順が入れ替わりうる（[EF2-19]）。大きさを変えるときは、MOD の側で塞いだ（[EF2-20]） | M6f-16（rc.13 まで）。不具合 73 |
| パスワードの欄の文字を伏せる | `<input type="password">` に打った文字が、そのまま見える（再現。2026-12-30、実機）。配信や、後ろから見る人に漏れる。相手の MOD は伏せる | M6f-17（rc.13 まで）。不具合 72 |
| CSS の `scrollbar-color`・`line-clamp`・`background-blend-mode`・`resize`（`textarea` の大きさの変更）、`cursor` の画像 | ブラウザー向けに書いたページをコピーすると、見た目か操作が変わる。`scrollbar-color` は相手の MOD にある | `scrollbar-color` は次の版。`line-clamp` は M6g ② と一緒。残りは後の版で、別々に |
| WebP の画像と `<picture>` | 配られている画像に WebP が多く、変換しないと出ない（[EF11-1] で、本人が画像を置くようになる） | 後の版。急ぐなら、MOD が解いた画素を `ImageSource` で渡す口が今もある |
| `<video>` と `<audio>` の相対の `src` を、ページの場所から数える | フォルダーのページで `<img src="logo.png">` は出るのに、`<video src="intro.mp4">` は `pages:intro.mp4` と名前の全部を書かないと出ない（[EF11-1]） | M6f-15（rc.13 まで） |
| 当たった規則（`MatchedRule`）に、CSS のファイル名と位置を付ける。ページの CSS で捨てた宣言も、位置つきで知らせる | DevTools で直した値を元のファイルへ書くときと、書き間違いを知らせるときに、MOD が CSS を自分で読み直して場所を探す。同じ規則が 2 か所にあると決められない（[EF13-1]・[EF13-2]） | 次の版。待たずに進めてよい |
| CSS を読み直すとき、`@import` の先も読み直す（今は、1 度読んだ先を覚えていて、`<link>` の `href` を書き直しても前の本文を使う） | `@import` の先が変わると、ページごと読み直す。DevTools では、その場で直せない（[EF13-1]） | 2027-01-01 に足した分。採否はまだ |
| ファイルを選ぶ欄（`<input type="file">`） | 選ぶ窓を MOD が出しても、選んだ結果を欄へ渡す口が無い（[EF15-1]） | 次の版。それまでは、普通のボタンと MOD の窓で作る |
| `on…` の属性の中身を、出来事と一緒に渡す | 今届くのは、クリックのときの文字列だけ。手元のページの `<script>`（[EF12-3]）で、`onclick` の中のスクリプトを動かせない | 次の版。それまでは、スクリプトの中で `addEventListener` を使う |
| 3D の場面の GPU の時間を減らす | サンプルのページが、低性能 PC で重い | M9-13（rc.13 まで） |
| ページの役割・名前・状態の木を、ホストから読めるようにする | フォーカスした要素しか読み上げられない（[EF5-6]） | P5a-1（rc.13 まで） |
| CSS をブラウザーに合わせる | サンプルのページと、余白や大きさが少し違う | M7-8・M8-17〜20 |
| アラビア文字の語の中の形と、インド系文字の並べ替え | これらの言語の文が正しく出ない | P5e-1・P5e-2（rc.13 には入らない） |
| 論理が塞がる間も、新しいホイールの刻みとつまみのドラッグを進める | 重いページでは、回し始めが遅れる | 保留。MOD が全てのページに `wheel` の受け手を付けている（`SceneGestures#attach`）ので、今のままでは足しても効かない |
| CSS を 1 枚ずつ読み、中の相対の `url()` と `@import` を、その CSS の場所から数える | エンジンの側で見つけた。CSS が 2 枚以上のページでは、2 枚目からの `@import` が効かず、`}` か `*/` の閉じ忘れが次の CSS も壊す。直ると、ページと別のフォルダーに置いた CSS の `url()` は、名前を直すことになる | M7-10（rc.13 まで）。不具合 74 |
| GPU の装置を失った後の作り直し、3D の物の輪郭の光 | 開き直すまでページが出ない。サンプルで発光の輪郭が出ない | 見送り |
| `<button>` の中身を、縦の真ん中に置く | 中身より高いボタンは、字が上に付く（再現。2026-12-31、rc.12。高さ 80 px のボタンで、20 px の行の真ん中が 40 でなく 10）。`height`・`min-height`・flex と grid で伸ばした分・上下を決めた `position: absolute` の、どれでも同じ。並べたボタンの高さがそろうだけで起きる（[EF13-12] のパネルでは、伸ばさない形で避けた） | まだ頼んでいない（4 度目の要望） |
| `mousedown` を取り消したら、フォーカスを移さない | ブラウザーは移さない。エンジンは移すので、欄に打ちながら押す部品（色の選び手など）を押すと、欄が閉じる。`tabindex="-1"` と、フォーカスを返す処理で避けている（[EF13-9]） | まだ頼んでいない（4 度目の要望） |
| ページの GPU の時間を、公開の口で測れるようにする | エンジンの中には測る物があるが、`Inspector` からは始められない。DevTools が、描く前と後に自分で OpenGL の時刻の印を置いている（[EF13-5]）。困ってはいないので、急がない | まだ頼んでいない（4 度目の要望） |

<a id="engine-next"></a>

### 5.2 次の版（rc.13）を取り込むときにやること

引き渡しの文書がエンジンの M6a-21 で出るので、着手のときはそれを正とする。

**つなぎ替え**

- ホストの GPU につなぐ口を、新しい形（`HostGpu.openGl(turn)`）に替える。3 ファイル。
- ページの画素の量（`PageMemory`）を、エンジンの予算で数える形に替える。分け合う層はビューの使用量に入らなくなる。実機のスクリプト `memory` の 2 項目も、エンジンの合計を見る形に直す。
- `manualTime()` を外し、効き目を確かめる。
- つまみの試験の期待を 1 か所直す（`UiEventPipelineTest`）。つまみが矢印キーで動くようになるので、読み上げでも案内する（[EF5-6]）。

**外せるか見る避け方**　MOD の側の避け方は、取り込むまで外さない。外すと、直した不具合が戻る。

| 今の避け方 | 取り込んだ後 |
| --- | --- |
| 画像を裏のスレッドで画素にする（[EF3-16]） | `manualTime()` を外せば、ほぼ要らなくなる見込み。白黒の画像の明るさはエンジンで直った（M6f-14） |
| エンジンの GPU の予算を使わず、ページごとに閉じて量を抑える（[EF4-2]）。見えないページは閉じて作り直す（[EF4-4]） | 予算が足りなくても CPU で描かず、見えないビューは描画先も返す（M9-12） |
| 溢れたときに、全ての画像を引き直させて数える（`PageImages`。[EF4-5]） | 使い終えた画像の知らせ（M6f-15） |
| 動画を `media-cache` へ書き出してから開く（`ResourceVideos`。[EF4-3]・[EF5-7]） | ホストが渡す動画（M6f-15） |
| 読み上げる文を自分で組み立てる（[EF5-6]） | 役割・名前・状態の木（P5a-1） |
| ページを閉じるのを、動いている仕事が終わってからにする（[EF1-14]） | どのスレッドからでも閉じられる約束になった（M9-8）。MOD では確かめていない |
| ページの大きさを変えるとき、ページの列を止めて Minecraft のスレッドに番を渡す（`SessionLoop.postToGame`。[EF2-20]） | ビューの列が、ホストの実行器だけで動く（M6f-16） |
| 試験 `PageElementsTest` の、1,000 個ずつの組分け（[EF6-1]） | 1 つの親に多くの子があるページの読み込みが軽くなった見込み（M7-9） |

**Minecraft の中で効き目を確かめるもの**　小さく動くページの GPU の時間（M9-8）、滑らかなスクロールとアイテムの多いページ（M9-6）、表と長い一覧（M8-24・M9-5）、途中で足す CSS（M7-9）、ビューを作る時間（M9-12）。

**相手の MOD に負けている 2 つを測り直す**　同じページを両方で動かした値（開発機、2026-12-30）。取り込んでも負けていれば、原因を調べて件にする。

| 場面 | 相手 | こちら |
| --- | ---: | ---: |
| 軽いページを閉じて、開き直す | 31 ms | 61 ms |
| 回るゾンビ 12 体のページ | 1.1 ms | 1.6 ms |

### 5.3 エンジンの口はあり、MOD がつなげば足りるもの

| 残っていること | 使う口 | 気を付けること |
| --- | --- | --- |
| Vulkan を選ぶと、ページが出ない（今は理由だけを出す）（[EF7-3]） | `HostGpu.vulkan`。rc.13 で形が変わるので、取り込んでからつなぐ | Minecraft の Vulkan とつないだことは無い。足りるかは、試すまで決められない |
| `canvas` の文字が `sans-serif` だけで、Minecraft の書体にならない | `HostFont.rasterize` を `McHostFont` に足す | — |
| サンプルの色と光が、本物と少し違う（水中の赤と青、ごく暗い所のアイテム） | `ColorSpace.SRGB` と `setLightMap` | 今の補正（`Srgb`・`LightBasis`）と一緒に替える。片方だけだと二重に直る。`setEmissive` で足す色には、光の表が掛からない |
| サンプルの太陽・付呪・ひびを、普通の半透明で近づけている。ボートの中の水を隠す面が出ない | `setBlending`・`setDepthWrite`・`setColorWrite(false)`・`setPolygonOffset` | 色を書かない面が隠せるのは、後に描く透ける物だけ |
| サンプルで、同じ面に重ねる物を 1/1024 浮かせている（[EF9-1]） | `setPolygonOffset` | 足りるかは、サンプルではまだ確かめていない |
| サンプルの霧が球の形 | `FogShape.CYLINDER` | — |
| サンプルの縮小版と動く絵を、手で作り直している | `Texture.withMipmaps`・`Texture.update` | — |
| サンプルの GUI の絵を、先に拡大してから貼っている | `image-rendering: pixelated` | — |

<a id="mod-enough"></a>

### 5.4 MOD の避け方で足りているので、頼まないもの

| エンジンの作り | MOD の避け方 |
| --- | --- |
| 論理の側から Minecraft のスレッドの答えを待つと、描画と互いに待ち合いうる | 待たない形にする（[EF3-14]） |
| 追加の出力で描いても、`ViewFrames.drawn` が進まない | 渡したフレームを MOD が覚える（[EF4-4]） |
| HTML と CSS を保存しても、開いているページに出ない（P8a） | ファイルを見張って差し替える（[EF6-1]） |
| 動画が開けない理由を、いつも同じ番号で答える（標準どおり。理由の文は `MediaError#getMessage`） | MOD の復号の口が、知らせとログに出す（[EF5-3]） |
| ホストのレンダラーを、要素ごとに 1 つずつ呼ぶ | アイテムの絵は、描く前にまとめて作る（[EF3-7]） |
| 3D に、ホストの GPU のテクスチャを貼れない（見送り） | サンプルは、GL から読み戻して画素で渡す |

<a id="rules"></a>

## 6. 進め方

- 不具合は、先に落ちる試験を書いてから直す。同じコミットで `regression-catalog.txt` に 1 行足す。
- 作業中は `./gradlew test`、件の完了時は `bash scripts/check.sh`。描画・入力・書体・動画に触れたら実機でも確かめる。
- **Minecraft は、外の試験で言えないことを見るときだけ起動する。** 直すたびには起動せず、件の終わりに、関係するスクリプトだけをまとめて 1 回流す。どの試験をどこに足すかは [CONTRIBUTING の「試験の足し方」](../CONTRIBUTING.md#試験の足し方)（きっかけは [EF8-8]）。
- 性能の件は、時間だけでなく**回数**（論理のフレーム数・送ったパケット数・作ったビューの数）で合否を決める。回数は機械に依らず試験にできる。
- 効果が測れなかった最適化は入れない。
- 新しいパケットと操作は `UiAccess` を通す。
- 回数の制限の鍵に、クライアントが自由に決められる値を入れない（[EF1-12]）。
- 論理の側の答えが取れないときに、「空」や「無い」と区別できない値を返さない（[EF1-13]）。
- **件を足すとき**　章（EF1〜EF18）ごとの続きの番号を使い、済んだ件の番号を使い回さない。根拠を次の印で書く: **再現**（試験か実機で起こした）、**確認**（コードを読んで経路を確かめた）、**報告**（読み直していない。着手の初めに再現する）、**要計測**（効果の大きさが分からない）。
- **件は[計画](#list)の順に、1 件ずつ終わらせる。** 途中で足りないと分かった物は、その件を広げずに、新しい件にする。
- **件が済んだら**　節を `docs/archive/` へ移し、ここには[索引](#done)の番号と、残ったこと（[3](#unchecked)・[4](#limits)）だけを置く。

<a id="cleared"></a>

## 7. 調べて問題が無かったもの

同じ調査をくり返さないために残す。

- ログアウト・サーバー停止・ワールドを離れるとき・ゲーム終了の片付け（登録簿のセッションと状態。サーバーの分は `EnderFrameServerState` に集めてある）。
- `api/` から内部への依存（0 件）と、エンジンの内部への参照（0 件。規則チェックのテストがある）。
- 描画と論理の分離の形。描く側は、確定したフレームを読むだけでよい。例外（返事の要る入力と、ページを開くとき）は [EF3-11]。
- API で消した・上限で追い出したセッションの古い handle。文書を捨てるので、パッチは誰にも届かない。放置で消えたものは別（[EF2-8]）。
- `UIState` の差分の送り方。tick ごとにまとめ、全員へ同じ 1 つを送り、鍵は辞書にしている。
- HTTP の時間切れ、社内・家庭内のアドレスの遮断、外部のメディアと yt-dlp が既定で切、取得した実行ファイルの検証。
- 文字の欄に打っている間、ホットバーや持ち物のキーが反応しないこと。

<a id="done"></a>

## 8. 済んだ件の索引

EF9 までの題と状態の一覧は[記録の 3.3][記録の一覧]、日ごとの記録は[記録の 3.2][記録の一覧]。EF10 からは、[件ごとの記録][EF10 からの記録]にある。

| 章 | 済んだ件 |
| --- | --- |
| EF0 計測の土台 | [EF0-2] |
| EF1 事故を防ぐ | [EF1-1]・[EF1-2]・[EF1-3]・[EF1-4]・[EF1-5]・[EF1-6]・[EF1-7]・[EF1-8]・[EF1-9]・[EF1-10]・[EF1-11]・[EF1-12]・[EF1-13]・[EF1-14] |
| EF2 画面の寿命と同期 | [EF2-1]・[EF2-2]・[EF2-3]・[EF2-4]・[EF2-5]・[EF2-6]・[EF2-7]・[EF2-8]・[EF2-9]・[EF2-10]・[EF2-11]・[EF2-12]・[EF2-13]・[EF2-14]・[EF2-15]・[EF2-16]・[EF2-17]・[EF2-18]・[EF2-19]・[EF2-20] |
| EF3 速さ | [EF3-1]・[EF3-2]・[EF3-3]・[EF3-4]・[EF3-5]・[EF3-6]・[EF3-7]・[EF3-8]・[EF3-9]・[EF3-10]・[EF3-11]・[EF3-12]・[EF3-13]・[EF3-14]・[EF3-15]・[EF3-16] |
| EF4 軽さ | [EF4-1]・[EF4-2]・[EF4-3]・[EF4-4]・[EF4-5] |
| EF5 プレイヤーの使いやすさ | [EF5-1]・[EF5-2]・[EF5-3]・[EF5-4]・[EF5-5]・[EF5-6]・[EF5-7]・[EF5-8] |
| EF6 作る人・運営の使いやすさ | [EF6-1]・[EF6-2]・[EF6-3]・[EF6-4]・[EF6-5] |
| EF7 互換と配布 | [EF7-1]・[EF7-4]・[EF7-5] |
| EF8 構造 | [EF8-1]・[EF8-2]・[EF8-3]・[EF8-4]・[EF8-5]・[EF8-6]・[EF8-7]・[EF8-8] |
| EF9 マイクラの中で動くマイクラ（開発用のサンプル） | [EF9-1]・[EF9-2]・[EF9-3]・[EF9-4]・[EF9-5]・[EF9-6]・[EF9-7]・[EF9-8]・[EF9-10]・[EF9-11] |
| EF10 土台 | [EF10-1]・[EF10-2]・[EF10-3]・[EF10-4] |
| EF11 作りやすさ | [EF11-1]・[EF11-2]・[EF11-3]・[EF11-4]・[EF11-5] |
| EF12 スクリプト（KubeJS・スクリプト） | [EF12-1]・[EF12-2]・[EF12-3]・[EF12-4]・[EF12-5] |
| EF13 開発ツール | [EF13-7]・[EF13-10]・[EF13-11]・[EF13-2]・[EF13-4]・[EF13-8]・[EF13-13]・[EF13-14]・[EF13-12]・[EF13-16]・[EF13-5]・[EF13-3]・[EF13-1]・[EF13-9]・[EF13-15] |
| EF14 表示と部品 | [EF14-5] |

[EF0-1]: #ef0-1
[EF0-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef0-2
[EF1-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-1
[EF1-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-2
[EF1-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-3
[EF1-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-4
[EF1-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-5
[EF1-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-6
[EF1-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-7
[EF1-8]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-8
[EF1-9]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-9
[EF1-10]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-10
[EF1-11]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-11
[EF1-12]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-12
[EF1-13]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-13
[EF1-14]: archive/01_mod_improvement_plan_through_ef2-19.md#ef1-14
[EF2-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-1
[EF2-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-2
[EF2-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-3
[EF2-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-4
[EF2-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-5
[EF2-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-6
[EF2-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-7
[EF2-8]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-8
[EF2-9]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-9
[EF2-10]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-10
[EF2-11]: archive/02_mod_improvement_from_ef10.md#ef2-11
[EF2-12]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-12
[EF2-13]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-13
[EF2-14]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-14
[EF2-15]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-15
[EF2-16]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-16
[EF2-17]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-17
[EF2-18]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-18
[EF2-19]: archive/01_mod_improvement_plan_through_ef2-19.md#ef2-19
[EF2-20]: archive/02_mod_improvement_from_ef10.md#ef2-20
[EF3-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-1
[EF3-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-2
[EF3-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-3
[EF3-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-4
[EF3-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-5
[EF3-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-6
[EF3-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-7
[EF3-8]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-8
[EF3-9]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-9
[EF3-10]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-10
[EF3-11]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-11
[EF3-12]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-12
[EF3-13]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-13
[EF3-14]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-14
[EF3-15]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-15
[EF3-16]: archive/01_mod_improvement_plan_through_ef2-19.md#ef3-16
[EF4-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef4-1
[EF4-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef4-2
[EF4-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef4-3
[EF4-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef4-4
[EF4-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef4-5
[EF5-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-1
[EF5-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-2
[EF5-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-3
[EF5-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-4
[EF5-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-5
[EF5-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-6
[EF5-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef5-7
[EF5-8]: archive/02_mod_improvement_from_ef10.md#ef5-8
[EF6-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef6-1
[EF6-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef6-2
[EF6-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef6-3
[EF6-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef6-4
[EF6-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef6-5
[EF7-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef7-1
[EF7-2]: #ef7-2
[EF7-3]: #ef7-3
[EF7-4]: archive/02_mod_improvement_from_ef10.md#ef7-4
[EF7-5]: archive/02_mod_improvement_from_ef10.md#ef7-5
[EF8-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-1
[EF8-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-2
[EF8-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-3
[EF8-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-4
[EF8-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-5
[EF8-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-6
[EF8-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef8-7
[EF8-8]: archive/02_mod_improvement_from_ef10.md#ef8-8
[EF9-1]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-1
[EF9-2]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-2
[EF9-3]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-3
[EF9-4]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-4
[EF9-5]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-5
[EF9-6]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-6
[EF9-7]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-7
[EF9-8]: archive/01_mod_improvement_plan_through_ef2-19.md#ef9-8
[EF9-9]: #ef9-9
[EF9-10]: archive/02_mod_improvement_from_ef10.md#ef9-10
[EF9-11]: archive/02_mod_improvement_from_ef10.md#ef9-11
[EF10-1]: archive/02_mod_improvement_from_ef10.md#ef10-1
[EF10-2]: archive/02_mod_improvement_from_ef10.md#ef10-2
[EF10-3]: archive/02_mod_improvement_from_ef10.md#ef10-3
[EF10-4]: archive/02_mod_improvement_from_ef10.md#ef10-4
[EF10-5]: #ef10-5
[EF11-1]: archive/02_mod_improvement_from_ef10.md#ef11-1
[EF11-2]: archive/02_mod_improvement_from_ef10.md#ef11-2
[EF11-3]: archive/02_mod_improvement_from_ef10.md#ef11-3
[EF11-4]: archive/02_mod_improvement_from_ef10.md#ef11-4
[EF11-5]: archive/02_mod_improvement_from_ef10.md#ef11-5
[EF11-6]: #ef11-6
[EF12-1]: archive/02_mod_improvement_from_ef10.md#ef12-1
[EF12-2]: archive/02_mod_improvement_from_ef10.md#ef12-2
[EF12-3]: archive/02_mod_improvement_from_ef10.md#ef12-3
[EF12-4]: archive/02_mod_improvement_from_ef10.md#ef12-4
[EF12-5]: archive/02_mod_improvement_from_ef10.md#ef12-5
[EF13-1]: archive/02_mod_improvement_from_ef10.md#ef13-1
[EF13-2]: archive/02_mod_improvement_from_ef10.md#ef13-2
[EF13-3]: archive/02_mod_improvement_from_ef10.md#ef13-3
[EF13-4]: archive/02_mod_improvement_from_ef10.md#ef13-4
[EF13-5]: archive/02_mod_improvement_from_ef10.md#ef13-5
[EF13-6]: #ef13-6
[EF13-7]: archive/02_mod_improvement_from_ef10.md#ef13-7
[EF13-8]: archive/02_mod_improvement_from_ef10.md#ef13-8
[EF13-9]: archive/02_mod_improvement_from_ef10.md#ef13-9
[EF13-10]: archive/02_mod_improvement_from_ef10.md#ef13-10
[EF13-11]: archive/02_mod_improvement_from_ef10.md#ef13-11
[EF13-12]: archive/02_mod_improvement_from_ef10.md#ef13-12
[EF13-13]: archive/02_mod_improvement_from_ef10.md#ef13-13
[EF13-14]: archive/02_mod_improvement_from_ef10.md#ef13-14
[EF13-15]: archive/02_mod_improvement_from_ef10.md#ef13-15
[EF13-16]: archive/02_mod_improvement_from_ef10.md#ef13-16
[EF14-1]: #ef14-1
[EF14-2]: #ef14-2
[EF14-3]: #ef14-3
[EF14-4]: #ef14-4
[EF14-5]: archive/02_mod_improvement_from_ef10.md#ef14-5
[EF15-1]: #ef15-1
[EF15-2]: #ef15-2
[EF16-1]: #ef16-1
[EF16-2]: #ef16-2
[EF17-1]: #ef17-1
[EF17-2]: #ef17-2
[EF17-3]: #ef17-3
[EF18-1]: #ef18-1
[EF18-2]: #ef18-2
[記録]: archive/01_mod_improvement_plan_through_ef2-19.md
[EF10 からの記録]: archive/02_mod_improvement_from_ef10.md
[記録の一覧]: archive/01_mod_improvement_plan_through_ef2-19.md#list
[EF0-1 記録]: archive/01_mod_improvement_plan_through_ef2-19.md#ef0-1
[測り方の記録]: archive/01_mod_improvement_plan_through_ef2-19.md#ef0-1-method
[EF7-2 記録]: archive/01_mod_improvement_plan_through_ef2-19.md#ef7-2
[EF7-3 記録]: archive/01_mod_improvement_plan_through_ef2-19.md#ef7-3
[速さの表]: archive/01_mod_improvement_plan_through_ef2-19.md#ef7-3-speed
