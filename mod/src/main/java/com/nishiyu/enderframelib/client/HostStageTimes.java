package com.nishiyu.enderframelib.client;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Minecraft の側の段の時間（面を描く・エンジンの描画を呼ぶ・写す・1 フレームの UI の時間）を数える MOD の計測器（M6f-7F。以前はエンジンの
 * 内部の {@code StageProfiler} に MOD の段を足して全ての面で 1 つを分け合っていた）。エンジンの段はビューごとの公開の
 * {@code Inspector#stages()} から読む（{@link InGameProfiler}）。無効の間のコストは volatile の読み 1 回だけ。
 */
public final class HostStageTimes {

    /** MOD の段。 */
    public enum Stage {
        SURFACE("surface"), CORE_SKIPPED("core skipped"), CORE_RENDER("core render"), CORE_BLIT("core blit"), HOST_UI_FRAME("host ui frame");

        final String label;

        Stage(String label) {
            this.label = label;
        }
    }

    private static final int N = Stage.values().length;
    private final AtomicLongArray count = new AtomicLongArray(N);
    private final AtomicLongArray total = new AtomicLongArray(N);
    private final AtomicLongArray max = new AtomicLongArray(N);
    private volatile boolean enabled;

    public boolean enabled() {
        return enabled;
    }

    public void enable(boolean on) {
        enabled = on;
    }

    /** 段の始まり（無効なら 0。{@link #end} へ渡す）。 */
    public long begin(Stage stage) {
        return enabled ? System.nanoTime() : 0L;
    }

    /** 段の終わり（{@code start} は {@link #begin} の値）。 */
    public void end(Stage stage, long start) {
        if (start != 0L) record(stage, System.nanoTime() - start);
    }

    /** 段の時間 {@code nanos} を足す。 */
    public void record(Stage stage, long nanos) {
        if (!enabled) return;
        int i = stage.ordinal();
        count.incrementAndGet(i);
        total.addAndGet(i, nanos);
        max.accumulateAndGet(i, nanos, Math::max);
    }

    /** 段の時間の合計（ns）。 */
    public long totalNanos(Stage stage) {
        return total.get(stage.ordinal());
    }

    public void reset() {
        for (int i = 0; i < N; i++) {
            count.set(i, 0);
            total.set(i, 0);
            max.set(i, 0);
        }
    }

    /** 表（段・回数・平均・最大・合計）。 */
    public String report() {
        StringBuilder sb = new StringBuilder();
        for (Stage s : Stage.values()) {
            int i = s.ordinal();
            long c = count.get(i);
            if (c == 0) continue;
            sb.append(row(s.label, c, total.get(i) / 1e6, max.get(i) / 1e6));
        }
        return sb.toString();
    }

    /** 表の 1 行（{@link InGameProfiler} がエンジンの段も同じ形で出す）。 */
    static String row(String label, long count, double totalMs, double maxMs) {
        return String.format(Locale.ROOT, "%-24s %8d %9.3f %9.3f %10.1f%n", label, count, count == 0 ? 0 : totalMs / count, maxMs, totalMs);
    }

    static String header() {
        return String.format(Locale.ROOT, "%-24s %8s %9s %9s %10s%n", "stage", "count", "mean ms", "max ms", "total ms");
    }
}
