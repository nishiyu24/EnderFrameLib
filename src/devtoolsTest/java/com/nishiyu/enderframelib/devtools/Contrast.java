package com.nishiyu.enderframelib.devtools;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.ScrollIntoViewOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 描いたページの文字が、後ろの色に対して読める濃さか（WCAG の比）。{@code SessionTesting.read} の中で呼ぶ。 */
public final class Contrast {
    public static final double ENOUGH = 4.5;
    private static final Pattern COLOR = Pattern.compile("rgba?\\(([^)]*)\\)|color\\(srgb ([^)]*)\\)|#[0-9a-fA-F]{6}\\b|\\btransparent\\b");

    private final SessionContext session;

    public Contrast(SessionContext session) { this.session = session; }

    /** {@code selector} に合う要素の全て。 */
    public List<Element> all(String selector) {
        NodeList found = session.dom().querySelectorAll(selector);
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < found.getLength(); i++) out.add((Element) found.item(i));
        return out;
    }

    /** 文字を直に持つ要素と、欄。使えないボタンは見ない（WCAG も外している）。 */
    public List<Element> texts(String inside, int least) {
        List<Element> out = new ArrayList<>();
        for (Element each : all(inside + " *")) {
            if (each.matches("[disabled], option, script, style") || each.getBoundingClientRect().getWidth() == 0) continue;
            boolean text = each.matches("input.mc-input, select, textarea");
            NodeList children = each.getChildNodes();
            for (int i = 0; i < children.getLength() && !text; i++) text = children.item(i).getNodeType() == Node.TEXT_NODE && !children.item(i).getTextContent().isBlank();
            if (text) out.add(each);
        }
        assertTrue(out.size() >= least, "文字が少なすぎる: " + out.size());
        return out;
    }

    /** 後ろの色との差が {@link #ENOUGH} に足りない文字（無ければ空）。 */
    public List<String> low(List<Element> elements) {
        List<String> out = new ArrayList<>();
        for (Element each : elements) {
            each.scrollIntoView(new ScrollIntoViewOptions().setBlock("center")); // スクロールで隠れた文字は、枠の線に重なって見える
            double[] color = colors(style(each).getPropertyValue("color")).getFirst();
            List<double[]> outline = colors(style(each).getPropertyValue("text-shadow"));
            for (double[] back : outline.size() == 4 ? outline : behind(each, seen(each))) { // 四方の縁取りがあれば、縁取りと比べる（mc-bar の文字は、棒の色の境をまたぐ）
                String where = each.getTagName().toLowerCase(java.util.Locale.ROOT) + "." + each.getClassName() + " 「" + each.getTextContent().strip().split("\n")[0] + "」";
                if (ratio(over(color, back), back) < ENOUGH) out.add(where + " %.2f 文字 %s 背景 %s".formatted(ratio(over(color, back), back), text(color), text(back)));
            }
        }
        return out.stream().distinct().toList();
    }

    public CSSStyleDeclaration style(Element el) { return session.dom().getDefaultView().getComputedStyle(el); }

    /** 四角 {@code text} の後ろに見えうる色の全て。一番後ろは、何か分からないゲームの画面なので、真っ白と真っ黒。 */
    private List<double[]> behind(Element el, double[] text) {
        boolean top = el.matches("[popover]"); // 一番上の層に出る。後ろのページは頼りにできない
        List<double[]> out = el.getParentElement() == null || top ? List.of(new double[] {1, 1, 1, 1}, new double[] {0, 0, 0, 1}) : behind(el.getParentElement(), text);
        out = painted(colors(style(el).getPropertyValue("background-color")), out, true);
        List<String> images = parts(el, "background-image"), sizes = parts(el, "background-size"), places = parts(el, "background-position"), repeats = parts(el, "background-repeat"), origins = parts(el, "background-origin");
        for (int i = images.size() - 1; i >= 0; i--) { // 後に書いた層ほど後ろ
            List<double[]> stops = colors(images.get(i));
            if (stops.isEmpty()) continue;
            double[] box = box(el, origins.get(i % origins.size()).equals("border-box") ? 0 : 1);
            String[] size = words(sizes.get(i % sizes.size())), place = words(places.get(i % places.size()));
            String repeat = repeats.get(i % repeats.size());
            boolean touches = true, covers = repeat.equals("no-repeat");
            for (int axis = 0; axis < 2; axis++) {
                double whole = box[axis + 2], length = size[0].equals("auto") || axis >= size.length ? whole : length(size[axis], whole), from = box[axis] + length(place[axis], whole - length);
                boolean repeats1 = repeat.equals("repeat") || repeat.equals(axis == 0 ? "repeat-x" : "repeat-y");
                touches &= repeats1 || from < text[axis] + text[axis + 2] - 0.5 && from + length > text[axis] + 0.5;
                covers &= from <= text[axis] + 0.5 && from + length >= text[axis] + text[axis + 2] - 0.5;
            }
            if (touches) out = painted(stops, out, covers);
        }
        return out;
    }

    /** 後ろの色 {@code under} に、色 {@code stops} のどれかを塗った色の全て。{@code covers} は、塗り残しが無いか。 */
    private static List<double[]> painted(List<double[]> stops, List<double[]> under, boolean covers) {
        Map<String, double[]> out = new TreeMap<>();
        if (!covers) for (double[] each : under) out.put(text(each), each);
        for (double[] stop : stops) for (double[] each : under) out.put(text(over(stop, each)), over(stop, each));
        return List.copyOf(out.values());
    }

    /** 要素の四角（左・上・幅・高さ）。{@code inset} は 0 が枠の外、1 が枠の内、2 が中身。 */
    private double[] box(Element el, int inset) {
        DOMRect r = el.getBoundingClientRect();
        double[] out = {r.getX(), r.getY(), r.getWidth(), r.getHeight()};
        for (String kind : List.of("border-%s-width", "padding-%s").subList(0, inset)) {
            double left = length(style(el).getPropertyValue(kind.formatted("left")), 0), top = length(style(el).getPropertyValue(kind.formatted("top")), 0);
            out[0] += left;
            out[1] += top;
            out[2] -= left + length(style(el).getPropertyValue(kind.formatted("right")), 0);
            out[3] -= top + length(style(el).getPropertyValue(kind.formatted("bottom")), 0);
        }
        return out;
    }

    /** 中身の四角のうち、スクロールや切り取りで隠れていない所。 */
    private double[] seen(Element el) {
        double[] out = box(el, 2);
        for (Element up = el.getParentElement(); up != null; up = up.getParentElement()) {
            double[] in = box(up, 1);
            for (int axis = 0; axis < 2; axis++) {
                if (style(up).getPropertyValue(axis == 0 ? "overflow-x" : "overflow-y").equals("visible")) continue;
                double from = Math.max(out[axis], in[axis]), to = Math.min(out[axis] + out[axis + 2], in[axis] + in[axis + 2]);
                out[axis] = from;
                out[axis + 2] = Math.max(0, to - from);
            }
        }
        return out;
    }

    private List<String> parts(Element el, String property) { return List.of(style(el).getPropertyValue(property).split(",\\s*(?![^()]*(?:\\([^()]*\\)[^()]*)*\\))")); }

    private static String[] words(String css) { return css.trim().split("\\s+(?![^()]*\\))"); }

    /** {@code 4px}・{@code 50%}・{@code calc(100% - 4px)} の長さ。 */
    private static double length(String css, double whole) {
        double out = 0;
        Matcher each = Pattern.compile("([+-]?)\\s*([\\d.]+)(px|%)").matcher(css);
        while (each.find()) out += (each.group(1).equals("-") ? -1 : 1) * Double.parseDouble(each.group(2)) * (each.group(3).equals("%") ? whole / 100 : 1);
        return out;
    }

    private static List<double[]> colors(String css) {
        List<double[]> out = new ArrayList<>();
        Matcher each = COLOR.matcher(css);
        while (each.find()) {
            if (each.group().equals("transparent")) out.add(new double[4]);
            else if (each.group().startsWith("#")) {
                int rgb = Integer.parseInt(each.group().substring(1), 16);
                out.add(new double[] {(rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0, 1});
            } else {
                double most = each.group(1) == null ? 1 : 255; // color-mix() の答えは color(srgb …) で、0〜1
                String[] p = (each.group(1) == null ? each.group(2) : each.group(1)).split("[\\s,/]+");
                out.add(new double[] {Double.parseDouble(p[0]) / most, Double.parseDouble(p[1]) / most, Double.parseDouble(p[2]) / most, p.length > 3 ? Double.parseDouble(p[3]) : 1});
            }
        }
        return out;
    }

    /** 2 つの要素の文字の色の差。 */
    public double between(Element a, Element b) { return ratio(colors(style(a).getPropertyValue("color")).getFirst(), colors(style(b).getPropertyValue("color")).getFirst()); }

    /** {@code el} の地の色と、後ろ {@code under} の地の色の差（後ろの色が 1 つに決まらなければ、一番小さい差）。 */
    public double apart(Element el, Element under) {
        double least = Double.MAX_VALUE;
        for (double[] a : behind(el, seen(el))) for (double[] b : behind(under, seen(el))) least = Math.min(least, ratio(a, b));
        return least;
    }

    /** {@code el} の枠の色と、後ろ {@code under} の地の色の差（一番小さい差）。 */
    public double framed(Element el, Element under) {
        double[] line = colors(style(el).getPropertyValue("border-top-color")).getFirst();
        return length(style(el).getPropertyValue("border-top-width"), 0) == 0 ? 1 : behind(under, seen(el)).stream().mapToDouble(back -> ratio(over(line, back), back)).min().orElseThrow();
    }

    private static double[] over(double[] top, double[] under) {
        double alpha = top[3] + under[3] * (1 - top[3]);
        double[] out = {0, 0, 0, alpha > 0.999 ? 1 : alpha};
        for (int i = 0; i < 3 && alpha > 0; i++) out[i] = (top[i] * top[3] + under[i] * under[3] * (1 - top[3])) / alpha;
        return out;
    }

    private static double ratio(double[] a, double[] b) {
        double x = light(a), y = light(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double light(double[] c) { return 0.2126 * linear(c[0]) + 0.7152 * linear(c[1]) + 0.0722 * linear(c[2]); }

    private static double linear(double v) { return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    private static String text(double[] c) { return "#%02x%02x%02x".formatted(Math.round(c[0] * 255), Math.round(c[1] * 255), Math.round(c[2] * 255)); }
}
