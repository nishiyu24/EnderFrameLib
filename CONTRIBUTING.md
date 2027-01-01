# EnderFrameLib への貢献

## 開発環境

- JDK 21（`java.toolchain` で固定。無ければ Gradle が取得する）。Minecraft 1.21.1 / NeoForge 21.1.248 / ModDevGradle 2.0.152
- 描画のエンジン [Bulix](https://github.com/bulixengine/bulix) は、公開した成果物 `bulix-{core,gl,lwjgl}` を版（`gradle.properties` の
  `bulix_version`）だけで引き、配布 JAR には jarJar で JAR ごと内包する。エンジンのソースは参照しない（`ModHealthRatchetTest` が番をする）

```bash
# 検査（CI と同じ。engine.lock.tsv で固定したエンジンを取り、SHA-256 を照合してから、組み立て・試験・両方の GameTest サーバー。
# 組んだ配布 JAR を最も新しい NeoForge でも動かし、ほかの版の Minecraft でも組んで GameTest を回す。KubeJS のある版では、サンプルのスクリプトも回す）
bash scripts/check.sh
bash scripts/check.sh --mc 26.1.2                         # 1 つの版だけ（1.21.1 も。CI は版ごとのジョブに分ける）
BULIX_SOURCE=<ディレクトリか URL> bash scripts/check.sh   # エンジンの取得先を替える（照合は同じ）

# 公開前のエンジンで同じ検査（照合しない。Bulix のチェックアウトで ./gradlew publishMavenJavaPublicationToLocalRepoRepository の後）
bash scripts/check.sh --engine ../bulix/build/repo 2.0.0

# 手元の反復。先に 1 度だけ（clean の後も）、固定したエンジンを取って照合する
bash scripts/engine-repo.sh build/engine-repo
./gradlew test                     # Minecraft を起動しないヘッドレスのテスト。配布 JAR の検査 ModJarPackagingTest を含む
./gradlew devtoolsTest             # DevTools（ページを作る人のツールの MOD。src/devtools）を入れた画面のテスト
./gradlew runGameTestServer        # サーバー側ライフサイクルのゲームテスト（ソース）
./gradlew runPackagedGameTestServer   # 同じゲームテストを配布 JAR（jarJar）を mods/ から読んで
./gradlew runGameTestServer -PefKubejs   # KubeJS と一緒に、サンプルのスクリプト（src/devTest/kubejs と examples/kubejs）の GameTest だけを
./gradlew runMcworldClient -PefKubejs -PefDir=kubejsTry # KubeJS 版のサンプル（examples/kubejs）を手で遊ぶ。ワールドは build/kubejsTry。起動のたびにスクリプトをコピーし直す
./gradlew publish && (cd examples/tiny-quarry && ./gradlew build runGameTestServer)   # コピーして使うサンプルの MOD を、発行した MOD の JAR だけで組んで動かす
./gradlew runPackagedGameTestServer -PefMods=<フォルダー>   # ほかの MOD の JAR を配布 JAR と一緒に mods/ へ置いて（runPackagedClient も）
./gradlew runClient                # 開発クライアント（IDE では「Client」）
./gradlew runPackagedClient        # 配布 JAR だけを mods/ から読むクライアント。-PefDevtools を付けると DevTools の JAR も（runPackagedGameTestServer も）、-PefGametest なら試験の MOD（src/gametest。/efl_dev と試験のページ）も
./gradlew -PefNeo=21.1.269 runPackagedClient   # 組んである配布 JAR を、別の版の NeoForge で（runPackagedGameTestServer も。先に ./gradlew assemble）
./gradlew runProfileClient -PefQuickPlay=<ワールド名> -PefProfile=3   # 計測用。30 秒ごとに FPS と段ごとの表をログへ出す
                                   # （-PefProfile=N は N 回目の表でゲームを閉じる、-PefJvm=k=v,k=v は描画のスイッチ）
./gradlew build                    # エンジンの 3 JAR を内包した MOD の JAR と、DevTools の JAR（build/libs）
python -I scripts/join-check.py    # EnderFrameLib の無い相手とつながるか（素の Minecraft、MOD の無い NeoForge、版の違う相手。--mc 26.1.2 でほかの版、--kubejs でクライアントのスクリプトのページも）
bash scripts/manual-check.sh       # 実機の確認用のワールドとパックを置く（手順は docs/TEST_SPEC_MANUAL_7H7.html）
powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1   # 時間を測る（低性能 PC での判断と、エンジンの版か描画そのものを変えたときだけ。場面・合格の線・手順は docs/MOD_IMPROVEMENT_PLAN.md の EF0-1。-Mc 26.1.2 でほかの版）
```

`run/`・`.idea/`・`build/`・`src/generated/` は追跡しない。生成物やワールドデータをコミットに混ぜない。

### ほかの版の Minecraft で組む（試作）

`-Pmc=<版>` を付けると、同じソースからその版の JAR を作る。付けなければ 1.21.1。作る物は `build/mc-<版>` に分かれ、版を替えても組み直しにならない。

```bash
./gradlew jar -Pmc=26.1.2                                    # 26.2 も同じ
./gradlew jar -Pmc=26.3 -Pbulix.repo=../bulix/build/repo -Pbulix_version=2.0.0   # 26.3 は、公開前のエンジンが要る
./gradlew runMcworldClient -Pmc=26.1.2 -PefJvm=compat.check=input+container # 実機のスクリプト。-Pmc を外せば 1.21.1 で同じスクリプトが流れる（画像は build/mc-<版>/mcworldRun/compat）
./gradlew runMcworldClient -Pmc=26.1.2 -PefJvm=compat.check=keys # ページの欄を選んで待つ。日本語の入力などを、本物のキーボードで打って確かめる
bash scripts/duo-check.sh 26.1.2                             # 専用サーバーに 2 人でつなぎ、同じページ・HUD・ホログラム・権限を確かめる
```

`src/main` は 1.21.1 の名前で書く。ほかの版で名前だけが違う所は改名の表 `src/mc/<層>.renames` に、作りが違う所は差し替えのソース
`src/mc/<層>/java` に書く。`src/gametest` の試験は、どの版でも流れる（26 には `@GameTest` が無いので、`McGameTests` が登録する）。
Mixin を足したら、26 の一覧（`src/mc/26/resources/enderframelib.mixins.json`）にも足す（`OtherMinecraftVersionsTest`）。
26 だけの試験は `src/mc/26/gametest` に、`@McGameTest` を付けて書く。実機のスクリプト（`src/devTest` の `devtest/compat`）も、どの版でも
同じものを流す。版で操作が違う所だけを `compat/mc` の部品に分け、`src/mc/<層>/devTest/java` の同じ名前の部品で差し替える
（`OtherMinecraftVersionsTest`）。入力とワールドの部品（`OsInput`・`Worlds`）は、AI のツールも使うので、DevTools の `devtools/game` にある。スクリプトの名前と中身は `CompatCheck` の頭にある。`overlap` は `-PefJei` を付けると、JEI の一覧の上も見る。ほかの MOD が要るのは `jei`（`-PefJei`）・`kubejs` と `script`（`-PefKubejs`。`script` は、付けずに流すと、Rhino が無いときの振る舞いを確かめる）と、
`viewer`（JEI は `-PefJei`、EMI・REI は JAR を起動の場所の `mods/` へ置く。[確認表](docs/MOD_COMPATIBILITY.md)）。Minecraft は 1 つずつ起動し、並べて流さない（`duo-check.sh` だけは、1 回でサーバーと 2 人分を起こす）。ほかの版の起動は `build/mc-<版>` の中だけを使い、
`run/` には触らない（26 で開いたワールドは、1.21.1 に戻せない）。まだ動かない機能は
[計画書の EF7-3](docs/MOD_IMPROVEMENT_PLAN.md#ef7-3)。

### 新しい NeoForge を確かめる

配布 JAR は `gradle.properties` の `neo_version` で組み、それより新しい 21.1.x でも同じ JAR が動く。新しい版が出たら、`neo_newest_version` と
[Getting started](docs/getting-started.html) の版を上げ、`bash scripts/check.sh` を通す。`neo_version` は、新しい NeoForge の機能が要るときだけ上げる
（それより古い版では起動しなくなる）。

### エンジンの版を上げる

1. `gradle.properties` の `bulix_version` と、`engine.lock.tsv` の版・コミット・9 行（JAR・POM・GMM の大きさと SHA-256）を、新しい版の `manifest.tsv` の値に書き換える。
2. `bash scripts/check.sh` を通し、影響する画面を実機で確かめる。

## 規約

識別子と公開 API の Javadoc は英語、内部のコメントとコミットメッセージは日本語。コードの書き方・ファイルの分け方・コミットの形は
[Bulix の CONTRIBUTING](https://github.com/bulixengine/bulix/blob/dev/CONTRIBUTING.md) に合わせる。上限の表（行数・static・内部参照）は下げる方向にだけ動かす。

- **エンジンの公開 API だけを使う。** 内部の型（`core.*`・`common.*`）を新しく使うと `src/test/resources/mod-internal-imports.txt` の規則チェックが落ちる。
- **ほかの MOD が使う型は `api/` に置く。** `api/` は実装の型を出さない。実装へは interface（`EnderFrameAPI`・`ClientSupport`）で届く。
  公開の型には `@ApiStatus.AvailableSince` を、`api/` の外のパッケージには `package-info.java` に `@ApiStatus.Internal` を付ける。
  公開の `protected` の欄と、書き換えられる static の欄は作らない（`ApiBoundaryTest`）。公開の型を足したら
  `ThirdPartyModCompileTest` のサンプルの MOD にも使い方を足す。
- **ローダー（NeoForge）の型は `loader/` の中だけで使う。** 外では、`loader/` の口を使う: 登録は `Registration`・`ClientRegistration`、
  イベントは `ServerEvents`・`ClientEvents`、通信は `Channels`、設定のファイルは `SettingsFile`、問い合わせは `Loader`、描画で要る物は `Drawing`。
  無い口は、要る分だけを Minecraft の型で足す（イベントの型をそのまま渡さない）。NeoForge が Minecraft の型に足したメソッドも同じ扱い
  （`LoaderBoundaryTest`。Minecraft の元のコードを書き換えただけの所は、この規則チェックでは見えない）。
- **イベントの受け手は起動の型から登録する。** クライアントは `client/boot/EnderFrameClientInit`、共通は `EnderFrameLib` から 1 度呼び、
  `ServerEvents`・`ClientEvents` を渡す。型の初期化（`static { }`）で登録すると、最初に触った所で時期が決まり、失敗しても気付かない
  （`ModHealthRatchetTest`）。
- **ほかの MOD の関数と、上書きされたメソッドは、例外を投げるものとして呼ぶ。** サーバーの tick とクライアントの描画から呼ぶ所で 1 つ抜けると、ゲームが落ちる
  （EF1-17・EF1-18）。`RuntimeException | LinkageError` をその場で受け止め、条件なら偽（`ModCode.holds`）、ブロックやエンティティならそれだけを飛ばす
  （`ModCode.failed`）。記録は型と所ごとに 1 度だけで、文に「失敗した物」と「代わりにどうしたか」を書く。1 つのページの失敗は `PageProblems` にも載せる。
  だれが使ってよいかを決めるコードが失敗したら、使わせない方に倒す。
- **ビューは `ClientViews.create` で作り、描けないことがあるものとして使う。** OpenGL の入れ物を作れない PC では、例外の代わりに、動かすだけのビューが返る
  （EF1-19）。描く所を足すときは、`ClientViews.cannotDraw` を見て、`SurfaceRenderer` を通すか、何も描かない。
- **テストのパッケージは本体に合わせる。** `src/test/java` に本体の無いパッケージを作らない（`ArchitectureTest`）。作業ディレクトリは
  リポジトリ直下で、パスは `src/...` と書く。試験の補助は MOD の中に持つ。
- Minecraft の型にも MOD の登録にも触れないテストは、エンジンの側に置く。
- サーバー側のライフサイクル（ログアウト・ディメンション移動・サーバー停止で
  static マップが空に戻るか）は `gametest/WebScreenGameTest` が
  `./gradlew runGameTestServer`（配布 JAR では `runPackagedGameTestServer`）で検証する。
  サーバー側に状態を持つマップを追加したら、`EnderFrameServerState.isEmpty()`
  と `describeState()` にも足すこと。破棄の経路は
  `EnderFrameServerState` の 1 箇所に集める（Headless State の `UIStateManager` もここから
  tick の flush・閲覧者の除去・全消去を呼ばれる）。
- **Minecraft の外で確かめられることは、単体試験で確かめる。** どこに書くかと、足すときの決まりは[試験の足し方](#試験の足し方)。
- **ワールドに残す形を替えるときは、番号を上げ、前の形も読む。** 画面のブロックは `ScreenPart`（`ScreenFormat`）、コマンドで出した物は `SavedDisplays`
  （`Format`）。場所は、コピーしても正しいように、ブロックからの差で保存する。向きは、回しても正しいように、ブロックの状態だけに持つ。読んだ値は、コピーや細工した物かもしれないので、ほかのブロックに触る前に、
  相手も同じ画面だと言っているかを確かめる（`EnderScreenBlockEntity#settle`・`#parts`）。
- **速さは、まず回数で確かめる。** 時間は機械とほかの仕事で揺れるので、普段の試験では合否を付けない。何枚・何回・何バイトの仕事をするかは、入力と
  時刻だけを受け取る計算に分けて、フレームの並びを単体試験で進める（サンプルは `Repaint` と `RepaintSequenceTest`）。GL や Minecraft に触る
  コードは、決まったとおりに描くだけにする。
- サーバーがページと値を送る量は `HeadlessStateBandwidthAndMemoryTest` が上限を見張る（比べる相手の、以前の方式の実測値も
  この試験の定数にある）。

## 試験の足し方

直すたびに Minecraft を起動しなくて済むように、確かめる所を先に決める。上から見て、初めに当てはまる所に書く。

| 確かめること | 書く所 | 元にする試験 |
| --- | --- | --- |
| 計算・文字列・ファイルの中身・仕事の回数 | `src/test` | `RepaintSequenceTest` |
| ページの値・入力・フォーカス・画面の開け閉め | `src/test`（本物のセッションとページを `SessionTesting` で進める） | `BothScreensTest` |
| サーバーとクライアントの往復・見終わった後の後始末 | `src/test`（`FromServer`・`SentPackets` でつなぐ） | `ViewersLeaveTest` |
| スレッドの順番・追い越し | `src/test`（2 つの列を手で進める） | `TypedOrderTest`・`SessionLoopTest` |
| DevTools のパネルの操作・ツールのボタン・保存 | `src/devtoolsTest`（`PanelFixture` を継ぐ） | `DevPanelTest`・`PanelActionsTest`・`PanelSaveTest` |
| ブロックとアイテム・サーバーの起動から停止まで | `src/gametest`（GameTest） | `WebScreenGameTest` |
| 描いた絵の色と場所・本物のキーとマウス・本物の接続とワールドの開き直し・ほかの MOD・速さ | 実機のスクリプト（`CompatCheck`） | `EditCheck` |

- **足した試験は、落ちるのを 1 度見てから残す。** 不具合なら直す前のコードで、ほかは、わざと壊したコードで落とす。壊しても通る試験は、何も見ていない。
- **実機のスクリプトに足すのは、ほかの所で言えないものだけ。** なぜゲームの中でしか分からないかを、スクリプトの説明に書く。同じことを 2 か所で見ない。
- **スクリプトの項目を単体試験へ移すとき**は、単体試験を書く → わざと壊したコードで落ちるのを見る → スクリプトの項目を消す、の順にする。外で測れないと分かったものは、
  移さずに残し、理由を記録に書く。
- **スクリプトで見つけた不具合も、外で起こせるなら、単体試験で再現してから直す。**
- **Minecraft を起動するのは、件の終わりに 1 回。** 関係するスクリプトだけを `+` でつないで、まとめて流す。直している間は単体試験だけで進める。
  `bash scripts/check.sh` も、件の終わりに 1 回でよい。
- **待つ時間に頼らない。** 時刻は引数で渡して進め、`sleep` で間に合わせない。たまに落ちる試験は、待ちを伸ばさずに原因を直す。
- パネルにボタンを足したら、押す試験も足す（無ければ `DevPanelTest#everyButtonIsPressedByATest` か `PanelActionsTest#everyButtonDoesSomething` が落ちる）。

## 手引き

`docs/` の手引きのうち、使い始め・よくある作り方・API の一覧は、英語（`x.html`）・日本語（`x.ja.html`）・中国語（`x.zh.html`）の 3 つを一緒に直す。ずれは試験が見つける。

- **公開の口（`api/`）を足す・変える・消すときは、`docs/api.html` と 2 つの訳も直す**（`ApiListTest`）。外から使わない口には `@ApiStatus.Internal` を付ける。
- **例のコードは、そのままコピーして動く形で書く。** Java の例は `GuideCodeTest` が全て組み、使う側が踏みやすい所（起動し直した後のボタン、MOD の無い人、チャンネルの判定、版の範囲）は `GuideRunsTest` が例を動かして見る。よくある作り方と AI 用の手引きのページは `GuidePagesTest` が開いて使う。大きさは、例の Java が決めるものと同じにする。
- **AI 用の手引き（`docs/ai-guide.md`）は、英語の 1 ファイル。** ビルドのときに DevTools の JAR に入り、AI のツール `guide` が返す。使えない CSS の一覧はエンジンの版で変わるので、`AiGuideTest` が固定したエンジンと比べる。
  節（`## `）を足す・名前を変えるときは、`mcp/tools.json` の `guide` も直す。
- 新しい HTML のページは `scripts/docs-site/site.json` にも足す（無いとサイトの生成が止まる）。

## セキュリティ

このライブラリはクライアントから文字列を受け取ってサーバー側で解釈する。
次の経路を触るときは特に注意する。

- **クライアント指定のパス・ID を、そのままファイルやリソースの参照に使わない。**
  NBT パスは `NbtPathFilter`、UI の ID と動作の名前は
  `UiIds` で検証している。検証を迂回する経路を作らない。
- **だれに見せ、だれの操作を受けるかは `UiAccess` の 1 か所で決める。** 新しいパケットやコマンドを足すときは必ずここを通す:
  クライアントの要求は `mayRequest`、操作は `mayAct`、サーバーが決めて見せるときは `mayShow`（`UiRequests`・`UiOpener` が呼ぶ）。
  本人専用の UI の持ち主と、提供元の `UiProvider.allowsPlayer` もこの中で聞くので、入口ごとに聞かない。ID を受け持つ提供元が
  複数あれば全員の許可が要り、例外は断ったとみなす。
- **ID は秘密ではない。** ID を知っているだけの人に、ページも操作も渡さない（EF1-15）。渡すのは、サーバーが見せた人、映しているワールドの画面の
  近くの人、作り手が `UIState.setPublic` で公開と書いたページだけ。登録簿に無いページは、戻してから `UiAccess` にもう一度聞く。クライアントが ID
  だけで見つける物（アイテムなど）を足すときは、そのページを公開にするかを決める。
- **ブロックの ID（`block:<ディメンション>/x,y,z`）は `Ui.Template.blockInstanceId` でだけ作る。** 同じディメンションの近くの
  プレイヤーにだけ許す。ワールドの画面に映っているほかのページは `PlacedScreens` が場所を覚え、距離は `ScreenReach` で測る。サーバーが
  見せた人は離れていても使える。
- **アイテムのデータから、どのページを映すかを決めさせない。** クリエイティブの人は、好きなデータのアイテムを作れる。画面のブロックがアイテムの
  データ（`block_entity_data`）を受け入れるのは、クリエイティブの OP が置いたときだけ（`EnderScreenBlockEntity#onlyOpCanSetNbt`。26.x はブロックエンティティの
  種類に聞くので `ScreenDataMixin`。EF1-16）。
- **クライアントも、アイテムのデータを信用しない。** 頭に着けたアイテムと描くアイテムは毎フレーム読むので、例外を 1 つ通すとゲームが落ち、着けている
  間は入り直しても落ちる（EF1-17）。読むのは `SessionId` だけ（`ItemSessions`）。
- **サーバーへ送る前に、書ける長さかを確かめる**（`RequestUiC2SPacket#fits`・`UiActionC2SPacket#fits`。見るのは `ServerLink#send`）。書けないものを書くと、
  例外で接続が切れる。
- **テンプレートの状態は、サーバーが見せた閲覧者だけのもの。** ID を言い当てても、見ることも操作もできない。操作（`UiActionC2SPacket`）は、
  ページに書いてある動作か `onAction` に登録した動作だけを受け、値はクライアントが決めるので、受け手で信用しない。
- **サーバーはページを文書として持たない**（`ArchitectureTest#theServerHoldsNoDocument`）。ページは文字列のまま扱い、動作の一覧は `PageText` が
  1 度読んで捨てる。プレイヤーが書いた文字を HTML へ混ぜず、値として渡す（`{{鍵}}` は値の字句になる）。
- **パケットの受け手は、サーバーは `ServerPayloadHandler`、クライアントは `ClientReceiver` の 1 か所。** 中身は型のある欄にし、
  `CompoundTag` は値を運ぶときだけ使う（`PacketWireTest#packetsHaveTypedFields`）。
- **送る口は、サーバーは `ServerPacketSender`、クライアントは `ServerLink` の 1 か所。** 通信はどれも「相手に無くてもよい」形で登録し
  （`OptionalNetworkTest`）、相手に受ける口があるものだけを送る。口の無い相手に直に送ると、例外になって切断される。
- **レート制限は `PlayerRateLimiter` を通す。** 1 秒ぶんまで続けて受け、長い時間の平均を抑える。数える ID にクライアントが選べる値（要素の ID、
  登録簿に無いセッションの ID など）を渡さない。種類ごとに 1 人の合計の上限（`Limit#total`）も置く。落とすと直らない「最後の 1 つ」は、`submit` で
  待たせて渡す。
- **パケットの NBT は `WireTags` で読み書きする。** `FriendlyByteBuf` の `readNbt` / `writeNbt` は、65,535 バイトを超える文字列・2 MiB の勘定・
  512 段で例外になり、受け手が切断される。上限は `WireLimit`。大きさが決まらないものは、送る前に `WireTags.measure` で確かめる。新しいパケットは
  `PacketWireTest` でバイト列に通す（シングルプレイは直列化を通らないので気づけない）。
- **サーバーのファイルを人に渡すのは `ServedImages` だけ。** 渡すのは画像の名前のファイルに限り、サーバーが送ったページを今見ている人にだけ渡す
  （`UiAccess.mayHaveImages`）。名前はクライアントが決めるので、`PageFolder` と `enderframe_ui/` の外は読まない。渡す量は `PartTurns`、頼む量は
  `DownloadPace` が抑える。
- **PubSub のチャンネルは ACL を通る。** `EnderFrameAPI.addSubscriptionCheck`
  で登録された検査はすべて通過しなければならない。登録の期間は `RegistrationScope`（既定の `GAME` はサーバーの停止でも残る。
  サーバーごとに動くコードからは `SERVER`）。
- **外部のメディアを許す操作は、設定の画面だけに置く。** サーバーは、押すとコマンドが走る文をチャットに出せるので、許すコマンドを作らない
  （`/ef settings` は画面を開くだけ）。ページやサーバーが決めた文字を知らせに出すときは、使える文字と長さを絞り、回数を抑える（`PageNotices`）。
- 外部プロセスの起動（`yt-dlp` の実行）と、公式 GitHub リリースからの自動配置
  （`SHA2-256SUMS` による SHA-256 検証）は MOD の `client.media` の `YtDlpProvisioner` / `YtDlpResolver` の 1 箇所だけ。
  自己更新（`-U`）はしない。許してあれば、ゲームの起動（エンジンの準備の後。1 日に 1 度まで）と、動画を解けなかったとき（1 時間に 1 度まで）に公式の
  一覧を見て、EnderFrameLib が置いたファイル（隣の `.placed` の控えと中身が合うもの）を新しいリリースに取り直す。利用者が置いたファイルは触らず、
  解けないときに古ければ知らせる（`YtDlpProvisioner#refresh`）。増やす場合は `NOTICE` の第三者表記も更新する。

## ライセンス

`MIT`。貢献はこのライセンスで配布されることに同意したものとして扱う。内包するエンジンは `Apache-2.0`（[NOTICE](NOTICE)）。
