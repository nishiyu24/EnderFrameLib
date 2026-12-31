package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.page.ColorSpan;
import com.nishiyu.enderframelib.devtools.page.CssColors;
import io.github.bulixengine.web.CanvasGradient;
import io.github.bulixengine.web.CanvasRenderingContext2D;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLCanvasElement;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.MouseEvent;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * 値の欄に色があるときに出る、色を選ぶ所（EF13-9）: 左の四角が鮮やかさと明るさ、右の 2 本が色合いと濃さ。欄の字の、色の所だけを書き替える。色の字を読むのは
 * canvas なので、エンジンの読める書き方は全て読める。パネルのページの論理の側だけ。
 */
final class ColorPick {
    private static final String BOX = "colors", CANVAS = "color";
    /** 四角の幅・全体の高さと、棒の場所と幅（CSS px）。 */
    private static final int WIDE = 180, HIGH = 96, HUE = 190, ALPHA = 214, BAR = 16, ALL = 230;
    private static final Pattern NUMBERS = Pattern.compile("rgba?\\(\\s*([\\d.]+)[ ,]+([\\d.]+)[ ,]+([\\d.]+)(?:[ ,/]+([\\d.]+))?\\s*\\)");

    /** 書き替えた欄の、要素の ID と字を渡す所。 */
    private final BiConsumer<String, String> typed;
    private @Nullable Document document;
    private @Nullable HTMLCanvasElement canvas;
    private @Nullable HTMLInputElement field;
    /** 最後に見た欄の字と、ここで書いた色。 */
    private String seen = "", made = "";
    private double hue, vivid, light, alpha = 1;
    /** 押している所（棒か四角の左。押していなければ -1）。 */
    private int held = -1;
    /** 押した時の、canvas の左上。動かす間はここから測る（初めの書き替えで上に帯が出て、下へずれる）。 */
    private double left, top;

    ColorPick(BiConsumer<String, String> typed) { this.typed = typed; }

    /** 1 フレームごと。{@code id} は、打っている CSS の値の欄（無ければ null）。 */
    void show(Document in, @Nullable String id) {
        if (in != document) {
            document = in;
            canvas = (HTMLCanvasElement) in.getElementById(CANVAS);
            field = null;
            listen(in);
        }
        HTMLInputElement now = id != null && in.getElementById(id) instanceof HTMLInputElement input ? input : null;
        if (now == null) {
            if (field != null) in.getElementById(BOX).setAttribute("hidden", "");
            field = null;
            return;
        }
        if (now == field && now.getValue().equals(seen)) return;
        field = now;
        seen = now.getValue();
        ColorSpan at = CssColors.find(seen, caret());
        boolean reads = at != null && (seen.substring(at.from(), at.to()).equals(made) || read(seen.substring(at.from(), at.to())));
        Element box = in.getElementById(BOX);
        if (reads) box.removeAttribute("hidden");
        else box.setAttribute("hidden", "");
        if (reads) draw();
    }

    private int caret() { return field.getSelectionStart() == null ? 0 : field.getSelectionStart(); }

    // ------------------------------------------------------------------ 色

    private @Nullable CanvasRenderingContext2D context() { return canvas.getContext("2d") instanceof CanvasRenderingContext2D to ? to : null; }

    /** 色の字 {@code text} を読む。読めなければ false。 */
    private boolean read(String text) {
        CanvasRenderingContext2D to = context();
        if (to == null) return false;
        String[] read = new String[2];
        for (int i = 0; i < 2; i++) { // 読めない字を渡すと、前の色のまま
            to.setFillStyle(i == 0 ? "#000000" : "#ffffff");
            to.setFillStyle(text);
            read[i] = String.valueOf(to.getFillStyle());
        }
        if (!read[0].equals(read[1])) return false;
        double[] rgba = numbers(read[0]);
        if (rgba == null) return false;
        alpha = rgba[3];
        double most = Math.max(rgba[0], Math.max(rgba[1], rgba[2])), span = most - Math.min(rgba[0], Math.min(rgba[1], rgba[2]));
        light = most / 255;
        if (most > 0) vivid = span / most; // 黒と灰色には色合いが無いので、前のまま
        if (span > 0) hue = ((most == rgba[0] ? (rgba[1] - rgba[2]) / span : most == rgba[1] ? 2 + (rgba[2] - rgba[0]) / span : 4 + (rgba[0] - rgba[1]) / span) * 60 + 360) % 360;
        return true;
    }

    private static double @Nullable [] numbers(String color) {
        if (color.matches("#[0-9a-fA-F]{6}")) return new double[] {Integer.parseInt(color.substring(1, 3), 16), Integer.parseInt(color.substring(3, 5), 16), Integer.parseInt(color.substring(5), 16), 1};
        Matcher at = NUMBERS.matcher(color);
        return at.matches() ? new double[] {Double.parseDouble(at.group(1)), Double.parseDouble(at.group(2)), Double.parseDouble(at.group(3)), at.group(4) == null ? 1 : Double.parseDouble(at.group(4))} : null;
    }

    /** 今の色の、赤・緑・青（0〜255）。 */
    private int[] rgb(double hue, double vivid, double light) {
        int[] rgb = new int[3];
        for (int i = 0; i < 3; i++) {
            double k = (new int[] {5, 3, 1}[i] + hue / 60) % 6;
            rgb[i] = (int) Math.round(255 * light * (1 - vivid * Math.max(0, Math.min(1, Math.min(k, 4 - k)))));
        }
        return rgb;
    }

