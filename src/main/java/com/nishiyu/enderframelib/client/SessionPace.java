package com.nishiyu.enderframelib.client;

/**
 * セッションの論理のフレームを、いつ動かすか（EF3-1）。以前は、背を向けた画面も止まった画面も、全てのセッションを毎フレーム動かしていた。
 * {@link #touch}・{@link #take}・{@link #hidden} はどのスレッドからでもよく、ほかは Minecraft のスレッドだけが呼ぶ。
 */
final class SessionPace {
    /** 描かれなくなってから見えないとみなすまで。時間とフレームの数の両方を過ぎたら（視界の端で出入りする面と、長く止まったフレームの直後を除く）。 */
    static final double AWAY_MS = 1000;
    static final int AWAY_FRAMES = 3;
    /** 見えなくても動かすページ（{@link com.nishiyu.enderframelib.api.ClientSession#setRunsWhenHidden}）の間隔。ワールドの面の既定と同じ。 */
    static final int UNSEEN_MS = 33;
    private static final int NONE = Integer.MAX_VALUE;

    private double seenAt = Double.NaN;
    private int framesAway;
    /** 描かれるときの間隔（ミリ秒）と、今のフレームで描かれた面の中で一番短いもの。 */
    private int every, everyNow = NONE;
    private volatile boolean hidden;
    /** 前のフレームの後に、仕事か入力があった（まだ 1 度も動かしていないときも）。 */
    private volatile boolean touched = true;

    /**
     * フレームの始め。
     *
     * @param composed 1 度は組んだか（まだなら、見えなくても動かす）
     * @param keep     見えなくても動かすか
     */
    void frame(double now, boolean composed, boolean keep) {
        if (Double.isNaN(seenAt)) seenAt = now;
        boolean away = composed && ++framesAway > AWAY_FRAMES && now - seenAt > AWAY_MS;
        if (everyNow != NONE) every = everyNow;
        else if (away) every = UNSEEN_MS;
        everyNow = NONE;
        if (hidden == (away && !keep)) return;
        hidden = !hidden;
        touched = true; // ビューに知らせるフレームが要る
    }

    /** このフレームで描く（描く前に呼ぶ）。見えなかったページなら、すぐ動かす。 */
    void seen(double now) {
        seenAt = now;
        framesAway = 0;
        if (!hidden) return;
        hidden = false;
        touched = true;
    }

    /** このフレームで描いた面が、次に描き直すまでの間隔（0 なら毎フレーム）。 */
    void drawn(int everyMs) { everyNow = Math.min(everyNow, everyMs); }

    /**
     * 論理のフレームを今動かすか。
     *
     * @param steppedAt 前に動かした時刻
     * @param untilMs   その時刻から、ビューが次に要るまで（{@code View#untilNextFrameMs}）
     * @param live      時刻で動く Minecraft の中身があるか（ビューは知らない）
     */
    boolean due(double now, double steppedAt, double untilMs, boolean live) {
        return touched || !idle(now, steppedAt, untilMs, live) && ClientFrameClock.due(now, steppedAt, every);
    }

    /** 動かしても何も起きないか。 */
    boolean idle(double now, double steppedAt, double untilMs, boolean live) { return untilMs > now - steppedAt && (hidden || !live); }

    /** 次のフレームで必ず動かす。 */
    void touch() { touched = true; }

    boolean touched() { return touched; }

    /** 論理のフレームを始めた。 */
    void take() { touched = false; }

    boolean hidden() { return hidden; }
}
