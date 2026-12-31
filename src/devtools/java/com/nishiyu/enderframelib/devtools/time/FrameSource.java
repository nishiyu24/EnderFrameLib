package com.nishiyu.enderframelib.devtools.time;

/** フレームの時間を集める所（EF13-16）。動いているゲームでは {@link GameClock}。Minecraft のスレッドだけ。 */
public interface FrameSource {
    /**
     * 時間のほかの様子。
     *
     * @param gpuPercent   フレームの間隔のうち、GPU が働いていた割合（測れなければ 0）
     * @param serverTickMs 同じゲームの中のサーバーの、1 tick の時間（無ければ 0）
     * @param memoryUsed   使っているメモリと、使える上限（バイト）
     * @param collectedMs  集め始めてから、ごみ集めに掛かった時間
     */
    record Around(double gpuPercent, double serverTickMs, long memoryUsed, long memoryMost, long collectedMs) {}

    FrameTimes times();

    /** 集める。毎フレーム呼んでよい。 */
    void run();

    /** 集めるのをやめ、ゲームに何も残さない。 */
    void leave();

    /** 集めた分を捨てて、初めから。 */
    void clear();

    Around around();
}
