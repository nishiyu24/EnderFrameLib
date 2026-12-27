package com.nishiyu.enderframelib.api.client;

import io.github.bulixengine.web.CanvasRenderingContext2D;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLCanvasElement;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Draws on a {@code <canvas>} of a page ({@link EnderScreen#getCanvas}). {@link #draw} gives the standard
 * {@link CanvasRenderingContext2D}; the other methods are shorthands for it. They may be called from any thread and run in
 * order on the page's logic thread. Colors are ARGB, coordinates are canvas pixels.
 *
 * <p>The drawing belongs to the element: it is gone when the page is read again. While there is no such element, drawing does
 * nothing.</p>
 */
@ApiStatus.AvailableSince("1.1")
public final class Canvas2DContext {
    /** The text height for {@code scale} 1. */
    private static final float TEXT_PX = 9f;

    /** ページの論理の側で仕事を動かす口と、今の文書の要素を引く口（論理の側で呼ぶ）。 */
    private final Consumer<Runnable> onLogic;
    private final Supplier<@Nullable Element> element;

    /** Used by the implementation: how to run a task on the logic thread, and how to find the element there. */
    @ApiStatus.Internal
    public Canvas2DContext(Consumer<Runnable> onLogic, Supplier<@Nullable Element> element) {
        this.onLogic = Objects.requireNonNull(onLogic, "onLogic");
        this.element = Objects.requireNonNull(element, "element");
    }

    /** Draws with the standard 2D context. */
    public Canvas2DContext draw(Consumer<? super CanvasRenderingContext2D> painter) {
        onLogic.accept(() -> {
            CanvasRenderingContext2D c = context2d();
            if (c != null) painter.accept(c);
        });
        return this;
    }

    /** The 2D context, or {@code null} when there is no such canvas. Call it on the page's logic thread. */
    public @Nullable CanvasRenderingContext2D context2d() {
        return element.get() instanceof HTMLCanvasElement canvas ? canvas.getContext("2d") : null;
    }

    /** Changes the size in pixels ({@code width} and {@code height}). This clears the canvas. */
    public Canvas2DContext resize(int width, int height) {
        onLogic.accept(() -> {
            if (element.get() instanceof HTMLCanvasElement canvas) {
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

    /** A curve from the right side of one node to the left side of another. */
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

    /** A small line chart of values between 0 and 1. A {@code fillColor} with alpha 0 leaves the area below it empty. */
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

    /** A filled circle when {@code thickness} is 0 or less, otherwise a ring with the outer radius {@code radius}. */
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

    /** Text with its top left at {@code (x, y)}: 9px {@code sans-serif}, times {@code scale}. */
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

    /** ARGB を CSS の色に。 */
    static String css(int argb) {
        return String.format(Locale.ROOT, "rgba(%d, %d, %d, %.4f)", (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) / 255.0);
    }
}
