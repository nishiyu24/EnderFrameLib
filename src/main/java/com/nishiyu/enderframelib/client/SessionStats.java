package com.nishiyu.enderframelib.client;

/**
 * 1 つのセッションがした仕事の数（{@code /ef debug} と計測の台本が読む。EF0-2）。費用は 1 フレームに足し算が数回だけなので、いつも数える。
 * それぞれの欄は、書くスレッドが 1 つに決まっている。
 */
public final class SessionStats {
    /** 前に描いてからこの時間の内なら、今も映っているとみなす。 */
    private static final double SHOWN_MS = 500;

    private volatile long logicFrames;
    private volatile long answered;
    private volatile long repaints;
    private volatile long rebuilds;
    private volatile double drawnAt = Double.NEGATIVE_INFINITY, repaintedAt = Double.NEGATIVE_INFINITY;
    private volatile float density;
    private volatile String lastError = "";

    /** 論理の 1 フレームを動かした（論理の側）。 */
    void logicFrame() { logicFrames++; }

    /** 頼まれた答えを、頼んだスレッドで作った（Minecraft のスレッド。EF3-11）。 */
    void answeredHere() { answered++; }

    /** 面を貼った（描画のスレッド。描き直さずに前の絵を貼ったときも）。 */
    public void drawn(double now, float density) {
        this.drawnAt = now;
        this.density = density;
    }

    /** 絵を描き直した（描画のスレッド）。 */
    public void repainted(double now) {
        repaints++;
        repaintedAt = now;
    }

    /** 大きさか細かさを変えて、描画器を作り直した（描画のスレッド。開発機で 1 回 約 20 ms。EF3-15）。 */
    void rebuilt() { rebuilds++; }

    /** 失敗を覚える。文には URL や入力の値が入りうるので、種類と起きた所だけにする。 */
    public void failed(Throwable t) {
        StackTraceElement[] at = t.getStackTrace();
        lastError = t.getClass().getSimpleName() + (at.length == 0 ? "" : " at " + at[0].getFileName() + ":" + at[0].getLineNumber());
    }

    public long logicFrames() { return logicFrames; }

    /** 論理の側ではなく、頼んだスレッドで作った答えの数。毎フレーム増えるなら、描画のスレッドで論理の仕事をしている。 */
    public long answered() { return answered; }

    public long repaints() { return repaints; }

    public long rebuilds() { return rebuilds; }

    public boolean shown(double now) { return now - drawnAt <= SHOWN_MS; }

    /** 最後に絵が変わってからの時間（まだなら無限大）。 */
    double sinceRepaint(double now) { return now - repaintedAt; }

    /** 最後に描いた細かさ（1 CSS px の画素数。まだ描いていなければ 0）。 */
    public float density() { return density; }

    public String lastError() { return lastError; }
}
