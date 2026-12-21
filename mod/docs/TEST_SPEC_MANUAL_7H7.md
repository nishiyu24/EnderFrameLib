# EnderFrameLib 候補での人の手の確認（M6f-7H-7）

配布候補のエンジンで組んだ MOD を実際のクライアントで動かし、機械の操作（窓へ送る入力・画面の撮影）では確かめられない項目を人が確かめるための手順です。項目は計画書の [7H-7 の表](https://github.com/nishiyu24/EnderFrameLib/blob/dev/docs/plan/PUBLIC_API_DESIGN.md#m6f-7h-7)（7C〜7G-4）のうち、まだ人が確かめていないものです。機械で済んだ項目は[候補の記録](https://github.com/nishiyu24/EnderFrameLib/blob/dev/docs/plan/ENGINE_REARCHITECTURE_PLAN.md#candidate-results)を見てください。

各項目に**起動**（配布 = 配布の JAR、開発 = 開発の起動）を書いています。開発の起動にしかない見本（`/efdev`・`/efdevc`）で確かめた結果は、配布 JAR の結果と分けて記録します。

---

## 1. 準備

リポジトリの直下（Git Bash）で次を順に回します。作業場所はリポジトリの外に置きます（例 `D:/Dev/Personal/efl-manual-7h7`）。

```bash
# 1. 候補のエンジンで MOD を組み、試験・GameTest を通す（候補 2.0.0-rc.3 の例）
EFL_MOD_WORK=D:/Dev/Personal/efl-manual-7h7 EFL_BULIX_CANDIDATE=2.0.0-rc.3 bash scripts/mod-standalone.sh
# 2. 2 つのゲームのディレクトリに世界・確認用のパック・設定を置き、起動のスクリプトを書く
bash scripts/mod-manual-check.sh D:/Dev/Personal/efl-manual-7h7
# 3. 起動（どちらも世界 efcheck へ直接入る。終えるときは「保存してタイトルへ戻る」→ 窓を閉じる）
bash D:/Dev/Personal/efl-manual-7h7/run-packaged.sh   # 配布 JAR
bash D:/Dev/Personal/efl-manual-7h7/run-dev.sh        # 開発の起動（JEI と見本が載る）
```

**IntelliJ で開くとき**: `<作業場所>/mod`（例 `D:/Dev/Personal/efl-manual-7h7/mod`）を「開く」で開き、Gradle の読み込みを待つ（Gradle の JVM は JDK 21）。候補の版と置き場所は準備のスクリプトが作業場所の `gradle.properties` に書くので、`-P` は要らない。実行の一覧に「EFL 7H-7 配布 JAR」「EFL 7H-7 開発（JEI・見本）」「EFL 7H-7 MOD の試験」が出る（上の 2 つのスクリプトと同じ起動）。`mod-standalone.sh` を回し直したら `mod-manual-check.sh` も回し直す（`gradle.properties` と実行の設定を書き直す。IntelliJ の `.idea` は残る）。

`mod-manual-check.sh` が置くもの（ゲームのディレクトリは、配布が `<作業場所>/mod/build/packagedRun/client`、開発が `<作業場所>/mod/run`）:

| 置くもの | 中身 |
| :--- | :--- |
| 世界 | `mod/run/saves/New World` を `saves/efcheck` へ写したもの（既にあれば触らない。起動はこの世界へ直接入る） |
| データパック `efcheck` | `saves/efcheck/datapacks/efcheck`。頁 `efcheck:hello`・`efcheck:resync`・`efcheck:video`・`efcheck:images` と関数 `efcheck:patch`（元は `scripts/mod-manual/datapack`） |
| 資源パック `efcheck` | `resourcepacks/efcheck`（有効にしてある）。`efcheck:textures/check.png`（青）・`check.svg`（緑）。読み直しの確認に使う赤の版をゲームのディレクトリの `check_v2.png` に置く |
| 設定 | `config/enderframelib.json` の `enableExternalWebMedia` を `true`（YouTube の `allowYtDlp` は既定の `false` のまま） |

**記録すること**: 実行日・OS・GPU・JDK・候補の版（`<作業場所>/mod-candidate.tsv` の 1 行目）・起動（配布 / 開発）・項目ごとの合否と気づいたこと。ログは `<ゲームのディレクトリ>/logs/latest.log`。

**前提**: チートは有効、クリエイティブ。世界の面（ブロックの画面）を押すときは `/gamemode adventure`（クリエイティブの左クリックはブロックを壊す）。画面の外でコマンドを打つ必要がある項目は、画面を閉じてから打つ。世界の画面は暗いと見えにくいので、最初に `/time set noon`・`/weather clear`・`/gamerule doDaylightCycle false` を打っておく。

**置き場所**: 世界の画面は下の絶対座標に置く（`~` は歩くとずれるため）。最初に `/tp @s 200 -60 0 180 0`（地面の上・北向き）で基準の位置へ移る（写した世界の原点の近くには前の確認で置いた画面があるので、何も無い x = 200 の辺りを使う。画面の手前に別のブロックが無いことを確かめる）。画面は全て南（基準の位置の側）を向く。

| 画面 | 座標（左下） | 使う項目 |
| :--- | :--- | :--- |
| `board`（3×2） | `200 -60 -8` | E-2 |
| `vid_a`（2×1） | `195 -60 -5` | V-3・V-8 |
| `vid_b`（2×1） | `204 -60 -5` | V-8 |
| `vid_spk`（2×1・スピーカーへ結べる画面） | `200 -60 -14`。スピーカーにする音符ブロックは `200 -60 12` | V-4 |
| `img_board`（2×1） | `208 -60 -8` | L-4 |
| テンプレートのかまど | `203 -60 0` | E-3・L-1 |

---

## 2. 7C 画面

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| C-1 | 開発 | `/efdev container`。右の入力欄を押し、日本語 IME を入れて「にほんご」と打ち、変換して確定する。詳しくは [TEST_SPEC_CONTAINER_IME.md](TEST_SPEC_CONTAINER_IME.md) | 変換中の文字が欄に出て、候補の窓が欄の近くに出る。確定で「日本語」が入る。変換中・入力中の E は文字になり、画面は閉じない |
| C-2 | 配布 | `/ef open enderframelib:showcase`。上の検索欄で C-1 と同じに日本語を変換して確定する | C-1 と同じ |
| C-3 | 開発 | `/efdev container`。持ち物の品物を Shift＋クリックする。箱の品物も Shift＋クリックする | 箱へ / 持ち物へ移る。ログに `[efl_sample] box …` |
| C-4 | 配布 | `/ef open enderframelib:item_block_test`。中央の一覧の上でホイールを回す | 一覧がスクロールする（つまみのドラッグでなくても動く） |
| C-5 | 配布 | C-4 の頁で、一覧の上にポインターを置かずに PageDown を押す | 何も起きない（[7C の記録](https://github.com/nishiyu24/EnderFrameLib/blob/dev/docs/plan/archive/13_public_api_through_7g4.md#m6f-7c)の制限どおり。一覧を一度押すと PageDown が効く） |

## 3. 7D 束縛

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| D-1 | 配布 | `/ef open enderframelib:item_block_test`。品物の画像の上にポインターを止める | 品物の名前（日本語）のツールチップが出る |
| D-2 | 開発 | `/efdevc drop`。「赤の札」を「捨てる箱」へ、「青の札」を「残す箱」へドラッグする。札を箱の外で離す | 頁の下に「最後に落とした: card-red → trash（trash）」などと回数が出る。ログに `[efl_sample] drop …`。外で離すと何も変わらない |
| D-3 | 配布 | `/ef hud set enderframelib:hud_test` の後、`/ef publish test_channel {msg:"こんにちは"}` | HUD の Broadcast が「こんにちは」になる。`/ef hud clear` で消える |

## 4. 7E 文書

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| E-1 | 配布 | `/schedule function efcheck:patch 200t` を打ち、すぐ `/ef open @s efcheck:resync 640 360 resync`。10 秒以内に、左の一覧を少しスクロールし、チェックを入れ、下の欄に文字を書く | 10 秒後に右上の文が「書き換えた」、四角が赤になる。スクロールの位置・チェック・書いた文字は残る |
| E-2 | 配布 | `/ef screen place 200 -60 -8 south 3 2 efcheck:resync 768 512 board`。`/function efcheck:patch` を打つ。次に「保存してタイトルへ戻る」→ 世界に入り直す | 画面の文が「書き換えた」・四角が赤。入り直しても同じ内容で出る（サーバーから再同期される） |
| E-3 | 配布 | `/efl_dev state open 203 -60 0 @s`（その位置にかまどを置き、かまどの状態でテンプレート `enderframelib:state_test` を開く）。Toggle を押し、欄に文字を打つ。閉じて `/efl_dev state set 203 -60 0 status hello` の後、もう一度開く | Toggle で status と clicks が変わり、打った文字が typed に写る。開き直すと status が hello |
| E-4 | 配布 | `/ef open efcheck:hello`（版 v1）。閉じて、ゲームのディレクトリの `saves/efcheck/datapacks/efcheck/data/efcheck/enderframe_ui/hello.html` の `v1` を `v2` に書き換え、`/reload` してから開き直す | 版が v2 になる |

## 5. 7G-1 画像・7G-2 Canvas

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| G-1 | 配布 | `/ef open efcheck:images` | 資源パックの PNG（青の四角に白のチェック。16 px を 160 px に引き伸ばすので滑らかにぼける。エンジンは CSS の `image-rendering` をまだ持たない）・SVG（緑の角丸に白のチェック）が出る。無い画像は枠だけ |
| G-2 | 開発 | `/efdevc canvas`。「描く」を 2 回押す。「消す」。「描く」→「文書を替える」→「戻る」。Esc で閉じて `/efdevc canvas` で開き直す | 描くと角丸の矩形・線・曲線・矢印・円・折れ線・文字が出て、2 回目で色が赤に変わる。「消す」で白。替えて戻ると白（前の絵は残らない）。開き直しても白から始まる |

## 6. 7G-3 動画と音

音を聞いて確かめます。ゲームの音量（主音量）を上げておきます。動画は `raw.githubusercontent.com` から取ります。

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| V-1 | 配布 | `/ef open efcheck:video` | 動画が繰り返し流れ、音は左右均等（首を回しても変わらない）。閉じると止まる |
| V-2 | 配布 | `/ef item give @s efcheck:video` で品物を受け、手に持つ。別の欄へ持ち替える | 持っている間は手の画面に動画が出て音は 2D。持ち替えると音が止まる |
| V-3 | 配布 | `/ef screen place 195 -60 -5 south 2 1 efcheck:video 768 384 vid_a`。画面の前で首を左右へ回し、次に南へ離れていく | 音が画面の位置から聞こえる（首を回すと左右が入れ替わる）。離れると弱まり、遠くで聞こえなくなる |
| V-4 | 開発 | `/fill 200 -60 -14 201 -60 -14 enderframelib:devtest_speaker_screen`、`/ef screen draw 200 -60 -14 south`、`/ef screen load 200 -60 -14 efcheck:video 768 384 vid_spk`。`/setblock 200 -60 12 minecraft:note_block` の後、`/efdev speaker 200 -60 -14 200 -60 12`。画面のそばと音符ブロックのそばで聞き比べる。最後に `/efdev speaker 200 -60 -14 clear` | 結ぶと音が音符ブロックの位置から聞こえる（画面のそばでは小さく、音符ブロックのそばで大きい）。外すと画面の位置に戻る |
| V-5 | 配布 | タイトル画面の「Mods」→ EnderFrameLib →「設定」で外部メディアを切り、`/ef open enderframelib:media_test`。次に設定で入れ直して開き直す | 切ると外部の画像・動画は全て黒（取りに行かない）。入れると再生する |
| V-6 | 配布 | 設定で yt-dlp（`allowYtDlp`）を入れる（GitHub から yt-dlp を `<ゲームのディレクトリ>/enderframelib` へ取得することへの同意）。`media_test` の YouTube の札を見る | YouTube の動画が再生される。ログに yt-dlp の取得 |
| V-7 | 配布 | `media_test` の「Scroll Sync Check」の札の音を聞きながら、札が画面の外へ出るまでスクロールし、5 秒以上待ってから戻す | 戻った直後に古い音がまとめて鳴らず、映像と音がそろって続く |
| V-8 | 配布 | V-3 の後、5 秒ほど遅れて `/ef screen place 204 -60 -5 south 2 1 efcheck:video 768 384 vid_b`。次に `/ef screen load 195 -60 -5 efcheck:video 768 384 vid_a`。最後に `/ef screen clear 204 -60 -5` | 2 枚は別々の位置を流す（同じ URL でも共有しない）。読み直した `vid_a` だけが頭から始まる。`vid_b` を消しても `vid_a` は続く |

## 7. 7G-4 寿命

| ID | 起動 | 手順 | 期待 |
| :--- | :--- | :--- | :--- |
| L-1 | 配布 | E-3 のテンプレートを 3 回開いて閉じ、4 回目に開いて Toggle を 1 回押し、欄に「a」を 1 回打つ | clicks は 1 だけ増え、typed は「a」1 つ（束縛と入力が開くたびに重ならない） |
| L-2 | 配布 | `media_test` を開き、画像と動画が出たら閉じて開き直す | 画像はすぐ出て、動画はもう一度流れる。黒のまま残らない |
| L-3 | 配布 | `/ef open efcheck:images` で PNG が青なのを見て閉じる。ゲームのディレクトリの `check_v2.png` を `resourcepacks/efcheck/assets/efcheck/textures/check.png` に上書きし、F3＋T で資源パックを読み直してから開き直す | PNG が赤に変わる |
| L-4 | 配布 | L-3 の前に `/ef screen place 208 -60 -8 south 2 1 efcheck:images 768 384 img_board` で世界の画面にも出しておき、L-3 の読み直しの後にそれを見る | 世界の画面の PNG も赤に変わる |

---

## 8. 記録の行き先

結果は計画書の[候補の記録](https://github.com/nishiyu24/EnderFrameLib/blob/dev/docs/plan/ENGINE_REARCHITECTURE_PLAN.md#candidate-results)の「7H-7 クライアント」と「7H-7 未実行」の行へ書きます。失敗した項目は、再現の手順を付けて不具合として直します（直すときは先に試験で再現する。エンジンを直したら新しい候補を出し、7H をその候補で判定し直す）。
