package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.CanvasRenderingContext2D;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLCanvasElement;
import java.util.Locale;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * 画面の {@code <canvas id="...">} へ描く口（M6f-7G-2）。画素と描く文脈はエンジンの標準の {@code <canvas>}（公開の
 * {@link CanvasRenderingContext2D}）が持ち、ここはセッションの論理の側へ描く仕事を渡すだけ（どのスレッドから呼んでもよい。順に動く）。
 * 矢印・スパークライン・ノード間の曲線のような補助は標準の文脈の上の薄い関数。色は直の ARGB。座標は canvas の画素。
 *
 * <p>描いた中身は要素のもので、文書を替えれば消える（以前はセッションが id ごとの画素を文書と別に持ち、描画の橋が毎フレーム画像の口へ
 * 渡していた）。要素がまだ無い・canvas でない間の描画は捨てる。文字はビューの書体で測って描く（Minecraft の書体は字形の輪郭を持たないので
 * 描かない）。</p>
 */
public final class Canvas2DContext {
    /** 補助の文字の基準の高さ（{@code scale} 1 のとき）。 */
    private static final float TEXT_PX = 9f;

    /** 描く先（無ければ何も描かない）。 */
    private final @Nullable SessionContext session;
    private final String canvasId;

    private Canvas2DContext(@Nullable SessionContext session, String canvasId) {
        this.session = session;
        this.canvasId = canvasId;
    }

    /** セッション {@code sessionId} の {@code <canvas id=canvasId>}（末尾の {@code _canvas} は除く）へ描く口。閉じていれば何も描かない。 */
    public static Canvas2DContext getOrCreate(String sessionId, String canvasId) {
        return of(ClientWebManager.getSession(sessionId), canvasId);
    }

    /** セッション {@code session} の canvas へ描く口。 */
    public static Canvas2DContext of(@Nullable SessionContext session, String canvasId) {
        return new Canvas2DContext(session, stripCanvasSuffix(canvasId));
    }

    private static String stripCanvasSuffix(String id) {
        return (id != null && id.endsWith("_canvas")) ? id.substring(0, id.length() - 7) : id;
    }

    /** 論理の側で標準の 2D の文脈に描く（要素が無い・canvas でなければ何もしない）。 */
    public Canvas2DContext draw(Consumer<? super CanvasRenderingContext2D> painter) {
        if (session != null) session.onLogic(() -> {
            CanvasRenderingContext2D c = context2d();
            if (c != null) painter.accept(c);
        });
        return this;
    }

    /** 今の文書の要素の 2D の文脈（論理の側のスレッドから。無ければ null）。 */
    public @Nullable CanvasRenderingContext2D context2d() {
        Element el = session != null ? session.element(canvasId) : null;
        return el instanceof HTMLCanvasElement canvas ? canvas.getContext("2d") : null;
    }

    /** ビットマップの大きさを変える（{@code width}・{@code height} 属性を書く。中身は消える）。 */
    public Canvas2DContext resize(int width, int height) {
        if (session != null) session.onLogic(() -> {
            if (session.element(canvasId) instanceof HTMLCanvasElement canvas) {
                canvas.setWidth(width);
                canvas.setHeight(height);
            }
        });
        return this;
    }

    public Canvas2DContext clear() {
        return draw(c -> {
            c.save();
            c.resetTransform();
            c.clearRect(0, 0, c.getCanvas().getWidth(), c.getCanvas().getHeight());
            c.restore();
        });
    }

    public Canvas2DContext fillRect(float x, float y, float w, float h, int argbColor) {
        if (w <= 0f || h <= 0f || !Float.isFinite(x) || !Float.isFinite(y)) return this;
        return draw(c -> {
            c.save();
            c.setFillStyle(css(argbColor));
            c.fillRect(x, y, w, h);
            c.restore();
        });
    }

    public Canvas2DContext fillRoundedRect(float x, float y, float w, float h, float radius, int argbColor) {
        if (w <= 0f || h <= 0f || !Float.isFinite(x) || !Float.isFinite(y)) return this;
        return draw(c -> {
            c.save();
            c.setFillStyle(css(argbColor));
            c.beginPath();
            c.roundRect(x, y, w, h, Math.max(0f, radius));
            c.fill();
            c.restore();
        });
    }

    public Canvas2DContext drawLine(float x1, float y1, float x2, float y2, float thickness, int argbColor) {
        if (thickness <= 0f || !finite(x1, y1, x2, y2)) return this;
        return draw(c -> line(c, x1, y1, x2, y2, thickness, argbColor));
    }

    public Canvas2DContext drawBezier(float x1, float y1, float cx1, float cy1, float cx2, float cy2, float x2, float y2, float thickness, int argbColor) {
        if (thickness <= 0f) return this;
        return draw(c -> {
            c.save();
            stroke(c, thickness, argbColor);
            c.beginPath();
            c.moveTo(x1, y1);
            c.bezierCurveTo(cx1, cy1, cx2, cy2, x2, y2);
            c.stroke();
            c.restore();
        });
    }

