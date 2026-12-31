/**
 * 本物の Minecraft のワールドを取り込み、画面の中の 3D の場面（エンジンの 3D 拡張）に映して歩き回るサンプル（EF9。開発の起動だけ。{@code /efdevc mc}。
 * ワールドに置いたモニター {@code mcworld:monitor} の中でも遊べる）。
 *
 * <p><b>別のリポジトリへ移せる形に保つ。</b>このパッケージが使ってよいのは、Minecraft・NeoForge・エンジンの公開 API と、画面の土台
 * {@link com.nishiyu.enderframelib.devtest.mcworld.McWorldScreen}・モニターのブロック {@link com.nishiyu.enderframelib.devtest.mcworld.Monitor} の
 * 2 つが引く EnderFrameLib の型だけ。外の名前（持ち主の MOD の ID・資源の名前空間・命令）は
 * {@link com.nishiyu.enderframelib.devtest.mcworld.McWorld} にまとめる。境界は {@code McWorldBoundaryTest} が見張る。</p>
 *
 * <p><b>スレッド</b>: ワールドを読む（{@link com.nishiyu.enderframelib.devtest.mcworld.WorldCopy}・{@link com.nishiyu.enderframelib.devtest.mcworld.EyeTracker}）のは
 * Minecraft のスレッド、形を組む（{@link com.nishiyu.enderframelib.devtest.mcworld.SectionBuilder}・{@link com.nishiyu.enderframelib.devtest.mcworld.MeshFiller}）のは
 * 別のスレッド（{@link com.nishiyu.enderframelib.devtest.mcworld.Workers}）、場面を変える（{@link com.nishiyu.enderframelib.devtest.mcworld.WorldScene}）のは
 * セッションの論理の側。渡すのは書き換えないコピーだけで、3 つをつなぐのは {@link com.nishiyu.enderframelib.devtest.mcworld.WorldView}。</p>
 *
 * <p><b>置き場所</b>: 遊びの中身は {@link com.nishiyu.enderframelib.devtest.mcworld.Play} が持ち、どこに映すかを知らない。映す所は、画面の窓
 * （{@link com.nishiyu.enderframelib.devtest.mcworld.McWorldScreen}）と、ワールドに置いたモニター（{@link com.nishiyu.enderframelib.devtest.mcworld.MonitorView}。
 * 操作は、見えない画面 {@link com.nishiyu.enderframelib.devtest.mcworld.MonitorScreen} が渡す）の 2 つ。</p>
 *
 * <p><b>遊んでいないモニター</b>: ページを作らず、Minecraft の絵だけで描く（{@link com.nishiyu.enderframelib.devtest.mcworld.Idle}）。遊ぶのをやめた後は、最後の場面を
 * 止めて残し、カメラだけを動かす（{@link com.nishiyu.enderframelib.devtest.mcworld.Pane}・{@link com.nishiyu.enderframelib.devtest.mcworld.Cut}）。</p>
 *
 * <p><b>中のワールド</b>: {@link com.nishiyu.enderframelib.devtest.mcworld.InnerWorld} が、そこにいる人と、3 つの次元
 * {@link com.nishiyu.enderframelib.devtest.mcworld.InnerLevels}（オーバーワールド・ネザー・エンド）を持つ。次元の名前は本物と同じなので、サーバーの次元の表には、
 * 中の処理の間だけ載せる。中の次元かどうかは、名前でなく型 {@link com.nishiyu.enderframelib.devtest.mcworld.InnerLevel} で見分ける。外と中の境は
 * {@link com.nishiyu.enderframelib.devtest.mcworld.InnerBounds}、中で命令を使う口は {@link com.nishiyu.enderframelib.devtest.mcworld.InnerCommand}
 * （{@code /mcworld run}）、前の版の続きは {@link com.nishiyu.enderframelib.devtest.mcworld.OldName}。</p>
 *
 * <p><b>ほかのワールドをコピーで開く</b>: 遊ぶ前に {@link com.nishiyu.enderframelib.devtest.mcworld.Chooser} で選ぶ。開けるワールドは
 * {@link com.nishiyu.enderframelib.devtest.mcworld.Shelf} が {@code level.dat} を見て決め、待っている人は {@link com.nishiyu.enderframelib.devtest.mcworld.Visits}、コピーする仕事は
 * {@link com.nishiyu.enderframelib.devtest.mcworld.Copying} が持つ。{@code level.dat} は {@link com.nishiyu.enderframelib.devtest.mcworld.WorldFile}（地形の作り方は
 * {@link com.nishiyu.enderframelib.devtest.mcworld.Terrain}）、そこにいる人の名札と記録は {@link com.nishiyu.enderframelib.devtest.mcworld.Records}。元のワールドには書かない。</p>
 *
 * <p><b>物の受け渡し</b>: 外と中のどちらにも置ける {@link com.nishiyu.enderframelib.devtest.mcworld.Gate}（{@code mcworld:gate}）。中身は外のワールドが持つ。</p>
 *
 * <p><b>単位</b>: コピーして組むのは 16×16×16 の区画ごと（変わった区画だけ）、描くのは 2×2×2 区画のまとまり
 * （{@link com.nishiyu.enderframelib.devtest.mcworld.Region}。描画の命令を減らすため）。</p>
 *
 * <p><b>HUD と画面</b>（中のワールドだけ）: 本物の {@code Gui} と {@code Screen} に描かせ（{@link com.nishiyu.enderframelib.devtest.mcworld.InnerGui}）、描く命令を
 * {@link com.nishiyu.enderframelib.devtest.mcworld.Brush} が受けて {@link com.nishiyu.enderframelib.devtest.mcworld.Mark}（塗り・絵・文字）の並びにし、
 * {@link com.nishiyu.enderframelib.devtest.mcworld.Board} がページの要素の、変わった所だけを直す。絵は {@link com.nishiyu.enderframelib.devtest.mcworld.Stamps} が
 * Minecraft に描かせて読み戻す。絵の置き場（{@link com.nishiyu.enderframelib.devtest.mcworld.Album}）は、
 * {@code EnderFrameClientAPI.addPageExtension} でページへ入る。</p>
 */
package com.nishiyu.enderframelib.devtest.mcworld;
