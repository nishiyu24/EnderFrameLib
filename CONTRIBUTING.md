# EnderFrameLib への貢献

## 開発環境

- JDK 21（`java.toolchain` で固定。無ければ Gradle が取得する）。Minecraft 1.21.1 / NeoForge 21.1.248 / ModDevGradle 2.0.148
- 描画のエンジン [Bulix](https://github.com/bulixengine/bulix) は、公開した成果物 `bulix-{core,gl,lwjgl}` を版（`gradle.properties` の
  `bulix_version`）だけで引き、配布 JAR には jarJar で JAR ごと内包する。エンジンのソースは参照しない（`ModHealthRatchetTest` が番をする）

```bash
# 検査（CI と同じ。engine.lock.tsv で固定したエンジンを取り、SHA-256 を照合してから、組み立て・試験・両方の GameTest サーバー）
bash scripts/check.sh
BULIX_SOURCE=<ディレクトリか URL> bash scripts/check.sh   # エンジンの取得先を替える（照合は同じ）

# 公開前のエンジンで同じ検査（照合しない。Bulix のチェックアウトで ./gradlew publishMavenJavaPublicationToLocalRepoRepository の後）
bash scripts/check.sh --engine ../bulix/build/repo 2.0.0

# 手元の反復。先に 1 度だけ（clean の後も）、固定したエンジンを取って照合する
bash scripts/engine-repo.sh build/engine-repo
./gradlew test                     # Minecraft を起動しないヘッドレスのテスト。配布 JAR の検査 ModJarPackagingTest を含む
./gradlew runGameTestServer        # サーバー側ライフサイクルのゲームテスト（ソース）
./gradlew runPackagedGameTestServer   # 同じゲームテストを配布 JAR（jarJar）を mods/ から読んで
./gradlew runClient                # 開発クライアント（IDE では「Client」）
./gradlew runPackagedClient        # 配布 JAR だけを mods/ から読むクライアント
./gradlew runProfileClient -PefQuickPlay=<ワールド名> -PefProfile=3   # 計測用。30 秒ごとに FPS と段ごとの表をログへ出す
                                   # （-PefProfile=N は N 回目の表でゲームを閉じる、-PefJvm=k=v,k=v は描画のスイッチ）
./gradlew build                    # エンジンの 3 JAR を内包した MOD の JAR（build/libs）
bash scripts/manual-check.sh       # 実機の確認用の世界とパックを置く（手順は docs/TEST_SPEC_MANUAL_7H7.html）
```

`run/`・`.idea/`・`build/`・`src/generated/` は追跡しない。生成物やワールドデータをコミットに混ぜない。

### エンジンの版を上げる

1. `gradle.properties` の `bulix_version` と、`engine.lock.tsv` の版・コミット・9 行（JAR・POM・GMM の大きさと SHA-256）を、新しい版の `manifest.tsv` の値に書き換える。
2. `bash scripts/check.sh` を通し、影響する画面を実機で確かめる。

## 規約

識別子と公開 API の Javadoc は英語、内部のコメントとコミットメッセージは日本語。コードの書き方・ファイルの分け方・コミットの形は
[Bulix の CONTRIBUTING](https://github.com/bulixengine/bulix/blob/dev/CONTRIBUTING.md) に合わせる。上限の表（行数・static・内部参照）は下げる方向にだけ動かす。

- **エンジンの公開 API だけを使う。** 内部の型（`core.*`・`common.*`）を新しく使うと `src/test/resources/mod-internal-imports.txt` の番人が落ちる。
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
- サーバー側の基準値（互換モードのパケット量）は `src/test/resources/benchmark/server_baseline.txt` にあり、
  `PacketBandwidthTest` が完全一致で、`HeadlessStateBandwidthAndMemoryTest` が
  Headless State との削減率で使う。実測と経緯は [エンジンの BENCHMARK](https://github.com/bulixengine/bulix/blob/dev/docs/BENCHMARK.html)。

## セキュリティ

このライブラリはクライアントから文字列を受け取ってサーバー側で解釈する。
次の経路を触るときは特に注意する。

- **クライアント指定のパス・ID を、そのままファイルやリソースの参照に使わない。**
  NBT パスは `NbtPathFilter`、セッション ID とアクション名は
  `WebSessionManager` の正規表現で検証している。検証を迂回する経路を作らない。
- **セッションのアクセス制御は `WebSessionManager.canAccess` に集約されている。**
  新しいパケットやコマンドを足すときは必ずここを通す。ブロックの ID（`block:<ディメンション>/x,y,z`）は
  `Ui.Template.blockInstanceId` でだけ作り、同じディメンションの近くのプレイヤーにだけ許す。ワールドの画面に映っている
  ほかのセッションは `PlacedScreens` が場所を覚え、距離は `ScreenReach` で測る。クライアントの同期の要求は `handleSyncRequest` で受ける
  （`forceSyncToPlayer` はサーバーが見せると決めたときだけ。見せた人は離れていても使えるようになる。断ったときも false なので、
  画面や HUD を開かせない）。提供元の `allowsPlayer` もこの中の `canBeShown` で聞くので、入口ごとに聞かない。ID を受け持つ提供元が
  複数あれば全員の許可が要り、例外は断ったとみなす。
- **Headless State のアクションは閲覧者だけが起こせる。** `UiActionC2SPacket` は
  `ServerPayloadHandler` のレート制限の後、`UIStateManager.handleAction` が送り主が
  その `UIState` の閲覧者かを確かめてから `onAction` のハンドラへ渡す。この検査を迂回する入口を作らない。
  ペイロード（`CompoundTag`）の中身はクライアントの値なので、ハンドラ側で信用しない。
- **レート制限は `PlayerRateLimiter` を通す。** 1 秒ぶんまで続けて受け、長い時間の平均を抑える。数える ID にクライアントが選べる値（要素の ID、
  登録簿に無いセッションの ID など）を渡さない。種類ごとに 1 人の合計の上限（`Limit#total`）も置く。落とすと直らない「最後の 1 つ」は、`submit` で
  待たせて渡す。
- **パケットの NBT は `WireTags` で読み書きする。** `FriendlyByteBuf` の `readNbt` / `writeNbt` は、65,535 バイトを超える文字列・2 MiB の勘定・
  512 段で例外になり、受け手が切断される。上限は `WireLimit`。大きさが決まらないものは、送る前に `WireTags.measure` で確かめる。新しいパケットは
  `PacketWireTest` でバイト列に通す（シングルプレイは直列化を通らないので気づけない）。
- **PubSub のチャンネルは ACL を通る。** `EnderFrameAPI.addSubscriptionCheck`
  で登録された検査はすべて通過しなければならない。登録の期間は `RegistrationScope`（既定の `GAME` はサーバーの停止でも残る。
  サーバーごとに動くコードからは `SERVER`）。
- 外部プロセスの起動（`yt-dlp` の実行）と、公式 GitHub リリースからの自動配置
  （`SHA2-256SUMS` による SHA-256 検証）は MOD の `client.media` の `YtDlpProvisioner` / `YtDlpResolver` の 1 箇所だけ。
  自己更新（`-U`）はしない。増やす場合は `NOTICE` の第三者表記も更新する。

## ライセンス

`MIT`。貢献はこのライセンスで配布されることに同意したものとして扱う。内包するエンジンは `Apache-2.0`（[NOTICE](NOTICE)）。
