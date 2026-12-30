# EnderFrameLib 改善計画の記録（EF10 から）

> **済んだ件の記録で、指示ではない。** 残っている件と順番は [MOD_IMPROVEMENT_PLAN.md](../MOD_IMPROVEMENT_PLAN.md)、EF0〜EF9 の済んだ件は [01](01_mod_improvement_plan_through_ef2-19.md)。
> 各件は、計画書から移した節（「結果」より前）と、終えたときに書いた「結果」でできている。

<a id="ef10-1"></a>

### EF10-1　EnderFrameLib の無いサーバーにも入れるようにする ★

**起きること**（再現。2026-12-30）　MOD を入れたクライアントで、素の Minecraft のサーバーの代わりをする台本につなぐと、「NeoForge の動いていないサーバー」と出て切断される（2 回とも）。MOD なしと、相手の MOD では入れた。

**原因**（確認。直して確かめてはいない）　`EnderFrameNetwork` の通信の登録に `.optional()` が無く、相手にも必ず要る扱いになる。クライアントから送る所（`EnderFrameClientInit`・`ClientScreenInteractionManager`）も、相手が受け取れるかを見ない。サーバーから送る所（`ServerPacketSender`）は見ている。

**直し方**

1. 通信の登録を、相手に無くてもよい形にする。
2. クライアントから送る所を 1 つにまとめ、相手に口があるときだけ送る。
3. 口の無い相手では、クライアントだけで動く画面と HUD は使える。サーバーの要る機能は何も送らず、作る人が理由を分かるようにする。

**先に確かめること**　版の違う EnderFrameLib どうしを断る今の動作が残るか。素の Minecraft のクライアントが、MOD 入りのサーバーに入れるか（ブロックと品物を登録しているので、通信を直すだけでは足りない恐れがある）。

**終わりの条件**　次の 4 組で入れる: 素の Minecraft のサーバー、MOD の無い NeoForge のサーバー、素の Minecraft のクライアント、MOD の無い NeoForge のクライアント。仕組みの上で入れない組があれば、理由を利用者に見せてから [4](../MOD_IMPROVEMENT_PLAN.md#limits) に書く。台本はリポジトリに入れ、くり返せる形にする。

**結果（2026-12-30）**　4 組のうち 3 組で入れるようにした。残る 1 組は、NeoForge の仕組みの上で入れない。

| 組 | 結果 |
| --- | --- |
| この MOD のクライアント → 素の Minecraft のサーバー | 入れる。クライアントだけの画面と HUD が動き、サーバーへ送る物のある頁でも切断されない |
| この MOD のクライアント → MOD の無い NeoForge のサーバー | 同じ |
| 素の Minecraft のクライアント → この MOD のサーバー | 入れる。頁を開く命令が来ても切断されない（何も送らない） |
| MOD の無い NeoForge のクライアント → この MOD のサーバー | **入れない**。NeoForge は、つなぐときに両方の登録（ブロック・品物・ブロックエンティティ・コマンドの引数の型）を照らし、クライアントに無い物があると断る。項目ごとに外す口は無い |
| 版の違う EnderFrameLib | 今までどおり断る。切断の画面に、両方の版が出る |

- 通信は、全て「相手に無くてもよい」形で登録した。両方にあるときの版の照合は残る。
- クライアントから送る所を `ServerLink` の 1 か所に集めた。相手に口があるときだけ送り、無ければ、理由を 1 つの接続で 1 度だけログに書く。試験が送信を差し替えていた 3 つの口（`ClientScreenInteractionManager`・`ClientPubSubManager`・`WatchedEntities`）も、これ 1 つになった。
- 作る人が見分ける API を足した: サーバーは `EnderFrameAPI.isInstalledFor(player)`、クライアントは `EnderFrameClientAPI.isInstalledOnServer()`。
- **見つかった制限**　素のクライアントは、画面のブロックが近くにあるか、この MOD の品物が見えると切断される（知らない番号を読めない。`block_entity_data`・`set_entity_data` の読み取りで落ちる）。ブロックや品物を足す MOD に共通の制限で、[4](../MOD_IMPROVEMENT_PLAN.md#limits) に書いた。

試験は `OptionalNetworkTest`・`ServerLinkTest`・`PlayerWithoutTheModGameTest`。実機は `python -I scripts/join-check.py`（台本 `JoinCheck`。素の Minecraft は、ModDevGradle が取った物をそのまま起こす。受ける側は配布 JAR だけのサーバー）。初めは開発の起動のサーバーで見て、見本の MOD のレシピが素のクライアントを切断したので、配布 JAR に替えた。

<a id="ef10-2"></a>

### EF10-2　公開 API から NeoForge の型を外す ★

**今**（確認）　`api/` の 4 つの型が、NeoForge の型を引数か戻り値に持つ: `AbstractEnderContainerScreen`（`FluidStack`）、`ClientSupport`・`Surfaces`（`IEventBus`）、`ConfigScreens`（`ModContainer`・`IConfigScreenFactory`）。

**直し方**　液体は、種類・量・データを持つ MOD の小さな型で渡す。イベントバスや設定画面の登録は、ローダーごとの入口へ移す。古い口は残さない。beta の後に変えると、使っている MOD が動かなくなるので、その前に行う。

**終わりの条件**　`api/` に `net.neoforged` の型が 0（試験で見張る）。見本と文書の例も新しい形になっている。

**結果（2026-12-30）**　`api/` から NeoForge の型が無くなった（版で差し替える `src/mc` の `api/` も）。古い口は残していない。

| 以前 | 今 |
| --- | --- |
| `Surfaces.block(modEventBus, type)`・`Surfaces.item(modEventBus, …)` | `Surfaces.block(type)`・`Surfaces.item(…)`。MOD のコンストラクターから呼ぶ |
| `ConfigScreens.register(modContainer)` | `ConfigScreens.register("mymod")` |
| `getHoveredWebIngredient`・`acceptGhostIngredientDrop`・`onWebGhostDrop` の `FluidStack` | `FluidAmount`（液体・量・データ。量は 1000 分の 1 バケツ） |

- 面の登録は、初めの案（ローダーごとの入口）より簡単にした。頼まれた面を `SurfaceRegistration` が貯め、Minecraft が描き手を集めるときに、この MOD が自分のイベントバスでまとめて渡す。使う側はローダーを知らずに済む。
- 集め終わった後の登録は、以前は黙って効かなかった。今は `IllegalStateException` で断る。
- JEI との間で液体を直すのは `client/jei/JeiFluids` だけ。

番人は `LoaderBoundaryTest`（[EF10-3](#ef10-3) で、`api/` だけを見る番人から広げた）。試験は `SurfaceRegistrationTest` と、下流の MOD の見本（`ThirdPartyModCompileTest`）。実機は 1.21.1 の台本 `pages`（設定の画面を付ける項目を足した）と `jei`（液体を落とす項目を足した）。
