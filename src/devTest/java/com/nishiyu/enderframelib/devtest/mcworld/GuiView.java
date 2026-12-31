package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/** 中のワールドの HUD と画面をページに出す: Minecraft のスレッドで {@link InnerGui} に描かせ、変わったときだけ論理の側で {@link Board} に並べる。 */
final class GuiView implements AutoCloseable {
    /** 中の窓がページに占める所（画素。左上は画素の間にもなる）。 */
    record Place(double left, double top, int width, int height) {
        /** 要素の場所（CSS px）を、1px が {@code dpr} 画素のページの画素に直す。文書は映す所より 1px 広いことがあるので、ページの内に収める。 */
        static Place of(double left, double top, double width, double height, double dpr, int sheetW, int sheetH) {
            double l = left * dpr, t = top * dpr;
            return new Place(l, t, Math.max(1, (int) Math.min(width * dpr + 1e-3, sheetW - Math.round(l))), Math.max(1, (int) Math.min(height * dpr + 1e-3, sheetH - Math.round(t))));
        }

        /** ページの画素を、窓の左上からの画素へ。描く物と同じく、左上を画素の境目へ寄せて数える。 */
        double x(double sheet) { return sheet - Math.round(left); }

        double y(double sheet) { return sheet - Math.round(top); }

        boolean has(double x, double y) { return x >= 0 && y >= 0 && x < width && y < height; }
    }

    /** ページに出す物と、そのときのページの大きさ。{@code measure} なら、中の窓を測り直す。 */
    private record Page(InnerGui.Drawn drawn, int width, int height, boolean measure) { }

    /** ページの大きさが変わった後、文書の大きさが追い付くまで並べ直しを続けるフレーム。 */
    private static final int CATCH_UP = 60;

    private final InnerClient client;
    private final Sheet sheet;
    private final Supplier<Document> page;
    private final Stamps stamps;
    private final AtomicReference<Page> next = new AtomicReference<>();
    @Nullable
    private Page last;
    private volatile Place place;
    private volatile boolean closed;
    private int turning = CATCH_UP;
    private long nanos, sheets;

    // 論理の側だけ
    @Nullable
    private Board<Element> sight, hud, desk;
    private double unit;
    @Nullable
    private Place shown;
    private volatile int size;

    /**
     * @param page 要素 {@code world}（中の窓）と、同じ所に重なる {@code sight}・{@code hud}・{@code desk} のあるページ
     * @param part 測り終えるまでの、中の窓の場所
     */
    GuiView(InnerClient client, Sheet sheet, Supplier<Document> page, Album album, Part part) {
        this.client = client;
        this.sheet = sheet;
        this.page = page;
        this.stamps = new Stamps(album);
        this.place = new Place(part.left() * sheet.width(), part.top() * sheet.height(), part.across(sheet.width()), part.pixels(sheet.height()));
    }

    Place place() { return place; }

    /** 1 フレーム（Minecraft のスレッド）。 */
    void frame() {
        long t0 = System.nanoTime();
        Place at = place;
        client.gui().size(at.width, at.height);
        stamps.begin();
        InnerGui.Drawn drawn = client.paint(stamps);
        if (drawn != null) {
            if (last != null && (last.width != sheet.width() || last.height != sheet.height())) turning = CATCH_UP;
            Page now = new Page(drawn, sheet.width(), sheet.height(), turning > 0);
            if (turning > 0) turning--;
            if (!now.equals(last)) {
                last = now;
                sheets++;
                if (next.getAndSet(now) == null) sheet.execute(this::show);
            }
        }
        nanos += System.nanoTime() - t0;
    }

    private void show() {
        Page now = next.getAndSet(null);
        if (now == null || closed) return;
        Document doc = page.get();
        if (now.measure) {
            DOMRect r = doc.getElementById("world").getBoundingClientRect();
            double dpr = doc.getDefaultView().getDevicePixelRatio();
            Place at = Place.of(r.getLeft(), r.getTop(), r.getWidth(), r.getHeight(), dpr, now.width, now.height);
            if (r.getWidth() > 0 && (!at.equals(shown) || unit != 1 / dpr)) {
                shown = place = at;
                unit = 1 / dpr;
                sight = board(doc.getElementById("sight"));
                hud = board(doc.getElementById("hud"));
                desk = board(doc.getElementById("desk"));
            }
        }
        if (hud == null) return;
        sight.show(now.drawn.sight());
        hud.show(now.drawn.hud());
        desk.show(now.drawn.screen());
        size = sight.size() + hud.size() + desk.size();
    }

    /** 中の窓の左上が画素の間にあるときは、画素の境目へ寄せる（絵も文字も等倍で貼るので、ずれるとにじむ）。 */
    private Board<Element> board(Element root) {
        root.setTextContent("");
        root.setAttribute("style", "left:" + Mark.px((float) (Math.round(shown.left) - shown.left), (float) unit) + ";top:" + Mark.px((float) (Math.round(shown.top) - shown.top), (float) unit));
        return Board.on(root, (float) unit);
    }

    /** ここまでに描画のスレッドで使った時間（ns）。 */
    long nanos() { return nanos; }

    /** 量（試し）。 */
    String counts() { return "要素 " + size + "、並べ直し " + sheets + "、" + stamps.counts(); }

    @Override
    public void close() {
        closed = true;
        stamps.close();
    }
}
