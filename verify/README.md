# 検証だけの枝 `verify`

エンジンは依存 0 を目指す（計画書 `docs/plan/ENGINE_REARCHITECTURE_PLAN.md` §1.17 決定 CC・機能拡張の計画書 §5 の 9）。本筋（`main`）のビルドとテストが要るのは
JDK・Gradle・JUnit だけにし、検証のためにだけ外の実行系・道具・環境が要るものは、この枝に置く。

## 規則

- **本筋へ合流させない。** 本筋をこの枝へ取り込む（`git merge refs/heads/main`）だけにする。この枝から本筋へ cherry-pick もしない。
- **本筋へ戻すもの**: エンジンの修正・API と、それを本筋で見張るテストと資料（ファズの入力・人が確かめた参照画像・前処理で書き出した HTML）・生成した文書だけ。
  本筋のコミットとして、本筋の作業ツリーで書き直して入れる。この枝のコード・依存・合格の一覧は戻さない。
- **枝で測った値は記録だけ。** 本筋の計画書 §4・`docs/BENCHMARK.md` に値を書くが、本筋の番人にはしない。GA の判定のうち Chrome との比（決定 BG）と
  macOS の窓なしのテストは、この枝で測った値で行う。

## ここに置くもの

| 道具 | 要るもの | 計画書の段 |
| :--- | :--- | :--- |
| `core/src/bench-crossengine/`（`run-matrix.sh`・`trace.js`・`rss.js`・`run.js`・`FxBench.java` ほか。手順は `verify/TOOLS.md`（本筋の `ccb525c8` の README）） | Node・Chrome・Edge・Firefox・JavaFX | 本流の決定 BG・機能拡張の P7a・P5f |
| `core/src/bench-crossengine/px27/`（作者の論文の比較の道具。手順は同じ場所の `README.md`） | Node・Playwright・Chrome | 作者の論文（PX/27） |
| `scripts/gen-coverage.py`・`scripts/coverage/` | Python（分母は MDN・WHATWG から取得） | `docs/COVERAGE.md` の §1〜§4（Java へ書き直すまで） |
| （これから）ファズ | Jazzer | 本流の M6g ④ |
| （これから）JS が要る WPT | GraalJS | 機能拡張の P7g |
| （これから）WPT の前処理・参照画像の取得 | ヘッドレスの Chrome | 機能拡張の P7d・P7e |
| （これから）macOS の窓なしのテスト・実機 | macOS の CI | 本流の M6d・機能拡張の P3g・P3h |
| （これから）ほかの動画の形式 | OS のデコーダ・見本の動画 | 機能拡張の P3b |

2026-12-05 に本筋の `f6f02ff4` から分けた（本筋の `ccb525c8` にあった道具をここへ戻した）。
