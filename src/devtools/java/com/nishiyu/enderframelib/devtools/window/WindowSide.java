package com.nishiyu.enderframelib.devtools.window;

/**
 * 窓の右の側を使う物（EF13-16）。使っている間、Minecraft の窓は左の {@link #gameWidth} だけの幅だと答えるので、ワールド・HUD・画面と、ほかの MOD の表示の
 * 全てが、その幅の窓と同じに組まれる。同じ窓の幅には、いつも同じ答えを返すこと。
 */
public interface WindowSide {
    /** 幅 {@code window} 画素の窓のうち、ゲームが使う幅（画素。1 以上）。 */
    int gameWidth(int window);

    /** ゲームの絵を、窓の左の {@code game} 画素へコピーし終えた。窓を見せる前に、残った右を必ず塗る（前の絵が残っている）。 */
    void paint(int game, int window, int height);
}
