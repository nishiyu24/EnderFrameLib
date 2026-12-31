package com.nishiyu.enderframelib.devtools.time;

import com.nishiyu.enderframelib.devtools.game.Inside;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.profiling.InactiveMetricsRecorder;
import net.minecraft.util.profiling.metrics.profiling.MetricsRecorder;

/**
 * 動いているゲームの時間を {@link FrameTimes} に集める（EF13-16）。Minecraft の計測の口（F3+L の {@code metricsRecorder}）に自分を置くので、置いている間だけ、
 * Minecraft とほかの MOD が処理の名前を渡し、GPU の使われ方も測られる。外せば、元と同じで何も足さない。Minecraft のスレッドだけ。
 */
public final class GameClock implements FrameSource {
    private static final String PLACE = "metricsRecorder";

    private final FrameTimes times = new FrameTimes();
    /** 版ごとに増える口は、何もしない既定の型に任せる。 */
    private final MetricsRecorder recorder = new InactiveMetricsRecorder() {
        @Override public void end() { leave(); }

        @Override public void cancel() { leave(); }

        @Override public boolean isRecording() { return true; }

        @Override public ProfilerFiller getProfiler() { return times.sections(); }
    };
    private long collectedAtStart;

    @Override public FrameTimes times() { return times; }

    /** 遊ぶ人が F3+L で計っている間は、そちらを先にする。 */
    @Override
    public void run() {
        Object there = there();
        if (there == recorder || !(there instanceof InactiveMetricsRecorder)) return;
        times.clear();
        collectedAtStart = collected();
        Inside.set(Minecraft.class, PLACE, Minecraft.getInstance(), recorder);
    }

    private boolean runs() { return there() == recorder; }

    @Override public void leave() { if (runs()) Inside.set(Minecraft.class, PLACE, Minecraft.getInstance(), InactiveMetricsRecorder.INSTANCE); }

    @Override
    public void clear() {
        times.clear();
        collectedAtStart = collected();
    }

    private static Object there() { return Inside.get(Minecraft.class, PLACE, Minecraft.getInstance()); }

    @Override
    public Around around() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        Runtime memory = Runtime.getRuntime();
        return new Around(mc.getGpuUtilization(), server == null ? 0 : server.getAverageTickTimeNanos() / 1e6, memory.totalMemory() - memory.freeMemory(), memory.maxMemory(),
                collected() - collectedAtStart);
    }

    /** 集め終えたごみ集めに掛かった時間の合計（ミリ秒）。 */
    private static long collected() {
        long all = 0;
        for (GarbageCollectorMXBean each : ManagementFactory.getGarbageCollectorMXBeans()) all += Math.max(0, each.getCollectionTime());
        return all;
    }
}
