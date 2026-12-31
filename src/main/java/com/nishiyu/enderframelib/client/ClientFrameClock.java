package com.nishiyu.enderframelib.client;

/**
 * 画面・HUD・ワールドの面のフレームの時刻（M6f-9）。ゲームの単調な時計を、エンジンが受け取る端数つきのミリ秒で読む
 * （{@code Util.getMillis()} は同じ時計を整数のミリ秒に切り捨て、144 Hz の 6.94 ms の歩みが 6 ms と 7 ms に揺れた）。
 * 論理のフレームと描画は同じ時計で進めるので、読むのはここだけにする。
 */
public final class ClientFrameClock {
    private ClientFrameClock() {}

    /** 今の時刻（ミリ秒。差だけに意味がある）。 */
    public static double now() {
        return net.minecraft.Util.getNanos() / 1e6;
    }

    /**
     * 時刻 {@code last} にした仕事を、{@code everyMs} ごとにするなら今 {@code now} するか。フレームの間隔は揺れるので、1 割早くてもする（ちょうどで
     * 比べると、60 FPS の 2 フレームが 33 ms に足りずに 1 フレーム遅れる）。
     */
    public static boolean due(double now, double last, int everyMs) {
        return now - last >= everyMs * 0.9;
    }
}
