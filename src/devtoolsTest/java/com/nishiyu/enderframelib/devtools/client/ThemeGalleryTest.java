package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.ScrollIntoViewOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * テーマを見比べるページ（EF15-2）: どのテーマでも、文字と背景の明るさの差が 4.5 倍以上ある（WCAG 2 の AA）。背景は、外から要素へ、色と塗りの層を
 * 重ねて求める。塗りの層は、置いた所が文字に重なる分だけを数える（枠や隅の飾りは、文字の後ろに無い）。ページが透けるなら、後ろが真っ白でも真っ黒でも読めること。
 * 絵は {@code build/themes/} に置く。
 */
class ThemeGalleryTest {
    private static final double ENOUGH = 4.5;
    private static final Pattern COLOR = Pattern.compile("rgba?\\(([^)]*)\\)|#[0-9a-fA-F]{6}\\b|\\btransparent\\b");

    private ThemesScreen screen;
    private SessionContext session;
    private double now = 1000;

    @BeforeEach
    void open() throws IOException {
        McResourceText.client(name -> McResources.theme(name) != null ? SourcedText.own(McResources.theme(name), name) : null);
        String html;
        try (InputStream in = getClass().getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/themes.html"); InputStream words = getClass().getResourceAsStream("/assets/enderframelib_devtools/lang/en_us.json")) {
            var language = com.google.gson.JsonParser.parseString(new String(words.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            html = Pattern.compile("\\{\\{i18n:([a-z_.]+)}}").matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8)) // ゲームの外には、言語の表が無い
                    .replaceAll(key -> Matcher.quoteReplacement(language.has(key.group(1)) ? language.get(key.group(1)).getAsString() : "Done"));
        }
        screen = new ThemesScreen();
        session = ClientWebManager.getSession(screen.getWebSessionId());
        session.loadLocalHtml(html, 1280, 720);
        screen.registerWebActions();
        settle();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(screen.getWebSessionId());
        McResourceText.client(null);
    }

    /** 色の移り変わりが終わるまで進める。 */
    private void settle() {
        ScreenTesting.syncToDom(screen);
        for (int i = 0; i < 4; i++) SessionTesting.step(session, now += 400);
    }

    private void press(String action) {
        SessionTesting.read(session, () -> {
            ((HTMLElement) session.dom().querySelector("[onclick=" + action + "]")).click();
            return null;
        });
        settle();
    }

    @Test
    @DisplayName("全てのテーマで、読めない文字の色が無い。乗せたボタン・メニュー・ツールチップの中も見る")
    void everyTextCanBeRead() throws IOException {
        Map<String, List<String>> wrong = new TreeMap<>();
        Map<String, String> looks = new TreeMap<>();
        for (String theme : McResources.THEMES) {
            assertEquals(theme, screen.state().get("theme"));
            List<String> found = new ArrayList<>(SessionTesting.read(session, () -> low(texts("body", 50))));
            hover(".mc-btn:not([disabled])", found);
            popovers(true); // 出ている間は、ページの左上を隠す
            for (String shown : List.of("#menu", "#tip")) found.addAll(SessionTesting.read(session, () -> low(texts(shown, 2))));
            SessionTesting.read(session, () -> {
                ((HTMLElement) session.element("tip")).hidePopover(); // メニューに重なる
                return null;
            });
            hover(".mc-menu button:not([disabled])", found);
            SessionTesting.read(session, () -> { // 絵の中では、注文の札の上へ寄せる
                session.element("menu").getStyle().setProperty("translate", "620px 330px");
                for (Element each : all("section, .mc-panel")) each.scrollTo(0, 0);
                return null;
            });
            DOMRect tipped = SessionTesting.read(session, () -> session.element("tipped").getBoundingClientRect());
            session.input().move(tipped.getX() + 5, tipped.getY() + 5); // ツールチップは、乗せて出す
            settle();
            if (!found.isEmpty()) wrong.put(theme, found);
            looks.put(theme, SessionTesting.read(session, () -> session.dom().getDefaultView().getComputedStyle(session.dom().querySelector(".mc-panel")).getPropertyValue("background-color")
                    + session.dom().getDefaultView().getComputedStyle(session.dom().querySelector("a[href]")).getPropertyValue("color")));
            new PageHands(session, new PageClock.Live(session), true).picture(1).write(Path.of("build/themes").resolve(theme + ".png"));
            popovers(false);
            press("next");
        }
        assertEquals("", String.join("\n", wrong.entrySet().stream().map(e -> e.getKey() + ": " + String.join("\n    ", e.getValue())).toList()));
        assertEquals(McResources.THEMES.size(), looks.values().stream().distinct().count(), "同じ見た目のテーマがある: " + looks);
        assertEquals(McResources.THEMES.getFirst(), screen.state().get("theme"), "最後の次は、初めに戻る");
        assertEquals(List.of(), session.problems().list());
    }

    private void popovers(boolean shown) {
        SessionTesting.read(session, () -> {
            for (String id : List.of("menu", "tip")) {
                HTMLElement popover = (HTMLElement) session.element(id);
                popover.getStyle().removeProperty("translate");
                if (shown) popover.showPopover();
                else popover.hidePopover();
            }
            return null;
        });
        settle();
    }

