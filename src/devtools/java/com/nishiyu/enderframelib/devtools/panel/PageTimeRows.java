package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.WorkPart;
import com.nishiyu.enderframelib.devtools.time.PageStage;
import com.nishiyu.enderframelib.devtools.time.PageTimes;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.locale.Language;

/** ページの時間（{@link PageTimes}）を、木の行と、図の帯にする（EF13-5）。 */
final class PageTimeRows implements Outline.Shape<String, PageTimeRows.Row> {
    static final PageTimeRows SHAPE = new PageTimeRows();
    private static final String KEY = "enderframelib_devtools.time.page.";
    /** 帯の切れの数の上限（多ければ、長い物だけを並べる）。 */
    private static final int MOST_SPANS = 200;
    /** これより狭い切れは、見えないので並べない（帯の幅に対する %）。 */
    private static final double THINNEST = 0.05;
    /** これより広い切れは、隣との間を空ける（同じく %）。 */
    private static final double WIDE = 1;

    record Row(String key, List<Outline.Piece> pieces, List<Row> inside) {}

    private PageTimeRows() {}

    @Override public String key(Row row) { return row.key; }

    @Override public List<Row> inside(Row row) { return row.inside; }

    @Override public List<Outline.Piece> pieces(Row row) { return row.pieces; }

    static List<Row> of(PageTimes times) {
        List<Row> rows = new ArrayList<>();
        PageTimes.Opening opening = times.opening();
        if (opening != null) {
            List<Row> inside = stages("open", opening.stages(), opening.ms());
            for (int i = 0; i < opening.images().size(); i++) {
                PageTimes.Arrival image = opening.images().get(i);
                inside.add(new Row("open/image/" + i, List.of(new Outline.Piece("k c-image", "◆ "), new Outline.Piece("v", text("image") + " "), new Outline.Piece("x", image.image()), new Outline.Piece("ms", "+" + TimeTab.ms(image.at()))), List.of()));
            }
            rows.add(row("open", text(opening.shown() ? "open" : "built"), "", TimeTab.ms(opening.ms()), inside));
        }
        for (PageTimes.Lane lane : times.lanes()) {
            rows.add(row(lane.part().name(), text(name(lane.part())), " × " + lane.count(), text("each") + " " + TimeTab.ms(lane.ms()) + " · " + text("most") + " " + TimeTab.ms(lane.most()), stages(lane.part().name(), lane.stages(), lane.ms())));
        }
        if (times.gpu().count() > 0) rows.add(row("gpu", "GPU", " × " + times.gpu().count(), text("each") + " " + TimeTab.ms(times.gpu().ms()), List.of()));
        if (times.slowAll() == 0) return rows;
        List<Row> slow = new ArrayList<>();
        for (int i = 0; i < times.slow().size(); i++) {
            PageTimes.Slow each = times.slow().get(i);
            slow.add(row("slow/" + i, text(name(each.part())), "", TimeTab.ms(each.ms()), stages("slow/" + i, each.stages(), each.ms())));
        }
        rows.add(row("slow", text("slow"), " × " + times.slowAll(), "", slow));
        return rows;
    }

    private static Row row(String key, String name, String count, String ms, List<Row> inside) {
        return new Row(key, List.of(new Outline.Piece("t", name), new Outline.Piece("x", count), new Outline.Piece("ms", ms)), inside);
    }

    /** 段の行。一番長い段を目立たせる。 */
    private static List<Row> stages(String at, List<PageTimes.Stage> stages, double whole) {
        PageTimes.Stage longest = PageTimes.longest(stages);
        List<Row> rows = new ArrayList<>();
        for (PageTimes.Stage each : stages) {
            String key = at + "/" + each.stage();
            List<Row> names = new ArrayList<>();
            for (Map.Entry<String, Double> name : each.names().entrySet()) {
                names.add(new Row(key + "/" + name.getKey(), List.of(new Outline.Piece("x", name.getKey()), new Outline.Piece("ms", share(name.getValue(), whole))), List.of()));
            }
            rows.add(new Row(key, List.of(new Outline.Piece("k c-" + each.stage().key(), "■ "), new Outline.Piece("v", stage(each.stage())), new Outline.Piece(each == longest ? "ms hot" : "ms", share(each.ms(), whole))), names));
        }
        return rows;
    }

    private static String share(double ms, double whole) { return TimeTab.ms(ms) + String.format(Locale.ROOT, " %3.0f%%", whole <= 0 ? 0 : ms / whole * 100); }

    private static String name(WorkPart part) { return part == WorkPart.FRAME ? "frame" : part == WorkPart.DRAW ? "draws" : "jobs"; }

    static String stage(PageStage stage) { return text(stage.key()); }

    private static String text(String key) { return Language.getInstance().getOrDefault(KEY + key); }

    /** 帯の切れ（{@code panel.html} の {@code strip}）: 見た目・左・幅（%）・指したときの字。絵が出た後に届いた画像があれば、その時刻まで伸ばす。 */
    static List<Map<String, String>> strip(PageTimes.Opening opening) {
        double whole = whole(opening);
        PageTimes.Stage longest = PageTimes.longest(opening.stages());
        List<PageTimes.Span> spans = opening.spans();
        double least = spans.size() <= MOST_SPANS ? 0 : spans.stream().mapToDouble(PageTimes.Span::ms).sorted().skip(spans.size() - MOST_SPANS).findFirst().orElse(0);
        List<Map<String, String>> strip = new ArrayList<>();
        for (PageTimes.Span each : spans) {
            double wide = each.ms() / whole * 100;
            if (each.ms() < least || wide < THINNEST) continue;
            strip.add(piece("s c-" + each.stage().key() + (longest != null && each.stage() == longest.stage() ? " longest" : "") + (wide < WIDE ? "" : " wide"), each.from() / whole * 100, wide, stage(each.stage()) + " " + TimeTab.ms(each.ms())));
        }
        if (whole > opening.ms()) strip.add(piece("end", opening.ms() / whole * 100, 0, text("open") + " " + TimeTab.ms(opening.ms())));
        opening.images().stream().limit(MOST_SPANS).forEach(each -> strip.add(piece("image", each.at() / whole * 100, 0, each.image() + " +" + TimeTab.ms(each.at()))));
        return strip;
    }

    /** 帯の右の端の時刻。 */
    static double whole(PageTimes.Opening opening) { return Math.max(opening.ms(), opening.images().stream().mapToDouble(PageTimes.Arrival::at).max().orElse(0)); }

    private static Map<String, String> piece(String look, double left, double wide, String tip) {
        return Map.of("look", look, "left", String.format(Locale.ROOT, "%.2f", left), "wide", String.format(Locale.ROOT, "%.2f", wide), "tip", tip);
    }
}