    public Canvas2DContext drawNodeLink(float x1, float y1, float x2, float y2, float thickness, int argbColor) {
        float curvature = Math.max(30.0f, Math.abs(x2 - x1) * 0.5f);
        return drawBezier(x1, y1, x1 + curvature, y1, x2 - curvature, y2, x2, y2, thickness, argbColor);
    }

    public Canvas2DContext drawArrow(float x1, float y1, float x2, float y2, float thickness, float headSize, int argbColor) {
        if (thickness <= 0f || !finite(x1, y1, x2, y2)) return this;
        return draw(c -> {
            line(c, x1, y1, x2, y2, thickness, argbColor);
            float dx = x2 - x1, dy = y2 - y1;
            if (Math.sqrt(dx * dx + dy * dy) <= 0.001f || headSize <= 0f) return;
            double angle = Math.atan2(dy, dx), wing = Math.toRadians(28.0);
            line(c, x2, y2, (float) (x2 - headSize * Math.cos(angle - wing)), (float) (y2 - headSize * Math.sin(angle - wing)), thickness, argbColor);
            line(c, x2, y2, (float) (x2 - headSize * Math.cos(angle + wing)), (float) (y2 - headSize * Math.sin(angle + wing)), thickness, argbColor);
        });
    }

    public Canvas2DContext drawSparkline(float[] normalizedValues, float areaX, float areaY, float areaW, float areaH, float thickness, int lineColor, int fillColor) {
        if (normalizedValues == null || normalizedValues.length < 2 || areaW <= 0f || areaH <= 0f) return this;
        float[] values = normalizedValues.clone();
        return draw(c -> {
            c.save();
            if ((fillColor >>> 24) > 0) {
                sparkPath(c, values, areaX, areaY, areaW, areaH);
                c.lineTo(areaX + areaW, areaY + areaH);
                c.lineTo(areaX, areaY + areaH);
                c.closePath();
                c.setFillStyle(css(fillColor));
                c.fill();
            }
            stroke(c, Math.max(0.5f, thickness), lineColor);
            c.setLineJoin("round");
            sparkPath(c, values, areaX, areaY, areaW, areaH);
            c.stroke();
            c.restore();
        });
    }

    private static void sparkPath(CanvasRenderingContext2D c, float[] values, float areaX, float areaY, float areaW, float areaH) {
        float stepX = areaW / (float) (values.length - 1);
        c.beginPath();
        for (int i = 0; i < values.length; i++) {
            float v = Math.clamp(Float.isFinite(values[i]) ? values[i] : 0f, 0f, 1f);
            float x = areaX + i * stepX, y = areaY + areaH - v * areaH;
            if (i == 0) c.moveTo(x, y);
            else c.lineTo(x, y);
        }
    }

    /** {@code thickness} が 0 以下なら塗りつぶした円、そうでなければ外半径 {@code radius} の輪。 */
    public Canvas2DContext drawCircle(float cx, float cy, float radius, float thickness, int argbColor) {
        if (radius <= 0f || !Float.isFinite(cx) || !Float.isFinite(cy)) return this;
        return draw(c -> {
            c.save();
            c.beginPath();
            if (thickness <= 0f || thickness >= radius) {
                c.setFillStyle(css(argbColor));
                c.arc(cx, cy, radius, 0, Math.PI * 2);
                c.fill();
            } else {
                stroke(c, thickness, argbColor);
                c.arc(cx, cy, radius - thickness / 2f, 0, Math.PI * 2);
                c.stroke();
            }
            c.restore();
        });
    }

    /** {@code scale} 倍の基準の文字の高さ（9px・ビューの {@code sans-serif}）で、左上を {@code (x, y)} に置く。 */
    public Canvas2DContext drawText(String text, float x, float y, int argbColor, float scale) {
        if (text == null || text.isEmpty() || scale <= 0f || !Float.isFinite(x) || !Float.isFinite(y)) return this;
        return draw(c -> {
            c.save();
            c.setFont(TEXT_PX * scale + "px sans-serif");
            c.setTextAlign("left");
            c.setTextBaseline("top");
            c.setFillStyle(css(argbColor));
            c.fillText(text, x, y);
            c.restore();
        });
    }

    private static void line(CanvasRenderingContext2D c, float x1, float y1, float x2, float y2, float thickness, int argbColor) {
        c.save();
        stroke(c, thickness, argbColor);
        c.beginPath();
        c.moveTo(x1, y1);
        c.lineTo(x2, y2);
        c.stroke();
        c.restore();
    }

    private static void stroke(CanvasRenderingContext2D c, float thickness, int argbColor) {
        c.setStrokeStyle(css(argbColor));
        c.setLineWidth(thickness);
        c.setLineCap("butt");
    }

    private static boolean finite(float... v) {
        for (float f : v) if (!Float.isFinite(f)) return false;
        return true;
    }

    /** 直の ARGB を CSS の色に。 */
    static String css(int argb) {
        return String.format(Locale.ROOT, "rgba(%d, %d, %d, %.4f)", (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) / 255.0);
    }
}