    /** {@code buttons} に 1 つずつポインターを乗せ、その間の色を見る。 */
    private void hover(String buttons, List<String> found) {
        for (Element button : SessionTesting.read(session, () -> all(buttons))) {
            SessionTesting.read(session, () -> {
                button.scrollIntoView();
                return null;
            });
            settle();
            DOMRect r = SessionTesting.read(session, button::getBoundingClientRect);
            session.input().move(r.getX() + 5, r.getY() + 5);
            settle();
            assertTrue(SessionTesting.read(session, () -> button.matches(":hover")), "乗っていない " + button.getTextContent());
            for (String each : SessionTesting.read(session, () -> low(List.of(button)))) found.add("乗せた " + each);
        }
    }

    @Test
    @DisplayName("棒の色は、上に重なる白い文字が縁取り無しでも読める濃さ（太い書体に黒い縁取りの、Minecraft の書体のテーマは除く）")
    void barsAreDarkEnoughForTheirText() {
        List<String> found = new ArrayList<>();
        for (String theme : McResources.THEMES) {
            SessionTesting.read(session, () -> {
                Element label = session.dom().querySelector(".mc-bar-label"), fill = label.getParentElement().getFirstElementChild();
                double ratio = ratio(colors(style(label).getPropertyValue("color")).getFirst(), colors(style(fill).getPropertyValue("color")).getFirst()); // 塗りの色は <progress> の color
                if (!style(label).getPropertyValue("font-family").contains("minecraft") && ratio < ENOUGH) found.add(theme + " %.2f".formatted(ratio));
                return null;
            });
            press("next");
        }
        assertEquals(List.of(), found);
    }

    @Test
    @DisplayName("どのテーマの CSS にも、エンジンの読めない所が無い")
    void everyRuleIsUnderstood() {
        List<String> found = new ArrayList<>();
        for (String theme : McResources.THEMES) {
            new OpenPage(session).check().join().with(List.of()).forEach(each -> found.add(theme + ": " + each));
            press("next");
        }
        assertEquals("", String.join("\n", found));
    }

    @Test
    @DisplayName("どのテーマにも、同じ変数がある。見比べるページは、共通のクラスを全て使う")
    void everyThemeHasTheSameNames() {
        String classes = McResources.readClasspath("/assets/enderframelib/css/theme-classes.css");
        List<String> used = Pattern.compile("var\\((--[a-z-]+)").matcher(classes).results().map(m -> m.group(1)).distinct().sorted().toList();
        for (String theme : McResources.THEMES) {
            String css = McResources.theme("enderframelib:" + theme + ".css");
            assertEquals(List.of(), used.stream().filter(name -> !css.contains(name + ":")).toList(), theme + " に無い変数");
        }
        List<String> names = Pattern.compile("\\.(mc-[a-z-]+)").matcher(classes).results().map(m -> m.group(1)).distinct().toList();
        assertEquals(List.of(), SessionTesting.read(session, () -> names.stream().filter(name -> session.dom().querySelector("." + name) == null).toList()), "見比べるページに無いクラス");
    }

    // ------------------------------------------------------------------ 明るさの差

    private List<Element> all(String selector) {
        NodeList found = session.dom().querySelectorAll(selector);
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < found.getLength(); i++) out.add((Element) found.item(i));
        return out;
    }

    /** 文字を直に持つ要素と、欄。使えないボタンは見ない（WCAG も外している）。 */
    private List<Element> texts(String inside, int least) {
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

    private List<String> low(List<Element> elements) {
        List<String> out = new ArrayList<>();
        for (Element each : elements) {
            each.scrollIntoView(new ScrollIntoViewOptions().setBlock("center")); // スクロールで隠れた文字は、枠の線に重なって見える
            double[] color = colors(style(each).getPropertyValue("color")).getFirst();
            List<double[]> outline = colors(style(each).getPropertyValue("text-shadow"));
            for (double[] back : outline.size() == 4 ? outline : behind(each, inside(each))) { // 四方の縁取りがあれば、縁取りと比べる（mc-bar の文字は、棒の色の境をまたぐ）
                String where = each.getTagName().toLowerCase(java.util.Locale.ROOT) + "." + each.getClassName() + " 「" + each.getTextContent().strip().split("\n")[0] + "」";
                if (ratio(over(color, back), back) < ENOUGH) out.add(where + " %.2f 文字 %s 背景 %s".formatted(ratio(over(color, back), back), text(color), text(back)));
            }
        }
        return out.stream().distinct().toList();
    }

    private CSSStyleDeclaration style(Element el) { return session.dom().getDefaultView().getComputedStyle(el); }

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

    private double[] inside(Element el) { return box(el, 2); }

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
                String[] p = each.group(1).split("[\\s,/]+");
                out.add(new double[] {Double.parseDouble(p[0]) / 255, Double.parseDouble(p[1]) / 255, Double.parseDouble(p[2]) / 255, p.length > 3 ? Double.parseDouble(p[3]) : 1});
            }
        }
        return out;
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
