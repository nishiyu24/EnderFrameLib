package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.PageLayer;
import com.nishiyu.enderframelib.devtools.page.PageLayers;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.CanvasRenderingContext2D;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.HTMLCanvasElement;
import io.github.bulixengine.web.MouseEvent;
import io.github.bulixengine.web.WheelEvent;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * レイヤーの図（EF13-9）: 要素を、描く順に手前へずらして、斜めから見た形で canvas に描く。ドラッグで回し、右ドラッグで動かし、ホイールで大きさを変える。
 * 平行な投影なので、1 枚は 1 つの行列で描け、奥から順に描けば、手前の物が必ず上に来る。パネルのページの論理の側だけ。
 */
final class DepthView {
    /** 図の上でしたこと。 */
    interface Touched {
        void chosen(ElementHandle at);

        void over(@Nullable ElementHandle at);
    }

    private static final String AT = "depth";
    /** 裏へ回ると、描く順が逆になる。 */
    private static final double STEEPEST = 1.35, FIRST_TURN = .55, FIRST_TILT = .4;
    /** 1 枚の間（ページの長い方の辺に対する割合）。 */
    private static final double GAP = .05;
    /** 押したのか、動かしたのかの境（CSS px）。 */
    private static final int MOVED = 4;

    /** ページの座標（左上が原点）を、深さ {@code z} の面で canvas の座標にする行列。 */
    private record Plane(double a, double b, double d, double e, double f) {
        double x(double x) { return a * x + e; }

        double y(double x, double y) { return b * x + d * y + f; }

        /** canvas の点の、この面の上の場所。 */
        double backX(double atX) { return (atX - e) / a; }

        double backY(double atX, double atY) { return (atY - f - b * backX(atX)) / d; }
    }

    private final Touched touched;
    private @Nullable Document document;
    private @Nullable HTMLCanvasElement canvas;
    private @Nullable PageLayers layers;
    private @Nullable ElementHandle chosen, pointed;
    private double turn = FIRST_TURN, tilt = FIRST_TILT, zoom = 1, movedX, movedY;
    /** 押している間の、押したボタン（でなければ -1）と、動いた長さ。 */
    private int held = -1;
    private double lastX, lastY, moved;
    private double pointerX, pointerY;
    private int width, height;
    private double density = 1;

    DepthView(Touched touched) { this.touched = touched; }

    /** 1 フレームごと。何も替わっていなければ、描き直さない。 */
    void show(Document in, @Nullable PageLayers next, @Nullable ElementHandle chosen) {
        if (in != document) {
            document = in;
            canvas = (HTMLCanvasElement) in.getElementById(AT);
            layers = null;
            width = 0;
            listen(in);
        }
        boolean sized = size();
        if (!sized && next == layers && Objects.equals(chosen, this.chosen)) return;
        layers = next;
        this.chosen = chosen;
        draw();
    }

    /** 初めの向きに戻す。 */
    void reset() {
        turn = FIRST_TURN;
        tilt = FIRST_TILT;
        zoom = 1;
        movedX = movedY = 0;
        draw();
    }

    private boolean size() {
        double density = Math.max(1, document.getDefaultView().getDevicePixelRatio());
        if (canvas.getClientWidth() == width && canvas.getClientHeight() == height && density == this.density) return false;
        width = canvas.getClientWidth();
        height = canvas.getClientHeight();
        this.density = density;
        canvas.setWidth(Math.max(1, (int) Math.round(width * density)));
        canvas.setHeight(Math.max(1, (int) Math.round(height * density)));
        return true;
    }

    // ------------------------------------------------------------------ 入力

    private void listen(Document in) {
        canvas.addEventListener("mousedown", e -> {
            MouseEvent at = (MouseEvent) e;
            held = at.getButton();
            moved = 0;
            move(at);
            e.preventDefault();
        });
        in.addEventListener("mousemove", e -> { if (held >= 0) drag((MouseEvent) e); });
        in.addEventListener("mouseup", this::released);
        canvas.addEventListener("mousemove", e -> { if (held < 0) point((MouseEvent) e); });
        canvas.addEventListener("mouseleave", e -> { if (held < 0) over(null); });
        canvas.addEventListener("contextmenu", Event::preventDefault);
        canvas.addEventListener("wheel", e -> {
            WheelEvent wheel = (WheelEvent) e;
            move(wheel);
            double next = Math.clamp(zoom * Math.pow(1.003, -wheel.getDeltaY()), .2, 12), by = next / zoom;
            movedX = pointerX - width / 2.0 - (pointerX - width / 2.0 - movedX) * by; // 指している所を動かさない
            movedY = pointerY - height / 2.0 - (pointerY - height / 2.0 - movedY) * by;
            zoom = next;
            e.preventDefault();
            draw();
        });
    }

    private void move(MouseEvent at) {
        DOMRect box = canvas.getBoundingClientRect();
        lastX = pointerX;
        lastY = pointerY;
        pointerX = at.getClientX() - box.getX();
        pointerY = at.getClientY() - box.getY();
    }

    private void drag(MouseEvent at) {
        move(at);
        double dx = pointerX - lastX, dy = pointerY - lastY;
        moved += Math.abs(dx) + Math.abs(dy);
        if (moved < MOVED) return;
        if (held == 0) {
            turn = Math.clamp(turn + dx * .008, -STEEPEST, STEEPEST);
            tilt = Math.clamp(tilt - dy * .008, -STEEPEST, STEEPEST);
        } else {
            movedX += dx;
            movedY += dy;
        }
        draw();
    }

