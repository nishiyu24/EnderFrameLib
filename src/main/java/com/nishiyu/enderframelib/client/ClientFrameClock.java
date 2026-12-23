package com.nishiyu.enderframelib.client;

/**
 * 画面・HUD・世界の面のフレームの時刻（M6f-9）。ゲームの単調な時計を、エンジンが受け取る端数つきのミリ秒で読む
 * （{@code Util.getMillis()} は同じ時計を整数のミリ秒に切り捨て、144 Hz の 6.94 ms の歩みが 6 ms と 7 ms に揺れた）。
 * 論理のフレームと描画は同じ時計で進めるので、読むのはここだけにする。
 */
public final class ClientFrameClock {
    private ClientFrameClock() {}

    /** 今の時刻（ミリ秒。差だけに意味がある）。 */
    public static double now() {
        return net.minecraft.Util.getNanos() / 1e6;
    }
}
