package com.nishiyu.enderframelib.devtest.compat;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/**
 * 1 フレームの値を取る（EF0-1。{@link PerfCheck}）: 描画のスレッドの仕事の時間、フレームの間隔、イベントの受け手（MOD が入る所）の時間、サーバーの
 * 1 tick。
 *
 * <p>GPU の時間は、窓いっぱいの四角（{@link #load}）を毎フレーム重ねて必ず GPU が詰まるようにし、フレームの間隔で読む。CPU より GPU が遅ければ、
 * 間隔は 1 フレームの GPU の時間そのものになる。Windows の計数器（{@code GPU Engine} の {@code Running Time}）は、開発機で 2.4 ms の仕事を
 * 1.3 ms、0.6 ms を 0.1 ms と数えたので使わない。毎フレーム {@code glFinish} で待つ方法も、CPU と並んで動いた分だけ小さく出る。</p>
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
final class PerfMeter {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int MOST = 1 << 16;

    /** 1 つの段の値。時間は ms。 */
    record Reading(int frames, double seconds, double cpuP50, double cpuP95, double cpuP99, double lateShare, double longest, double events, double tick, double tickP95,
                   double gap, double loadMs, double logicPerSecond, double repaintsPerSecond, double cores, double logicCores, double painterCores, long pixelBytes) {
        double fps() { return frames / seconds; }
    }

    private static final class Phase {
        final boolean finish;
        /** フレームの始めに、「あり」か「なし」かを渡す（{@link #alternate}。無ければ null）。 */
        @Nullable
        final Consumer<Boolean> each;
        final long[] busy = new long[MOST], gaps = new long[MOST], ticks = new long[4096];
        int frames, gapCount, tickCount;
        long events, load;

        Phase(boolean finish, @Nullable Consumer<Boolean> each) {
            this.finish = finish;
            this.each = each;
        }
    }

    /** 今の段（無ければ null）。フレームの値は Minecraft のスレッド、tick の値はサーバーのスレッドが足す。 */
    @Nullable
    private static volatile Phase phase;
    private static long frameFrom, tickWork, tickFrom, eventFrom, serverFrom;
    /** 初めて描いた時刻を待つ頁と、その時刻（まだなら 0）。 */
    @Nullable
    private static volatile String awaited;
    private static volatile long shownAt;
    /** 毎フレーム窓いっぱいに重ねる四角の数と、その時間を取る GL の計時。 */
    static volatile int load;
    private static int loadQuery;

    private PerfMeter() {}

    // ------------------------------------------------------------------ フレーム

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void frameStart(RenderFrameEvent.Pre e) {
        long now = System.nanoTime();
        Phase p = phase;
        if (p != null && frameFrom != 0 && p.gapCount < MOST) p.gaps[p.gapCount++] = now - frameFrom;
        frameFrom = p == null ? 0 : now;
        if (p != null && p.each != null) p.each.accept(PerfDiff.on(p.frames));
        eventFrom = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void frameStarted(RenderFrameEvent.Pre e) { eventsDone(); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void levelFrom(RenderLevelStageEvent e) { eventFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void levelTo(RenderLevelStageEvent e) { eventsDone(); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void guiFrom(RenderGuiEvent.Post e) { eventFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void guiTo(RenderGuiEvent.Post e) {
        eventsDone();
        if (load == 0) return;
        var g = e.getGuiGraphics();
        g.flush();
        if (loadQuery == 0) loadQuery = GL15.glGenQueries();
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, loadQuery);
        for (int i = 0; i < load; i++) g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x02000000);
        g.flush();
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void frameEnding(RenderFrameEvent.Post e) { eventFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void frameEnd(RenderFrameEvent.Post e) {
        eventsDone();
        long now = System.nanoTime();
        Phase p = phase;
        if (p != null && frameFrom != 0 && p.frames < MOST) p.busy[p.frames++] = now - frameFrom + tickWork;
        if (p != null && p.finish) {
            GL11.glFinish();
            if (loadQuery != 0 && load > 0) p.load += GL33.glGetQueryObjecti64(loadQuery, GL15.GL_QUERY_RESULT);
        }
        tickWork = 0;
        String id = awaited;
        if (id != null && shownAt == 0) {
            SessionContext s = ClientWebManager.getSession(id);
            if (s != null && s.stats().repaints() > 0) shownAt = now;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tickStart(ClientTickEvent.Pre e) { tickFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tickEnding(ClientTickEvent.Post e) { eventFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tickEnd(ClientTickEvent.Post e) {
        eventsDone();
        tickWork += System.nanoTime() - tickFrom;
    }

    private static void eventsDone() {
        Phase p = phase;
        if (p != null) p.events += System.nanoTime() - eventFrom;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void serverStart(ServerTickEvent.Pre e) { serverFrom = System.nanoTime(); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void serverEnd(ServerTickEvent.Post e) {
        Phase p = phase;
        if (p != null && p.tickCount < p.ticks.length) p.ticks[p.tickCount++] = System.nanoTime() - serverFrom;
    }

    // ------------------------------------------------------------------ 段

    private record Work(long logic, long repaints, long cpu, long logicCpu, long painterCpu, long at) {
        static Work now() {
            long logic = 0, repaints = 0;
            for (SessionContext s : ClientWebManager.sessions()) {
                logic += s.stats().logicFrames();
                repaints += s.stats().repaints();
            }
            long cpu = ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime();
            return new Work(logic, repaints, cpu, ThreadUse.nanos(ThreadUse.LOGIC), ThreadUse.nanos(ThreadUse.PAINTERS), System.nanoTime());
        }
    }

    /** {@code ms} の間を測る。{@code fps} は上限（0 なら上限なし）。{@code finish} なら、毎フレームの終わりに GPU の完了を待つ。 */
    static Reading measure(int fps, long ms, boolean finish) { return read(fps, ms, new Phase(finish, null)); }

    /** 交互に切り替えて測った値: 全体の値と、「あり」の分の CPU・フレームの間隔・20 ms を超えるフレームの割合。 */
    record Alternated(Reading all, PerfDiff cpu, PerfDiff gap, double lateShare) {}

    /** {@link #measure} と同じに測りながら、{@link PerfDiff#BLOCK} フレームごとに {@code each} へ「あり」（true）と「なし」を交互に渡す。 */
    static Alternated alternate(int fps, long ms, Consumer<Boolean> each) {
        Phase p = new Phase(false, each);
        Reading all = read(fps, ms, p);
        CompatCheck.doing(() -> each.accept(true));
        double[] busy = Arrays.stream(p.busy, 0, p.frames).mapToDouble(v -> v / 1e6).toArray(), gaps = Arrays.stream(p.gaps, 0, p.gapCount).mapToDouble(v -> v / 1e6).toArray();
        double[] late = new double[2], frames = new double[2];
        for (int i = 0; i < gaps.length; i++) {
            int at = PerfDiff.on(i) ? 1 : 0;
            frames[at]++;
            if (gaps[i] > 20) late[at]++;
        }
        return new Alternated(all, PerfDiff.of(busy, busy.length), PerfDiff.of(gaps, gaps.length), late[1] / Math.max(1, frames[1]) - late[0] / Math.max(1, frames[0]));
    }

    private static Reading read(int fps, long ms, Phase p) {
        CompatCheck.doing(() -> {
            MC.options.framerateLimit().set(fps == 0 ? 260 : fps);
            MC.getWindow().setFramerateLimit(fps == 0 ? 260 : fps);
        });
        CompatCheck.sleep(load > 0 && !p.finish ? 1500 : 500); // 軽い回の間に落ちた GPU の周波数が戻るまで待つ
        Work from = CompatCheck.on(Work::now);
        phase = p;
        CompatCheck.sleep(ms);
        Work to = CompatCheck.on(() -> {
            phase = null;
            return Work.now();
        });
        var use = ClientViews.usage();
        double seconds = (to.at - from.at) / 1e9;
        long[] busy = sorted(p.busy, p.frames), gaps = sorted(p.gaps, p.gapCount), ticks = sorted(p.ticks, p.tickCount);
        return new Reading(p.frames, seconds, at(busy, 50), at(busy, 95), at(busy, 99), Arrays.stream(gaps).filter(g -> g > 20_000_000).count() / (double) Math.max(1, gaps.length),
                at(gaps, 100), p.events / 1e6 / Math.max(1, p.frames), Arrays.stream(ticks).average().orElse(0) / 1e6, at(ticks, 95),
                at(gaps, 50), p.load / 1e6 / Math.max(1, p.frames), (to.logic - from.logic) / seconds, (to.repaints - from.repaints) / seconds, (to.cpu - from.cpu) / 1e9 / seconds,
                (to.logicCpu - from.logicCpu) / 1e9 / seconds, (to.painterCpu - from.painterCpu) / 1e9 / seconds,
                use == null ? 0 : use.cpuBytes() + use.gpuBytes());
    }

    /** 0.1〜0.6 秒ごとに動いたり休んだりする、ほかの仕事のまね（{@code n} 本。止めるには割り込む）。 */
    static Thread[] others(int n) {
        Thread[] out = new Thread[n];
        for (int i = 0; i < n; i++) {
            Random random = new Random(i);
            out[i] = Thread.ofPlatform().daemon().name("perf-others-" + i).start(() -> {
                while (!Thread.currentThread().isInterrupted()) {
                    for (long to = System.nanoTime() + 100_000_000L + random.nextInt(500_000_000); System.nanoTime() < to; ) Thread.onSpinWait();
                    try {
                        Thread.sleep(100 + random.nextInt(500));
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            });
        }
        return out;
    }

    /** GL の計時が {@code ms} になる四角の数を返す。 */
    static int loadFor(double ms) {
        load = 200;
        double each = measure(0, 1000, true).loadMs() / load;
        load = 0;
        return (int) Math.ceil(ms / each);
    }

    /** 頁を開く間の、最も長いフレームと、描けるまでの時間（ms）。 */
    record Opening(double longest, double shown) {}

    /** {@code sessionId} が null なら（Minecraft の画面）、画面が出るまでを待つ。 */
    static Opening opening(@Nullable String sessionId, Runnable open) {
        CompatCheck.frames(30);
        Phase p = new Phase(false, null);
        shownAt = 0;
        awaited = sessionId;
        phase = p;
        CompatCheck.frames(5);
        long from = System.nanoTime();
        open.run();
        boolean shown = CompatCheck.until(() -> sessionId == null ? MC.screen != null : shownAt != 0, 20_000);
        CompatCheck.sleep(300);
        phase = null;
        awaited = null;
        return new Opening(at(sorted(p.gaps, p.gapCount), 100), !shown ? Double.POSITIVE_INFINITY : sessionId == null ? Double.NaN : (shownAt - from) / 1e6);
    }

    private static long[] sorted(long[] v, int n) {
        long[] s = Arrays.copyOf(v, n);
        Arrays.sort(s);
        return s;
    }

    /** 並べた値の {@code percent} パーセンタイル（ms）。 */
    private static double at(long[] sorted, int percent) {
        return sorted.length == 0 ? 0 : sorted[Math.min(sorted.length - 1, sorted.length * percent / 100)] / 1e6;
    }
}