    private void released(Event e) {
        if (held < 0) return;
        drag((MouseEvent) e); // 動きの知らせは間引かれるので、離した所までの分が残っている
        boolean pressed = held == 0 && moved < MOVED;
        held = -1;
        PageLayer at = pressed ? at(pointerX, pointerY) : null;
        if (at != null) touched.chosen(at.at());
    }

    private void point(MouseEvent at) {
        move(at);
        PageLayer layer = at(pointerX, pointerY);
        over(layer == null ? null : layer.at());
    }

    private void over(@Nullable ElementHandle at) {
        if (Objects.equals(at, pointed)) return;
        pointed = at;
        touched.over(at);
        draw();
    }

    // ------------------------------------------------------------------ 形

    /** 深さ {@code depth} の面。 */
    private Plane plane(int depth) {
        double most = Math.max(1, Math.max(layers.width(), layers.height())), z = (depth - layers.deepest() / 2.0) * GAP * most;
        double fits = .82 * Math.min(width / (layers.width() + GAP * most * layers.deepest() * .6 + 1), height / (layers.height() + GAP * most * layers.deepest() * .4 + 1)) * zoom;
        double a = fits * Math.cos(turn), b = fits * Math.sin(turn) * Math.sin(tilt), d = fits * Math.cos(tilt);
        double midX = layers.width() / 2.0, midY = layers.height() / 2.0;
        return new Plane(a, b, d, width / 2.0 + movedX + fits * z * Math.sin(turn) - a * midX, height / 2.0 + movedY - fits * z * Math.cos(turn) * Math.sin(tilt) - b * midX - d * midY);
    }

    /** 1 枚の、図の中での真ん中（試験）。 */
    double[] middle(ElementHandle of) {
        PageLayer at = layers.layers().stream().filter(each -> each.at().equals(of)).findFirst().orElseThrow();
        double x = at.x() + at.width() / 2, y = at.y() + at.height() / 2;
        return new double[] {plane(at.depth()).x(x), plane(at.depth()).y(x, y)};
    }

    /** 点にある、一番手前の 1 枚。 */
    private @Nullable PageLayer at(double x, double y) {
        if (layers == null) return null;
        for (PageLayer each : layers.layers().reversed()) {
            Plane plane = plane(each.depth());
            double inX = plane.backX(x) - each.x(), inY = plane.backY(x, y) - each.y();
            if (inX >= 0 && inY >= 0 && inX < each.width() && inY < each.height()) return each;
        }
        return null;
    }

    // ------------------------------------------------------------------ 描く

    private void draw() {
        if (canvas == null || !(canvas.getContext("2d") instanceof CanvasRenderingContext2D to)) return;
        to.reset();
        if (layers == null || width == 0) return;
        Plane floor = plane(0);
        to.setTransform(floor.a * density, floor.b * density, 0, floor.d * density, floor.e * density, floor.f * density);
        to.setStrokeStyle("#4a5864"); // ページの大きさ（html と body が、それより小さいこともある）
        to.setLineWidth(1 / floor.d);
        to.strokeRect(0, 0, layers.width(), layers.height());
        PageLayer named = null;
        for (PageLayer each : layers.layers()) {
            Plane plane = plane(each.depth());
            to.setTransform(plane.a * density, plane.b * density, 0, plane.d * density, plane.e * density, plane.f * density);
            boolean on = each.at().equals(chosen), under = each.at().equals(pointed);
            layer(to, each, on, under, 1 / plane.d);
            if (under || on && named == null) named = each;
        }
        to.setTransform(density, 0, 0, density, 0, 0);
        to.setFont("11px sans-serif");
        to.setTextBaseline("middle");
        for (PageLayer each : layers.layers()) {
            Plane plane = plane(each.depth());
            if (!each.zIndex().isEmpty()) label(to, "z " + each.zIndex(), plane.x(each.x()), plane.y(each.x(), each.y()), "#ffb36b");
        }
        if (named != null) label(to, named.name() + "  " + Math.round(named.width()) + " × " + Math.round(named.height()), 6, height - 10, named.at().equals(chosen) ? "#35c9a5" : "#6cc7ff");
    }

    /** @param px 画面の 1 px の、ページでの長さ */
    private static void layer(CanvasRenderingContext2D to, PageLayer each, boolean on, boolean under, double px) {
        to.setGlobalAlpha(each.back().isEmpty() ? 1 : .8);
        to.setFillStyle(each.back().isEmpty() ? "rgba(140,180,210,.05)" : each.back());
        to.fillRect(each.x(), each.y(), each.width(), each.height());
        to.setGlobalAlpha(1);
        if (!each.text().isEmpty()) {
            to.save();
            to.beginPath();
            to.rect(each.x(), each.y(), each.width(), each.height());
            to.clip();
            to.setFillStyle(each.color());
            to.setFont(each.font());
            to.setTextBaseline("middle");
            to.fillText(each.text(), each.x() + 2, each.y() + each.height() / 2);
            to.restore();
        }
        if (on || under) {
            to.setFillStyle(on ? "rgba(53,201,165,.35)" : "rgba(108,199,255,.3)");
            to.fillRect(each.x(), each.y(), each.width(), each.height());
        }
        to.setLineWidth(px * (on || under ? 2 : 1));
        to.setStrokeStyle(on ? "#35c9a5" : under ? "#6cc7ff" : each.context() ? "#ffb36b" : "rgba(143,161,176,.7)");
        to.strokeRect(each.x(), each.y(), each.width(), each.height());
    }

    private static void label(CanvasRenderingContext2D to, String text, double x, double y, String color) {
        double wide = to.measureText(text).getWidth();
        to.setFillStyle("rgba(20,24,29,.9)");
        to.fillRect(x, y - 7, wide + 6, 14);
        to.setFillStyle(color);
        to.fillText(text, x + 3, y);
    }
}
