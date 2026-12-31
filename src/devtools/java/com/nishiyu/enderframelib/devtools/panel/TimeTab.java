package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.time.FrameSource;
import com.nishiyu.enderframelib.devtools.time.FrameTimes;
import com.nishiyu.enderframelib.devtools.time.PageTimes;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.locale.Language;
import org.jetbrains.annotations.Nullable;

/**
 * 「計測」のタブ（EF13-16・EF13-5）: ゲーム全体の、フレームの間隔と、何に時間が掛かったか。切り替えると、見ているページの分（{@link PageTimeTab}）。出している間だけ
 * 集める。Minecraft のスレッドだけ。
 */
final class TimeTab {
    /** 棒の図の、フレームの数・高さ・一番上の時間（ミリ秒。長いフレームがあれば伸ばす）。 */
    private static final int BARS = 160, HIGH = 48;
    private static final double TOP_MS = 34;
    /** 60 fps に間に合う時間。 */
    private static final double LINE_MS = PageTimes.LINE_MS;
    private static final int GRAPH_MS = 500, OPEN_DEPTH = 3;
    /** この割合を超える処理は、目立たせる。 */
    private static final double HOT = 0.25;
    private static final String KEY = "enderframelib_devtools.time.";

    private final FrameSource source;
    private final Branches<String> tree = new Branches<>();
    private final BiConsumer<String, String> graph;
    final PageTimeTab page = new PageTimeTab();
    /** ゲーム全体でなく、見ているページの分を出すか。 */
    private boolean ofPage;
    private boolean slowest, held;
    private int version = -1;
    private long drawnAt;

    /** @param graph 棒と線の、SVG の path */
    TimeTab(FrameSource source, BiConsumer<String, String> graph) {
        this.source = source;
        this.graph = graph;
    }

    Branches<String> tree() { return ofPage ? page.tree() : tree; }

    /**
     * このタブを出している 1 フレーム。
     *
     * @param target 見ているページ（ゲームの画面を見ていれば null）
     */
    void frame(long time, @Nullable SessionContext target, BiConsumer<String, Object> put) {
        put.accept("time_of_game", !ofPage);
        put.accept("time_of_page", ofPage);
        put.accept("time_has_page", ofPage && target != null);
        put.accept("time_no_page", ofPage && target == null);
        if (ofPage) {
            source.leave();
            put.accept("time_none", false);
            if (target != null) page.frame(target, put);
            else page.none(put);
            return;
        }
        page.leave();
        put.accept("opening", false);
        put.accept("opening_none", false);
        if (held) source.leave();
        else source.run();
        put.accept("time_average", !slowest);
        put.accept("time_slowest", slowest);
        put.accept("time_held", held);
        FrameTimes times = source.times();
        if (time - drawnAt >= GRAPH_MS && !held) {
            drawnAt = time;
            graph(times.lately(BARS));
        }
        boolean fresh = times.version() != version;
        if (!tree.takeChange() && !fresh) return;
        version = times.version();
        FrameTimes.Summary all = times.summary();
        double whole = slowest ? all.worst() : all.frame();
        List<FrameTimes.Part> parts = slowest ? times.slowest() : times.average();
        tree.read(Outline.of(parts, new Shape(whole), tree.open(), (part, depth) -> depth < OPEN_DEPTH && part.ms() >= whole * HOT, null), tree.folds(), null);
        if (parts.isEmpty()) tree.forgetOpen();
        if (fresh) numbers(all, source.around()).forEach(put);
    }

    private static Map<String, Object> numbers(FrameTimes.Summary all, FrameSource.Around around) {
        Map<String, Object> to = new HashMap<>();
        boolean none = all.frame() <= 0;
        to.put("time_none", none);
        to.put("fps", none ? "–" : String.valueOf(Math.round(1000 / all.frame())));
        to.put("frame_ms", none ? "–" : ms(all.frame()));
        to.put("work_ms", none ? "–" : ms(all.work()));
        to.put("slow_ms", none ? "–" : ms(all.slow()));
        to.put("worst_ms", none ? "–" : ms(all.worst()));
        to.put("gpu", none || around.gpuPercent() <= 0 ? "–" : Math.min(100, Math.round(around.gpuPercent())) + "%");
        to.put("server_ms", around.serverTickMs() <= 0 ? "–" : ms(around.serverTickMs()));
        to.put("memory", String.format(Locale.ROOT, "%.1f / %.1f GB", around.memoryUsed() / 1e9, around.memoryMost() / 1e9));
        to.put("collected", around.collectedMs() + " ms");
        to.put("panel_ms", none ? "–" : ms(all.panel()));
        return to;
    }

    static String ms(double ms) { return String.format(Locale.ROOT, ms < 10 ? "%.2f ms" : "%.1f ms", ms); }

    private void graph(double[] lengths) {
        double top = TOP_MS;
        for (double each : lengths) top = Math.max(top, each);
        StringBuilder bars = new StringBuilder();
        for (int i = 0; i < lengths.length; i++) bars.append(String.format(Locale.ROOT, "M%.1f %dV%.1f", BARS - lengths.length + i + 0.5, HIGH, HIGH - Math.max(0.5, lengths[i] / top * HIGH)));
        graph.accept(bars.toString(), String.format(Locale.ROOT, "M0 %.1fH%d", HIGH - LINE_MS / top * HIGH, BARS));
    }

    /** 上のボタン。知らない名前なら何もしない。 */
    void press(String button) {
        switch (button) {
            case "game", "page" -> ofPage = button.equals("page");
            case "average", "slowest" -> {
                slowest = button.equals("slowest");
                tree.forgetOpen(); // 長い処理が違うので、開く所を選び直す
            }
            case "hold" -> {
                if (ofPage) page.hold();
                else held = !held;
            }
            case "clear" -> {
                if (ofPage) page.clear();
                else source.clear();
                held = false;
            }
            default -> { return; }
        }
        version = -1;
    }

    /** タブを離れた。 */
    void leave() {
        source.leave();
        page.leave();
    }

    /** 処理の行: 名前、Minecraft の中での名前、時間と割合。 */
    private record Shape(double whole) implements Outline.Shape<String, FrameTimes.Part> {
        @Override public String key(FrameTimes.Part part) { return part.path(); }

        @Override public List<FrameTimes.Part> inside(FrameTimes.Part part) { return part.inside(); }

        @Override
        public List<Outline.Piece> pieces(FrameTimes.Part part) {
            List<Outline.Piece> pieces = new ArrayList<>();
            String key = KEY + (part.name().isEmpty() ? "rest" : part.name());
            boolean known = Language.getInstance().has(key);
            pieces.add(new Outline.Piece("t", known ? Language.getInstance().getOrDefault(key) : part.name().isEmpty() ? "…" : part.name()));
            if (known && !part.name().isEmpty()) pieces.add(new Outline.Piece("x", " " + part.name()));
            double share = whole <= 0 ? 0 : part.ms() / whole;
            pieces.add(new Outline.Piece(share >= HOT ? "ms hot" : "ms", ms(part.ms()) + String.format(Locale.ROOT, " %3.0f%%", share * 100)));
            return pieces;
        }
    }
}
