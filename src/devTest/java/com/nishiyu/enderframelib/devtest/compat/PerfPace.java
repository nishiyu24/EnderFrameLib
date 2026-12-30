package com.nishiyu.enderframelib.devtest.compat;

/**
 * フレームの始まりを、等しい間にそろえる（計測。{@link PerfMeter}）。Minecraft の FPS の上限は OS の時計の刻みで待つので、画面が 1 つも無くても間隔が
 * ばらつき（低性能 PC で 3 割が 20 ms を超えた）、仕事が間に合わなかったフレームを数えられない。
 */
final class PerfPace {
    /** これより短い残りは、眠らずに回って待つ（ns）。眠ると 1〜2 ms 行き過ぎる。 */
    private static final long SPIN = 3_000_000;

    private final long every;
    private long next;
    private boolean begun;

    PerfPace(int fps) { every = 1_000_000_000L / fps; }

    /** {@code now} に着いたフレームが、始まりまであと何 ns 待つか。間に合わなければ 0 で、次の始まりはそこから数え直す（遅れを、次の短いフレームで取り戻さない）。 */
    long left(long now) {
        long left = begun ? next - now : 0;
        begun = true;
        if (left < 0) left = 0;
        next = now + left + every;
        return left;
    }

    /** 次の始まりまで待つ（描画のスレッド）。 */
    void await() {
        long now = System.nanoTime(), to = now + left(now);
        for (long left; (left = to - System.nanoTime()) > 0; ) {
            if (left < SPIN) {
                Thread.onSpinWait();
                continue;
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
