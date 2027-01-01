package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.Contrast;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLElement;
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

    private ThemesScreen screen;
    private SessionContext session;
    private Contrast contrast;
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
        contrast = new Contrast(session);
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
            List<String> found = new ArrayList<>(SessionTesting.read(session, () -> contrast.low(contrast.texts("body", 50))));
            hover(".mc-btn:not([disabled])", found);
            popovers(true); // 出ている間は、ページの左上を隠す
            for (String shown : List.of("#menu", "#tip")) found.addAll(SessionTesting.read(session, () -> contrast.low(contrast.texts(shown, 2))));
            SessionTesting.read(session, () -> {
                ((HTMLElement) session.element("tip")).hidePopover(); // メニューに重なる
                return null;
            });
            hover(".mc-menu button:not([disabled])", found);
            SessionTesting.read(session, () -> { // 絵の中では、注文の札の上へ寄せる
                session.element("menu").getStyle().setProperty("translate", "620px 330px");
                for (Element each : contrast.all("section, .mc-panel")) each.scrollTo(0, 0);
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
        for (Element button : SessionTesting.read(session, () -> contrast.all(buttons))) {
            SessionTesting.read(session, () -> {
                button.scrollIntoView();
                return null;
            });
            settle();
            DOMRect r = SessionTesting.read(session, button::getBoundingClientRect);
            session.input().move(r.getX() + 5, r.getY() + 5);
            settle();
            assertTrue(SessionTesting.read(session, () -> button.matches(":hover")), "乗っていない " + button.getTextContent());
            for (String each : SessionTesting.read(session, () -> contrast.low(List.of(button)))) found.add("乗せた " + each);
        }
    }

    @Test
    @DisplayName("棒の色は、上に重なる白い文字が縁取り無しでも読める濃さ（太い書体に黒い縁取りの、Minecraft の書体のテーマは除く）")
    void barsAreDarkEnoughForTheirText() {
        List<String> found = new ArrayList<>();
        for (String theme : McResources.THEMES) {
            SessionTesting.read(session, () -> {
                Element label = session.dom().querySelector(".mc-bar-label"), fill = label.getParentElement().getFirstElementChild();
                double ratio = contrast.between(label, fill); // 塗りの色は <progress> の color
                if (!contrast.style(label).getPropertyValue("font-family").contains("minecraft") && ratio < Contrast.ENOUGH) found.add(theme + " %.2f".formatted(ratio));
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
}