    private String text() {
        int[] rgb = rgb(hue, vivid, light);
        if (alpha > .995) return String.format(Locale.ROOT, "#%02x%02x%02x", rgb[0], rgb[1], rgb[2]);
        return "rgba(" + rgb[0] + ", " + rgb[1] + ", " + rgb[2] + ", " + Math.round(alpha * 100) / 100.0 + ")";
    }

    // ------------------------------------------------------------------ 選ぶ

    private void listen(Document in) {
        canvas.addEventListener("mousedown", e -> {
            DOMRect box = canvas.getBoundingClientRect();
            left = box.getX();
            top = box.getY();
            double x = ((MouseEvent) e).getClientX() - left;
            held = x >= ALPHA - 4 ? ALPHA : x >= HUE - 4 ? HUE : 0;
            pick((MouseEvent) e);
        });
        // 欄から離れない（離れると、欄が閉じる）。押すとフォーカスは mousedown を取り消しても移るので、受けたら返す
        canvas.addEventListener("focus", e -> { if (field != null) field.focus(); });
        in.addEventListener("mousemove", e -> { if (held >= 0) pick((MouseEvent) e); });
        in.addEventListener("mouseup", e -> {
            if (held >= 0) pick((MouseEvent) e);
            held = -1;
        });
    }

    private void pick(MouseEvent at) {
        if (field == null) return;
        ColorSpan span = CssColors.find(seen, caret());
        if (span == null) return;
        double x = Math.clamp((at.getClientX() - left) / WIDE, 0, 1), y = Math.clamp((at.getClientY() - top) / HIGH, 0, 1);
        if (held == HUE) {
            hue = Math.min(y * 360, 359.9);
        } else if (held == ALPHA) {
            alpha = 1 - y;
        } else {
            vivid = x;
            light = 1 - y;
        }
        made = text();
        seen = seen.substring(0, span.from()) + made + seen.substring(span.to());
        field.setValue(seen);
        field.setSelectionRange(span.from(), span.from() + made.length());
        draw();
        typed.accept(field.getId(), seen);
    }

    // ------------------------------------------------------------------ 描く

    private void draw() {
        CanvasRenderingContext2D to = context();
        if (to == null) return;
        double density = Math.max(1, document.getDefaultView().getDevicePixelRatio());
        int wide = (int) Math.round(ALL * density), high = (int) Math.round(HIGH * density);
        if (canvas.getWidth() != wide) canvas.setWidth(wide);
        if (canvas.getHeight() != high) canvas.setHeight(high);
        to.reset();
        to.scale(density, density);
        int[] pure = rgb(hue, 1, 1), now = rgb(hue, vivid, light);
        to.setFillStyle("rgb(" + pure[0] + "," + pure[1] + "," + pure[2] + ")");
        to.fillRect(0, 0, WIDE, HIGH);
        fade(to, 0, WIDE, true, "rgba(255,255,255,1)", "rgba(255,255,255,0)");
        fade(to, 0, WIDE, false, "rgba(0,0,0,0)", "rgba(0,0,0,1)");
        fade(to, HUE, BAR, false, "#f00", "#ff0", "#0f0", "#0ff", "#00f", "#f0f", "#f00");
        for (int i = 0; i * 8 < HIGH; i++) { // 濃さの下の市松模様
            to.setFillStyle(i % 2 == 0 ? "#fff" : "#999");
            to.fillRect(ALPHA, i * 8, 8, 8);
            to.setFillStyle(i % 2 == 0 ? "#999" : "#fff");
            to.fillRect(ALPHA + 8, i * 8, 8, 8);
        }
        String full = now[0] + "," + now[1] + "," + now[2];
        fade(to, ALPHA, BAR, false, "rgba(" + full + ",1)", "rgba(" + full + ",0)");
        ring(to, vivid * WIDE, (1 - light) * HIGH);
        line(to, HUE, hue / 360 * HIGH);
        line(to, ALPHA, (1 - alpha) * HIGH);
    }

    /** 左から右か、上から下へ、色を並べて塗る。 */
    private static void fade(CanvasRenderingContext2D to, int x, int wide, boolean across, String... colors) {
        CanvasGradient fade = across ? to.createLinearGradient(x, 0, x + wide, 0) : to.createLinearGradient(0, 0, 0, HIGH);
        for (int i = 0; i < colors.length; i++) fade.addColorStop(i / (double) (colors.length - 1), colors[i]);
        to.setFillStyle(fade);
        to.fillRect(x, 0, wide, HIGH);
    }

    private static void ring(CanvasRenderingContext2D to, double x, double y) {
        for (int i = 0; i < 2; i++) {
            to.setStrokeStyle(i == 0 ? "#000" : "#fff");
            to.setLineWidth(i == 0 ? 3 : 1.5);
            to.beginPath();
            to.arc(Math.clamp(x, 5, WIDE - 5), Math.clamp(y, 5, HIGH - 5), 4, 0, Math.PI * 2);
            to.stroke();
        }
    }

    private static void line(CanvasRenderingContext2D to, int x, double y) {
        double at = Math.clamp(y, 2, HIGH - 2);
        to.setFillStyle("#000");
        to.fillRect(x - 2, at - 2, BAR + 4, 4);
        to.setFillStyle("#fff");
        to.fillRect(x - 1, at - 1, BAR + 2, 2);
    }
}
