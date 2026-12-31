package com.nishiyu.enderframelib.devtools.time;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.ToLongFunction;

/**
 * 続くフレームの時間をまとめる: 1 秒ごとの平均の内訳と、集め始めてから一番遅かったフレームの内訳（EF13-16）。Minecraft のスレッドだけ。
 */
public final class FrameTimes {
    /** 間隔を覚えておくフレームの数。 */
    static final int KEPT = 600;
    /** 集め始めてから捨てるフレームの数（パネルを開く分などが混ざる）。 */
    static final int FIRST = 5;
    private static final long PUBLISH_NS = 1_000_000_000L;
    /** これより短い処理は並べない（ミリ秒）。 */
    private static final double LEAST_MS = 0.005;

    /**
     * 処理 1 つの時間。
     *
     * @param path   外の処理からの名前（{@code /render/gameRenderer}）。名前の無い残りは {@code …/}
     * @param name   処理の名前（名前の無い残りは空）
     * @param ms     中の処理も入れた時間
     * @param inside 中の処理（長い順）
     */
    public record Part(String path, String name, double ms, List<Part> inside) {}

    /**
     * まとめた時間（ミリ秒）。
     *
     * @param frame 1 フレームの間隔（平均の逆数が FPS）
     * @param work  そのうち、CPU が働いていた時間
     * @param slow  遅い方から 1% の所のフレームの間隔
     * @param worst 集め始めてから一番長い間隔
     * @param panel パネル自身の時間（ほかの数には入れていない）
     */
    public record Summary(double frame, double work, double slow, double worst, double panel) {}

    private final LongSupplier clock;
    private final FrameSections sections;
    private final long[] lengths = new long[KEPT];
    private int kept, skipped;
    private long since, all, work, panel, longest;
    private int frames;
    private Summary summary = new Summary(0, 0, 0, 0, 0);
    private List<Part> average = List.of(), slowest = List.of();
    private int version;

    public FrameTimes() { this(System::nanoTime); }

    /** @param clock 今の時刻（ナノ秒） */
    public FrameTimes(LongSupplier clock) {
        this.clock = clock;
        sections = new FrameSections(clock, this::ended);
    }

    public FrameSections sections() { return sections; }

    /** 集めた分を捨てて、初めから。 */
    public void clear() {
        sections.clear();
        kept = skipped = frames = 0;
        all = work = panel = longest = 0;
        since = clock.getAsLong();
        summary = new Summary(0, 0, 0, 0, 0);
        average = slowest = List.of();
        version++;
    }

    /** まとめが新しくなるたびに替わる数。 */
    public int version() { return version; }

    public Summary summary() { return summary; }

    /** 直近の 1 秒の平均の内訳（長い順）。 */
    public List<Part> average() { return average; }

    /** 一番遅かったフレームの内訳（長い順）。 */
    public List<Part> slowest() { return slowest; }

    /** 直近のフレームの間隔（ミリ秒。古い順に、{@code most} 個まで）。 */
    public double[] lately(int most) {
        int n = Math.min(most, Math.min(kept, KEPT));
        double[] got = new double[n];
        for (int i = 0; i < n; i++) got[i] = lengths[(kept - n + i) % KEPT] / 1e6;
        return got;
    }

    private void ended() {
        FrameSections.Frame frame = sections.last();
        FrameSections.Section root = sections.root();
        if (skipped < FIRST) {
            skipped++;
            since = clock.getAsLong();
            FrameSections.each(root, each -> each.now = 0);
            return;
        }
        lengths[kept++ % KEPT] = frame.all();
        frames++;
        all += frame.all();
        work += frame.work();
        panel += frame.panel();
        boolean slower = frame.all() > longest;
        if (slower) longest = frame.all();
        FrameSections.each(root, each -> {
            each.sum += each.now;
            if (slower) each.worst = each.now;
            each.now = 0;
        });
        if (clock.getAsLong() - since >= PUBLISH_NS) publish(root);
    }

    private void publish(FrameSections.Section root) {
        since = clock.getAsLong();
        double n = frames * 1e6;
        average = parts(root, each -> each.sum, n);
        slowest = parts(root, each -> each.worst, 1e6);
        FrameSections.each(root, each -> each.sum = 0);
        long[] sorted = Arrays.copyOf(lengths, Math.min(kept, KEPT));
        Arrays.sort(sorted);
        summary = new Summary(all / n, work / n, sorted[(sorted.length - 1) * 99 / 100] / 1e6, longest / 1e6, panel / n);
        frames = 0;
        all = work = panel = 0;
        version++;
    }

    private static List<Part> parts(FrameSections.Section of, ToLongFunction<FrameSections.Section> time, double divide) {
        List<Part> parts = new ArrayList<>();
        double named = 0;
        for (FrameSections.Section each : of.inside.values()) {
            double ms = time.applyAsLong(each) / divide;
            named += ms;
            if (ms >= LEAST_MS) parts.add(new Part(each.path, each.name, ms, parts(each, time, divide)));
        }
        if (parts.isEmpty()) return List.of();
        parts.sort(Comparator.comparingDouble(Part::ms).reversed());
        double rest = time.applyAsLong(of) / divide - named;
        if (rest >= LEAST_MS) parts.add(new Part(of.path + "/", "", rest, List.of()));
        return List.copyOf(parts);
    }
}
