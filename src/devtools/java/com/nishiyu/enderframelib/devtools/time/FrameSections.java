package com.nishiyu.enderframelib.devtools.time;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.util.profiling.metrics.MetricCategory;

/**
 * Minecraft とほかの MOD が処理の前後で呼ぶ口（{@code push}・{@code pop}）を受けて、1 フレームの時間を、処理の名前の木に足す（EF13-16）。パネル自身の
 * 分は、{@link #aside} と {@link #back} の間として、どの処理からも除く。Minecraft のスレッドだけ。
 */
public final class FrameSections implements ProfilerFiller {
    /** 何もせず、次のフレームの時刻を待つ処理（描く回数の上限、垂直同期）。 */
    private static final List<String> WAITS = List.of("updateDisplay", "yield", "swapBuffers", "present", "frameLimiter");

    /** 処理 1 つ。 */
    static final class Section {
        final String name, path;
        final Map<String, Section> inside = new LinkedHashMap<>();
        private long started;
        /** 今のフレームの分、続きのフレームの合計、一番遅かったフレームの分（ナノ秒）。 */
        long now, sum, worst;

        Section(Section outer, String name) {
            this.name = name;
            path = outer == null ? "" : outer.path + "/" + name;
        }
    }

    /**
     * 終わったフレーム。
     *
     * @param all   前のフレームの終わりからの時間（ナノ秒。パネルの分は除く）
     * @param idle  そのうち、待っていた時間
     * @param panel パネル自身の時間
     */
    record Frame(long all, long idle, long panel) {
        long work() { return Math.max(0, all - idle); }
    }

    private final LongSupplier clock;
    private final Runnable ended;
    private final List<Section> stack = new ArrayList<>();
    private Section root = new Section(null, "");
    private long lastEnd, asideFrom, aside, idle;
    private Frame last = new Frame(0, 0, 0);

    /** @param ended フレームが 1 つ終わるたびに呼ぶ */
    FrameSections(LongSupplier clock, Runnable ended) {
        this.clock = clock;
        this.ended = ended;
    }

    Section root() { return root; }

    Frame last() { return last; }

    /** 集めた分を捨てる。 */
    void clear() {
        root = new Section(null, "");
        stack.clear();
    }

    @Override
    public void startTick() {
        stack.clear();
        aside = idle = asideFrom = 0;
        root.started = clock.getAsLong();
        if (lastEnd == 0) lastEnd = root.started;
        stack.add(root);
    }

    @Override
    public void endTick() {
        long end = clock.getAsLong();
        stack.clear();
        root.now = end - root.started - aside;
        last = new Frame(end - lastEnd - aside, idle, aside);
        lastEnd = end;
        ended.run();
    }

    /** ここから {@link #back} までは、数えない。 */
    public void aside() { asideFrom = clock.getAsLong(); }

    public void back() {
        if (asideFrom == 0) return;
        long out = clock.getAsLong() - asideFrom;
        asideFrom = 0;
        aside += out;
        for (int i = 1; i < stack.size(); i++) stack.get(i).started += out;
    }

    @Override
    public void push(String name) {
        if (stack.isEmpty() || asideFrom != 0) return; // フレームの外
        Section at = stack.getLast().inside.get(name);
        if (at == null) stack.getLast().inside.put(name, at = new Section(stack.getLast(), name));
        at.started = clock.getAsLong();
        stack.add(at);
    }

    @Override public void push(Supplier<String> name) { push(name.get()); }

    @Override
    public void pop() {
        if (stack.size() < 2 || asideFrom != 0) return; // 名前を付けずに終わった処理
        Section at = stack.removeLast();
        long took = clock.getAsLong() - at.started;
        at.now += took;
        if (WAITS.contains(at.name)) idle += took;
    }

    @Override
    public void popPush(String name) {
        pop();
        push(name);
    }

    @Override public void popPush(Supplier<String> name) { popPush(name.get()); }

    /** 全ての処理（{@code from} の中、深い所まで）。 */
    static void each(Section from, Consumer<Section> run) {
        run.accept(from);
        for (Section each : from.inside.values()) each(each, run);
    }

    @Override public void markForCharting(MetricCategory category) {}

    @Override public void incrementCounter(String counterName, int increment) {}

    @Override public void incrementCounter(Supplier<String> counterNameSupplier, int increment) {}
}
