package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.WorkPart;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.page.KnownPage;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageSources;
import com.nishiyu.enderframelib.devtools.time.FrameSections;
import com.nishiyu.enderframelib.devtools.time.FrameSource;
import com.nishiyu.enderframelib.devtools.time.FrameTimes;
import com.nishiyu.enderframelib.devtools.window.WindowSide;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

/** F12 のパネル（EF13-12）。実物の {@code panel.html} を、Minecraft の窓なしで動かす。 */
class DevPanelTest {
    private static final String PAGE = "devtools_panel_page", OTHER = "devtools_panel_other";
    private static final String HTML = "<title>Shop</title><style>body{margin:0}#buy{position:absolute;left:20px;top:30px;width:80px;height:40px;color:red}</style>"
            + "<main id=top><button id=buy style='opacity: 1' onclick=buy>Buy</button><p id=p>text</p></main>";
    private static final int WIDTH = 1500, HEIGHT = 800;

    /** ページの画面が開いている窓。GUI の 1 単位が 1 CSS px。 */
    private static final class Window extends PanelWindow {
        boolean allowed = true, divides = true;
        @Nullable Screen screen = new AbstractEnderScreen(Component.literal("probe"), PAGE, 400, 300) { };
        /** 今の「ゲームの分」（窓の全体なら null）と、ゲームを組み直した幅。 */
        @Nullable WindowSide side;
        final List<Integer> widths = new ArrayList<>();
        boolean watched;
        double x, y;
        final List<String> done = new ArrayList<>();

        @Override boolean allowed() { return allowed; }

        @Override @Nullable Screen screen() { return screen; }

        @Override void openAlone() { screen = new PanelScreen(); }

        @Override void watch(FrameSections to) { watched = true; }

        @Override void unwatch() { watched = false; }

        @Override List<String> layers() { return List.of("minecraft:hotbar", "probe:map"); }

        @Override String modOf(Class<?> type) { return "probe"; }

        @Override void later(Runnable run) { run.run(); }

        @Override
        void divide(@Nullable WindowSide side) {
            this.side = side;
            widths.add(gameWidth());
        }

        @Override @Nullable WindowSide side() { return side; }

        @Override boolean divides() { return divides; }

        int gameWidth() { return side == null ? WIDTH : side.gameWidth(WIDTH); }

        @Override void rebuild() { done.add("rebuild"); }

        @Override void closeScreen() { done.add("closeScreen"); }

        @Override int pixels() { return WIDTH; }

        @Override int tall() { return HEIGHT; }

        @Override double across() { return 1; }

        @Override double down() { return 1; }

        @Override float density() { return 1; }

        @Override double mouseX() { return x; }

        @Override double mouseY() { return y; }

        @Override void closeAlone() { if (screen instanceof PanelScreen) screen = null; }

        @Override boolean isHud(SessionContext page) { return page.sessionId().equals(OTHER); }

        @Override void close(SessionContext page) { done.add("close " + page.sessionId()); }

        @Override
        String reload(SessionContext page) {
            done.add("reload " + page.sessionId());
            return "enderframelib_devtools.panel.reload.made";
        }

        @Override void copy(String text) { done.add("copy " + text); }

        /** 入っているページと、試しに開いたページに渡っている値（開いていなければ null）。 */
        List<KnownPage> pages = List.of();
        @Nullable Map<String, Object> tried;
        Consumer<OwnPage.Action> acted;

        @Override Map<String, @Nullable Path> sources(OpenPage page) { return PageSources.now(page); }

        @Override List<KnownPage> knownPages() { return pages; }

        @Override
        TrialPage tryPage(KnownPage page, TrialPage.Way way, Consumer<OwnPage.Action> acted) {
            done.add("try " + page.name() + " " + way.width() + "x" + way.height() + (way.hud() ? " hud" : ""));
            tried = new TreeMap<>(way.values());
            this.acted = acted;
            return new TrialPage() {
                @Override
                public void value(String key, @Nullable Object value) {
                    if (value == null) tried.remove(key);
                    else tried.put(key, value);
                }

                @Override public boolean isOpen() { return tried != null; }

                @Override
                public void close() {
                    done.add("close trial");
                    tried = null;
                }
            };
        }
    }

    private static final KeyMapping KEY = new KeyMapping("key.devpaneltest", GLFW.GLFW_KEY_F12, "key.categories.misc");

    private final Window window = new Window();
    private final List<PageProblem> found = new ArrayList<>();
    private int asked;
    private boolean checks;
    private int checked = -1;
    private final PanelProblems problems = new PanelProblems() {
        @Override
        public List<PageProblem> of(OpenPage page) {
            asked++;
            return List.copyOf(found);
        }

        @Override public int known(SessionContext page) { return found.size(); }

        /** ゲームでは、ページのファイルを調べ終えるまで、答えが無い。 */
        @Override
        public @Nullable PageCheck check(OpenPage page) {
            boolean known = page.version() == checked;
            checked = page.version();
            return checks && known ? page.check().join() : null;
        }
    };
    private final PanelTools tools = new PanelTools() {
        @Override
        public void run(String name, Consumer<Component> say) {
            window.done.add("tool " + name);
            say.accept(Component.literal("answer of " + name));
        }

        @Override public Map<String, Object> state() { return Map.of("measuring", false, "not_measuring", true, "tests", List.of(Map.of("name", "shop")), "ai_off", true); }
    };
    /** 集める所の代わり。 */
    private final class Clock implements FrameSource {
        long now = 1;
        final FrameTimes times = new FrameTimes(() -> now);
        boolean running;

        @Override public FrameTimes times() { return times; }

        @Override public void run() { running = true; }

        @Override public void leave() { running = false; }

        @Override public void clear() { window.done.add("clear"); }

        @Override public Around around() { return new Around(40, 0, 1_500_000_000L, 4_000_000_000L, 12); }
    }

    private final Clock clock = new Clock();
    private final DevPanel panel = new DevPanel();
    private final DevPanel.Input input = panel.new Input();
    private SessionContext page;
    private long time = 1000;

    @BeforeEach
    void start() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/panel.html")) {
            SourcedText text = SourcedText.own(new String(in.readAllBytes(), StandardCharsets.UTF_8), "enderframelib_devtools:enderframe_ui/panel.html");
            McResourceText.client(name -> name.equals(text.at()) ? text : null);
        }
        ClientTemplateManager.clearCache();
        panel.start(window, KEY, problems, tools, clock);
        page = open(PAGE, HTML);
    }

    @AfterEach
    void stop() {
        for (String id : List.of(DevPanel.ID, PAGE, OTHER)) ClientWebManager.clearSession(id);
        McResourceText.client(null);
        McResourceText.folder(null);
        ClientTemplateManager.clearCache();
    }

    private static SessionContext open(String id, String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.post(() -> session.loadLocalHtml(html, 400, 300));
        SessionTesting.step(session);
        return session;
    }

    /** プレイヤーが決めた、パネルの幅（決めていなければ 0）。 */
    private int wanted;

    private PanelPlace place() { return PanelPlace.of(WIDTH, HEIGHT, 1, wanted, 1, 1); }

    /** 描く側の 1 フレーム（絵は描かない）。 */
    private void frame() {
        time += 400;
        panel.marks().clear();
        if (window.screen instanceof AbstractEnderScreen) panel.drawn(page, 0, 0, 1);
        if (!panel.showing()) return;
        panel.frame(place(), window.x, window.y, time);
        SessionTesting.step(page);
        SessionTesting.step(shown());
    }

    private void frames() { for (int i = 0; i < 4; i++) frame(); }

    private static SessionContext shown() { return ClientWebManager.getSession(DevPanel.ID); }

    private static String text(String selector) {
        return SessionTesting.read(shown(), () -> {
            var el = shown().dom().querySelector(selector);
            return el == null ? null : el.getTextContent().strip();
        });
    }

    /** パネルの中の要素の真ん中を、見える所まで送ってから、窓の上で押して離す。 */
    private void press(String selector) {
        SessionTesting.read(shown(), () -> {
            shown().dom().querySelector(selector).scrollIntoView(false);
            return true;
        });
        SessionTesting.step(shown());
        var box = SessionTesting.read(shown(), () -> shown().dom().querySelector(selector).getBoundingClientRect());
        double x = place().left() + box.getX() + Math.min(box.getWidth(), 300) / 2, y = box.getY() + box.getHeight() / 2;
        assertTrue(input.pressed(x, y, 0), selector);
        assertTrue(input.released(x, y, 0), selector);
        frames();
    }

    /** パネルの欄を押し、本物のキーと同じ口から打つ。 */
    private void type(String selector, String text) {
        press(selector);
        for (char c : text.toCharArray()) assertTrue(input.typed(String.valueOf(c)));
        frames();
    }

    private boolean key(int code) { return panel.key(new KeyPress(window.screen, code, 0, 0)); }

    private static int count(String selector) { return SessionTesting.read(shown(), () -> shown().dom().querySelectorAll(selector).getLength()); }

    private static String button(String action) { return "[onclick='" + action + "']"; }

    @Test
    @DisplayName("閉じている間は、ページも持たず、ページを読まず、エラーも調べない。もう一度 F12 で閉じると、その形に戻る")
    void costsNothingWhileItIsClosed() {
        frames();
        assertNull(shown());
        assertEquals(0, asked);
        assertFalse(panel.content().watches());
        assertEquals(WIDTH, window.gameWidth());
        assertFalse(input.pressed(WIDTH - 5, 5, 0), "押したものは、画面へ届く");

        panel.toggle();
        frames();
        assertNotNull(shown());
        assertEquals(0, SessionTesting.read(shown(), () -> shown().dom().querySelector(".notice").getBoundingClientRect().getHeight()), "言うことが無い間は、欄も無い");
        assertTrue(panel.content().watches());
        assertEquals(WIDTH - 450, window.gameWidth(), "ゲームを左へ寄せる");

        panel.toggle();
        int before = asked;
        frames();
        assertNull(shown());
        assertEquals(before, asked);
        assertFalse(panel.content().watches());
        assertEquals(WIDTH, window.gameWidth());
    }

    private void showPages() {
        McResourceText.folder(null);
        window.pages = List.of(new KnownPage("mymod:shop", false, "mod/mymod"), new KnownPage("other:empty", false, "file/pack"), new KnownPage("mymod:rules", false, "mod/mymod"));
        try (InputStream in = getClass().getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/panel.html")) {
            SourcedText own = SourcedText.own(new String(in.readAllBytes(), StandardCharsets.UTF_8), "enderframelib_devtools:enderframe_ui/panel.html");
            McResourceText.client(name -> name.equals(own.at()) ? own : name.equals("mymod:enderframe_ui/shop.html")
                    ? SourcedText.own("<p>{{gold}}</p><p data-for='g in goods'>{{g.name}}</p><button onclick='buy:3'>Buy</button>", name) : null);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        panel.toggle();
        frames();
        press(button("tab:pages"));
    }

    @Test
    @DisplayName("「ページ」のタブに、入っているページが全て並び、欄に打つと絞れる。打つ間のキーはパネルだけが受け、Esc は欄から離れるだけ")
    void findsAPage() {
        showPages();
        assertEquals(3, count("#known button"));
        assertFalse(displayed("#try"), "選ぶまで、下は空ける");
        assertFalse(key(GLFW.GLFW_KEY_A), "欄に打っていなければ、文字のキーは画面へ届く");
        type("#find", "Shop".toLowerCase());
        assertEquals(List.of(1, "mymod:shopmod/mymod"), List.of(count("#known button"), text("#known button")));
        assertTrue(key(GLFW.GLFW_KEY_BACKSPACE) && key(GLFW.GLFW_KEY_E));
        frames();
        assertEquals("sho", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().element("find")).getValue()));
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        frames();
        assertTrue(panel.showing());
        assertFalse(key(GLFW.GLFW_KEY_A), "Esc で離れた");
        assertFalse(key(GLFW.GLFW_KEY_ESCAPE), "次の Esc は画面へ");
        type("#find", "zzz");
        assertTrue(displayed("[data-if=known_none]") && count("#known button") == 0);
    }

    @Test
    @DisplayName("ページを選ぶと、読む値が並ぶ。大きさと値を書いて開け、開いた後に打った値もすぐ渡る。ページの操作は、サーバーへ送らずに見せる")
    void triesAPage() {
        showPages();
        press(button("known:client/mymod:shop"));
        assertEquals(2, count("#try .give"));
        assertEquals("[{\"name\": \"…\"}]", SessionTesting.read(shown(), () -> shown().dom().querySelector("[id^='give_k_goods/']").getAttribute("placeholder")));
        type("[id^='give_k_gold/']", "12");
        type("#try_wide", "300");
        press(button("try:screen"));
        assertFalse(window.done.stream().anyMatch(each -> each.startsWith("try ")), "幅だけでは開かない: " + window.done);
        assertTrue(displayed("#try_said"));
        type("#try_high", "200");
        press(button("try:screen"));
        assertEquals("try mymod:shop 300x200", window.done.getLast());
        assertEquals(Map.of("gold", 12), window.tried);
        type("[id^='give_k_gold/']", "3");
        assertEquals(Map.of("gold", 123), window.tried);
        press(button("try:fill"));
        assertEquals("gold", window.tried.get("gold"));
        assertEquals(3, ((List<?>) window.tried.get("goods")).size());
        assertEquals("gold", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector("[id^='give_k_gold/']")).getValue()), "打った欄も、サンプルの値に替わる");
        press("[id^='give_k_goods/']");
        assertTrue(key(GLFW.GLFW_KEY_END) && input.typed("x"));
        frames();
        assertEquals(3, ((List<?>) window.tried.get("goods")).size(), "読めない間は、前の値のまま");
        assertTrue(displayed("#try_said"));
        window.acted.accept(new OwnPage.Action("buy", "3", "", "onclick"));
        press(button("try:full"));
        assertEquals(List.of("close trial", "try mymod:shop 0x0"), window.done.subList(window.done.size() - 2, window.done.size()), "大きさを替えると、その大きさで開き直す");
        press(button("try:hud"));
        assertEquals("try mymod:shop 0x0 hud", window.done.getLast());
        assertTrue(window.screen instanceof PanelScreen, "画面を閉じても、カーソルはパネルに残る");
        press(button("try:close"));
        assertEquals("close trial", window.done.getLast());
        assertFalse(displayed(button("try:close")));
    }

    @Test
    @DisplayName("書いた大きさと値のコードをコピーできる。パネルを閉じて開き直しても、打った値は残る。別のページを選ぶと空に戻る")
    void copiesTheCode() {
        showPages();
        press(button("known:client/mymod:shop"));
        type("[id^='give_k_gold/']", "12");
        press(button("try:kubejs"));
        assertEquals("copy EnderFrame.open(player, 'mymod:shop').set({ gold: 12 })\n", window.done.getLast());
        press(button("try:java"));
        assertEquals("copy UIState page = EnderFrameAPI.get().open(player, Ui.datapack(\"mymod:shop\"));\nif (page != null) page.set(\"gold\", 12);\n", window.done.getLast());
        panel.toggle();
        panel.toggle();
        frames();
        assertEquals("12", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector("[id^='give_k_gold/']")).getValue()));
        press(button("known:client/other:empty"));
        assertEquals(0, count("#try .give"));
        press(button("try:java"));
        assertEquals("copy EnderFrameAPI.get().open(player, Ui.datapack(\"other:empty\"));\n", window.done.getLast());
    }

    private static final String CSS = ".b {\n  color: red;\n  opacity: 1;\n}\n";

    @TempDir Path game;

    /** 置いたページを開き、ボタンを選んで「スタイル」を出す。 */
    private Path showStyles() throws IOException {
        checks = true;
        Path pages = Files.createDirectories(game.resolve("enderframelib/pages"));
        Files.writeString(pages.resolve("shop.html"), "<link rel=stylesheet href=shop.css><style>body{margin:0}</style><button id=buy class=b style='width: 80px'>Buy</button>");
        Files.writeString(pages.resolve("shop.css"), CSS);
        McResourceText.folder(PageFolder.in(game));
        page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(page);
        panel.toggle();
        frames();
        chooseTheButton();
        return pages.resolve("shop.css");
    }

    private void chooseTheButton() {
        panel.content().choose(new PageMarks.OnPage(page, SessionTesting.read(page, () -> page.view().elements().handle(page.element("buy")))));
        frames();
    }

    private String color() { return SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle(page.element("buy")).getPropertyValue("color")); }

    /** 「スタイル」の、{@code name} の行の中（{@code part}）のセレクター。 */
    private static String line(String name, String part) {
        return SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.own")) {
                if (each instanceof Element row && row.getTextContent().contains(name + ":")) return part + "[onclick='" + row.querySelector(part).getAttribute("onclick") + "']";
            }
            throw new AssertionError(name);
        });
    }

    private static final String INPUT = ".details input:not([hidden])";

    @Test
    @DisplayName("値を押すと欄になり、打つとすぐページに出る。Enter で決め、上下のキーで数を動かし、Esc で打つ前に戻る。保存するとその行だけが変わる（EF13-1）")
    void editsAValueInPlace() throws IOException {
        Path css = showStyles();
        assertFalse(displayed(".edits"), "直すまでは、保存のボタンも出さない");
        assertEquals("pages:shop.css:1", placeOf(".b"));
        press(line("color", ".v"));
        assertEquals(1, count(INPUT));
        assertEquals("red", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector(INPUT)).getValue()));
        for (char c : "blue".toCharArray()) {
            assertTrue(input.typed(String.valueOf(c)), "全部を選んであるので、打つと置き替わる");
            frame();
        }
        frames();
        assertEquals("rgb(0, 0, 255)", color());
        assertEquals(1, count(INPUT), "ファイルを調べ直す間も、欄は閉じない");
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertEquals(0, count(INPUT));
        assertFalse(key(GLFW.GLFW_KEY_A), "もう打っていない");
        assertEquals(CSS, Files.readString(css));

        press(line("opacity", ".v"));
        assertTrue(panel.key(new KeyPress(window.screen, GLFW.GLFW_KEY_DOWN, 0, GLFW.GLFW_MOD_ALT)));
        frames();
        assertEquals("0.9", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector(INPUT)).getValue()));
        assertEquals("0.9", SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle(page.element("buy")).getPropertyValue("opacity")));
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        frames();
        assertTrue(panel.showing() && count(INPUT) == 0);
        assertEquals("1", SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle(page.element("buy")).getPropertyValue("opacity")));

        assertTrue(displayed(".edits"));
        press(button("edits:save"));
        assertEquals(CSS.replace("red", "blue"), Files.readString(css));
        assertTrue(displayed("#edits_said"));
        press(button("edits:undo"));
        assertEquals("rgb(255, 0, 0)", color());
        press(button("edits:redo"));
        assertEquals("rgb(0, 0, 255)", color());
    }

    private static String placeOf(String selector) {
        return SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.head")) {
                if (each instanceof Element head && head.querySelector(".n").getTextContent().equals(selector)) return head.querySelector(".place").getTextContent();
            }
            return null;
        });
    }

    @Test
    @DisplayName("宣言を足す・外す。足した後は、続けて足せる。ほかの要素を選ぶと、欄は閉じる（EF13-1）")
    void addsAndRemovesDeclarations() throws IOException {
        Path css = showStyles();
        String add = SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.head")) {
                if (each instanceof Element head && head.querySelector(".n").getTextContent().equals(".b")) return "[onclick='" + head.querySelector("button").getAttribute("onclick") + "']";
            }
            return null;
        });
        press(add);
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertFalse(key(GLFW.GLFW_KEY_ESCAPE), "空のままの Enter は、閉じるだけ");
        press(add);
        for (char c : "left:9px".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frame();
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE), "欄が替わった直後の Esc も、画面へは届かない（画面が閉じる）");
        frames();
        press(button("edits:undo"));
        press(add);
        for (char c : "z-index: 3".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertEquals(1, count(INPUT), "続けて足せる");
        for (char c : "top:0".toCharArray()) input.typed(String.valueOf(c));
        press(button("detail:box"));
        press(button("detail:style"));
        press(line("color", "[onclick^=remove]"));
        press(button("edits:save"));
        assertEquals(".b {\n  opacity: 1;\n  z-index: 3;\n  top: 0;\n}\n", Files.readString(css));
        press(line("opacity", ".v"));
        panel.content().choose(new PageMarks.OnPage(page, SessionTesting.read(page, () -> page.view().elements().handle(page.dom().getBody()))));
        frames();
        assertEquals(0, count(INPUT));
    }

    @Test
    @DisplayName("同じ規則が何か所かにあって決められなければ、書かずに選んでもらう（EF13-1）")
    void asksWhichRuleToChange() throws IOException {
        Path css = showStyles();
        String twice = CSS + "@media (min-width: 9000px) {\n  .b { color: red; opacity: 1 }\n}\n";
        Files.writeString(css, twice);
        page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(page);
        chooseTheButton();
        assertEquals(2, count(".details p.where [onclick^='where:']"));
        press(".details p.where [onclick^='where:']");
        assertEquals(0, count(".details p.where [onclick^='where:']"));
        press(line("color", "[onclick^=remove]"));
        press(button("edits:save"));
        assertEquals(twice.replaceFirst("  color: red;\n", ""), Files.readString(css));
    }

    @Test
    @DisplayName("規則の中に規則のある規則も、1 度だけ、書いたままに並ぶ。後ろの宣言も効いている（EF13-1）")
    void showsARuleAroundARuleOnce() throws IOException {
        Path css = showStyles();
        Files.writeString(css, ".b {\n  color: red;\n  .x { top: 0 }\n  opacity: 1;\n}\n.b { opacity: .5 }\n");
        page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(page);
        chooseTheButton();
        List<String> own = SessionTesting.read(shown(), () -> {
            List<String> all = new ArrayList<>();
            for (var each : shown().dom().querySelectorAll(".details p.own")) if (each instanceof Element row) all.add((row.getClassList().contains("lost") ? "-" : "") + row.querySelector(".v").getTextContent());
            return all;
        });
        assertEquals(List.of("80px", ".5", "red", "-1"), own);
    }

    private boolean control(int code) { return panel.key(new KeyPress(window.screen, code, 0, GLFW.GLFW_MOD_CONTROL)); }

    private String onPage(String selector) {
        return SessionTesting.read(page, () -> page.dom().querySelector(selector) instanceof Element at ? at.getOuterHTML() : null);
    }

    @Test
    @DisplayName("「属性」で、属性は決めたときに、文字は打つたびにページへ出る。足す・外す・元に戻す・保存もできる（EF13-9）")
    void editsAttributesInPlace() throws IOException {
        Path html = showStyles().resolveSibling("shop.html");
        String before = Files.readString(html);
        press(button("detail:attributes"));
        assertEquals("pages:shop.html:1", placeOf("button#buy.b"));
        press(line("class", ".v"));
        assertEquals("b", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector(INPUT)).getValue()));
        for (char c : "c".toCharArray()) input.typed(String.valueOf(c));
        frames();
        assertEquals("rgb(255, 0, 0)", color(), "決めるまでは、ページはそのまま");
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertEquals("<button id=\"buy\" class=\"c\" style=\"width: 80px\">Buy</button>", onPage("button"));
        assertTrue(control(GLFW.GLFW_KEY_Z));
        frames();
        assertEquals("rgb(255, 0, 0)", color());
        assertTrue(control(GLFW.GLFW_KEY_Y));

        press(line("enderframelib_devtools.panel.text", ".v"));
        for (char c : "Sell".toCharArray()) input.typed(String.valueOf(c));
        frames();
        assertEquals("Sell", SessionTesting.read(page, () -> page.element("buy").getTextContent()));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        press(".details p.head [onclick^='add:']");
        for (char c : "title=\"a b\"".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE), "続けて足せる");
        frames();
        press(line("style", "[onclick^=remove]"));
        assertEquals("<button id=\"buy\" class=\"c\" title=\"a b\">Sell</button>", onPage("button"));
        press(button("edits:save"));
        assertEquals(before.replace("class=b style='width: 80px'>Buy", "class=\"c\" title=\"a b\">Sell"), Files.readString(html));

        press(button("detail:style"));
        press(".details p.head [onclick^='add:']");
        for (char c : "color: lime".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertEquals("rgb(0, 255, 0)", color(), "style の無い要素にも、「スタイル」から足せる");
    }

    @Test
    @DisplayName("要素のボタン: HTML をまとめて直す・中に足す・複製・消す・隠す・コピーする（EF13-9）")
    void editsTheHtmlOfAnElement() throws IOException {
        showStyles();
        press(button("detail:attributes"));
        press(button("act:copy"));
        assertEquals("copy <button id=buy class=b style='width: 80px'>Buy</button>", window.done.getLast());
        press(button("act:selector"));
        assertEquals("copy #buy", window.done.getLast());

        press(button("act:twice"));
        assertEquals("button.b", text(".details p.head .n"), "コピーを選ぶ");
        assertEquals("<button class=\"b\" style=\"width: 80px\">Buy</button>", onPage("button + button"));
        press(button("act:hide"));
        assertEquals("none", SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle((Element) page.dom().querySelector("button + button")).getPropertyValue("display")));
        assertEquals(1, count("[onclick='act:hide'].on"));
        press(button("act:hide"));
        assertEquals("<button class=\"b\" style=\"width: 80px\">Buy</button>", onPage("button + button"));
        press(button("act:remove"));
        assertNull(onPage("button + button"));
        assertEquals("body", text(".details p.head .n"), "消したら親を選ぶ");

        chooseTheButton();
        press(button("act:edit"));
        assertFalse(displayed("[onclick='act:twice']"));
        String area = "#html";
        assertEquals("<button id=buy class=b style='width: 80px'>Buy</button>", SessionTesting.read(shown(), () -> ((HTMLTextAreaElement) shown().dom().querySelector(area)).getValue()));
        SessionTesting.read(shown(), () -> {
            ((HTMLTextAreaElement) shown().dom().querySelector(area)).setSelectionRange(0, 1000);
            return true;
        });
        for (char c : "<i id=buy>x</i>".toCharArray()) input.typed(String.valueOf(c));
        assertFalse(control(GLFW.GLFW_KEY_Z) && onPage("i") != null, "欄の中の Ctrl+Z は、欄のもの");
        for (char c : "<!-- -->".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(control(GLFW.GLFW_KEY_ENTER));
        frames();
        assertNotNull(onPage("i#buy"));
        assertEquals("i#buy", text(".details p.head .n"));

        press(button("act:inside"));
        for (char c : "<b>new</b>".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        frames();
        assertNull(onPage("i b"), "Esc でやめる");
        assertTrue(panel.showing());
        press(button("act:inside"));
        double[] right = SessionTesting.read(shown(), () -> new double[] {shown().element("html").getBoundingClientRect().getRight(), shown().dom().getBody().getClientWidth()});
        assertEquals(right[1] - 8, right[0], 1, "欄は、パネルの中に収まる");
        for (char c : "<b>new</b>".toCharArray()) input.typed(String.valueOf(c));
        press(button("act:apply"));
        assertEquals("<b>new</b>", onPage("i b"));
        assertEquals("b", text(".details p.head .n"), "足した要素を選ぶ");
        press(button("act:hide"));
        panel.toggle();
        assertEquals("<b>new</b>", onPage("i b"), "パネルを閉じたら、隠した要素は戻る");
    }

    @Test
    @DisplayName("値が 0 の行も、値が見えて、押して直せる（EF13-9）")
    void showsTheValueZero() throws IOException {
        showStyles();
        press(line("opacity", ".v"));
        for (char c : "0".toCharArray()) input.typed(String.valueOf(c));
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
        assertTrue(displayed(line("opacity", ".v")));
    }

    /** 並んでいる行（{@code 種類|字}。押せる行は、後ろに {@code *}）。 */
    private static List<String> said() {
        return SessionTesting.read(shown(), () -> {
            List<String> all = new ArrayList<>();
            for (var each : shown().dom().querySelectorAll(".say")) {
                if (each instanceof Element row) all.add(row.getAttribute("class").replaceFirst("say (\\w+).*", "$1") + "|" + row.querySelector(".said").getTextContent() + (row.getClassList().contains("link") ? "*" : ""));
            }
            return all;
        });
    }

    private void typeAndEnter(String text) {
        for (char c : text.toCharArray()) input.typed(String.valueOf(c));
        frame();
        assertTrue(key(GLFW.GLFW_KEY_ENTER));
        frames();
    }

    @Test
    @DisplayName("コンソール: ページの出力とエラーが並び、絞り込める。JavaScript を打って動かし、答えの要素を押すと木で選ぶ（EF13-9）")
    void showsTheOutputOfThePage() throws IOException {
        SessionTesting.scripts(game.resolve("kept"));
        try {
            ClientWebManager.clearSession(PAGE);
            page = open(PAGE, "");
            showStyles();
            Files.writeString(game.resolve("enderframelib/pages/shop.html"), "<button id=buy class=b>Buy</button><i>1</i>\n<script>var gold = 5; console.log('one', gold); console.warn('two'); none.x = 1;</script>");
            page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
            SessionTesting.step(page);
            chooseTheButton();
            press(button("tab:console"));
            assertEquals(List.of("log|one 5", "warn|two"), said().subList(0, 2));
            assertEquals(3, said().size());
            assertTrue(said().getLast().startsWith("error|"));
            assertEquals("pages:shop.html:2", text(".say.log .place"));
            press(button("console:warn"));
            assertEquals(List.of("warn|two"), said());
            press(button("console:copy"));
            assertEquals("copy [warn] two (pages:shop.html:2)", window.done.getLast());

            press("#console_code");
            typeAndEnter("gold + 1");
            assertEquals(List.of("typed|gold + 1", "answer|6"), said().subList(3, 5), "打つと、答えが見えるように、全てに戻る");
            typeAndEnter("$0");
            assertEquals("answer|button#buy.b*", said().getLast());
            assertTrue(key(GLFW.GLFW_KEY_UP));
            assertTrue(key(GLFW.GLFW_KEY_UP));
            assertEquals("gold + 1", SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector("#console_code")).getValue()));
            assertTrue(control(GLFW.GLFW_KEY_L));
            frames();
            assertEquals(List.of(), said());
            assertTrue(key(GLFW.GLFW_KEY_DOWN));
            assertTrue(key(GLFW.GLFW_KEY_DOWN));
            typeAndEnter("$$('button, i')");
            assertEquals(List.of("typed|$$('button, i')", "answer|(2) [button#buy.b, i]", "part|button#buy.b*", "part|i*"), said());
            press("[onclick^='console_element:'][onclick$='/1']");
            assertTrue(displayed("#tree"));
            assertEquals(PageMarks.OnPage.class, panel.content().chosen().getClass());
            assertEquals("i", SessionTesting.read(page, () -> page.view().elements().resolve(((PageMarks.OnPage) panel.content().chosen()).at()).orElseThrow().getLocalName()));
        } finally {
            SessionTesting.scripts(null);
        }
    }

    @Test
    @DisplayName("コンソール: スクリプトの動かないページでは、訳を言い、セレクターで要素を探せる（EF13-9）")
    void findsElementsWhereScriptsDoNotRun() {
        SessionTesting.scripts(game.resolve("kept"));
        try {
            ClientWebManager.clearSession(PAGE);
            page = open(PAGE, "<p>1</p><p class=x>2</p>");
            panel.toggle();
            frames();
            press(button("tab:console"));
            assertEquals("enderframelib_devtools.panel.console.none", text("#console_lines .empty"));
            assertTrue(displayed(".view.on .self"));
            press("#console_code");
            typeAndEnter("p.x");
            assertEquals(List.of("typed|p.x", "answer|(1) [p.x]*"), said());
            typeAndEnter("p[");
            assertEquals("error|not a selector: p[", said().getLast());
        } finally {
            SessionTesting.scripts(null);
        }
    }

    /** レイヤーの図の、要素 {@code id} の真ん中（窓の点）。 */
    private double[] inDepth(String id) {
        ElementHandle of = SessionTesting.read(page, () -> page.view().elements().handle(page.element(id)));
        return SessionTesting.read(shown(), () -> {
            var box = shown().element("depth").getBoundingClientRect();
            double[] at = panel.content().depth().middle(of);
            return new double[] {place().left() + box.getX() + at[0], box.getY() + at[1]};
        });
    }

    private String chosenId() {
        return SessionTesting.read(page, () -> panel.content().chosen() instanceof PageMarks.OnPage at ? page.view().elements().resolve(at.at()).orElseThrow().getId() : null);
    }

    @Test
    @DisplayName("レイヤーの図: 手前の物を押すと木で選ぶ。ドラッグで向きが、右ドラッグで場所が、ホイールで大きさが変わり、戻せる（EF13-9）")
    void turnsTheLayers() {
        page.post(() -> page.loadLocalHtml("<style>body{margin:0} div{position:absolute;left:0;top:0;width:300px;height:200px}</style><div id=back></div><div id=front style='z-index:1'></div>", 400, 300));
        SessionTesting.step(page);
        panel.toggle();
        frames();
        press(button("detail:layers"));
        assertTrue(displayed("#depth") && !displayed(".details"));
        double[] front = inDepth("front"), back = inDepth("back");
        assertTrue(Math.hypot(front[0] - back[0], front[1] - back[1]) > 3, "ずれて見える");
        window.x = front[0];
        window.y = front[1];
        frames();
        assertEquals("front", SessionTesting.read(page, () -> page.view().elements().resolve(((PageMarks.OnPage) panel.content().pointed()).at()).orElseThrow().getId()));
        assertTrue(input.pressed(front[0], front[1], 0) && input.released(front[0], front[1], 0));
        frames();
        assertEquals("front", chosenId());

        for (int button : new int[] {0, 1}) {
            double[] before = inDepth("back"), over = inDepth("front");
            assertTrue(input.pressed(front[0], front[1], button));
            for (int i = 1; i <= 5; i++) {
                window.x = front[0] - 12 * i;
                window.y = front[1] + 8 * i;
                frame();
            }
            assertTrue(input.released(window.x, window.y, button));
            frames();
            double[] after = inDepth("back");
            if (button == 0) assertTrue(Math.hypot(inDepth("front")[0] - after[0], inDepth("front")[1] - after[1]) < Math.hypot(over[0] - before[0], over[1] - before[1]) / 2, "正面へ回すと、ずれが減る");
            else assertEquals(-60, after[0] - before[0], 1);
        }
        assertEquals("front", chosenId(), "動かしただけでは選ばない");
        double[] near = inDepth("front"), far = inDepth("back");
        assertTrue(input.wheel(near[0], near[1], 0, 3));
        frames();
        double[] nearer = inDepth("front"), farther = inDepth("back");
        double grown = Math.hypot(nearer[0] - farther[0], nearer[1] - farther[1]) / Math.hypot(near[0] - far[0], near[1] - far[1]);
        assertTrue(grown > 1.2, "大きくなる: " + grown);
        assertEquals(near[0], nearer[0], .01, "指している所は動かない");
        press(button("depth:reset"));
        assertEquals(front[0], inDepth("front")[0], .01);
    }

    /** 色を選ぶ所の中の点の、窓の上の場所。 */
    private double[] onColors(double x, double y) {
        var box = SessionTesting.read(shown(), () -> shown().element("color").getBoundingClientRect());
        return new double[] {place().left() + box.getX() + x, box.getY() + y};
    }

    private static String fieldText() { return SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector(INPUT)).getValue()); }

    @Test
    @DisplayName("色の値の欄には、色を選ぶ所が出る。選ぶとその場でページに出て、欄は開いたまま。Esc で、打つ前に戻る（EF13-9）")
    void picksAColor() throws IOException {
        showStyles();
        assertEquals("background:red", SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".swatch:not([hidden])")) return ((Element) each).getAttribute("style");
            return null;
        }));
        assertFalse(displayed("#colors"));
        press(line("opacity", ".v"));
        assertFalse(displayed("#colors"), "色でない値");
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        press(line("color", ".v"));
        assertTrue(displayed("#colors"));
        double[] at = onColors(90, 48);
        assertTrue(input.pressed(at[0], at[1], 0));
        frames();
        assertEquals("#804040", fieldText(), "鮮やかさと明るさが半分の赤");
        window.x = at[0] + 90;
        window.y = at[1] - 48;
        assertTrue(input.released(window.x, window.y, 0));
        frames();
        assertEquals("#ff0000", fieldText());
        at = onColors(198, 32);
        assertTrue(input.pressed(at[0], at[1], 0) && input.released(at[0], at[1], 0));
        frames();
        assertEquals("#00ff00", fieldText(), "色合いの棒の、上から 1/3");
        assertEquals("rgb(0, 255, 0)", color());
        at = onColors(222, 48);
        assertTrue(input.pressed(at[0], at[1], 0) && input.released(at[0], at[1], 0));
        frames();
        assertEquals("rgba(0, 255, 0, 0.5)", fieldText());
        assertTrue(color().startsWith("rgba(0, 255, 0, 0.5"), color());
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        frames();
        assertEquals("rgb(255, 0, 0)", color());
        assertFalse(displayed("#colors"));
        assertFalse(displayed(".edits button:not(.off)"), "元に戻す物は無い");
    }

    @Test
    @DisplayName("配った JAR の起動では、開発者モードを切ると、出ているパネルも消える")
    void worksOnlyWhileItIsAllowed() {
        window.allowed = false;
        panel.toggle();
        assertFalse(panel.showing());
        window.allowed = true;
        assertTrue(panel.showing());
        panel.frameStarts();
        assertEquals(WIDTH - 450, window.gameWidth());
        window.allowed = false;
        assertFalse(panel.showing());
        panel.frameStarts();
        assertEquals(WIDTH, window.gameWidth());
    }

    @Test
    @DisplayName("開いたら、閉じるまで、どの画面でも、画面の無いワールドでも出す。カーソルがゲームにある間は、押せない")
    void staysUntilItIsClosed() {
        panel.toggle();
        frames();
        window.screen = new Plain();
        assertTrue(panel.showing(), "ページの無い画面");
        assertTrue(panel.covers(place().left() + 20, 100));
        window.screen = null;
        frames();
        assertTrue(panel.showing(), "画面の無いワールド");
        assertFalse(panel.covers(place().left() + 20, 100));
        panel.toggle();
        assertFalse(panel.showing());
    }

    @Test
    @DisplayName("開くと、ゲームの描く所そのもの（ワールド・HUD・画面）が、パネルの左の幅になる。重ねる形にするか、閉じると、窓の幅に戻す")
    void givesTheGameTheRestOfTheWindow() {
        panel.frameStarts();
        assertEquals(List.of(), window.widths);
        int left = place().left();
        panel.toggle();
        assertEquals(List.of(left), window.widths);
        frames();
        press(button("side"));
        assertEquals(List.of(left, WIDTH), window.widths);
        press(button("side"));
        assertTrue(input.pressed(left, 300, 0));
        assertTrue(input.dragged(left - 100, 300));
        assertTrue(input.released(left - 100, 300, 0));
        assertEquals(List.of(left, WIDTH, left, left - 100), window.widths);
        panel.toggle();
        assertEquals(List.of(left, WIDTH, left, left - 100, WIDTH), window.widths);
        window.widths.clear();
        panel.frameStarts();
        assertEquals(List.of(), window.widths, "閉じた後は、もう触らない");
    }

    @Test
    @DisplayName("窓の大きさが変わっても、ゲームの幅は、その窓でのパネルの左に合う。端をつかんで変えた幅も残る")
    void followsTheWindow() {
        panel.toggle();
        frames();
        for (int wide : new int[]{640, 854, 1920, 2560}) assertEquals(PanelPlace.of(wide, HEIGHT, 1, 0, 1, 1).left(), window.side.gameWidth(wide), "窓 " + wide);
        int left = place().left();
        assertTrue(input.pressed(left, 300, 0));
        assertTrue(input.dragged(left - 100, 300));
        assertTrue(input.released(left - 100, 300, 0));
        assertEquals(PanelPlace.of(1920, HEIGHT, 1, 550, 1, 1).left(), window.side.gameWidth(1920));
    }

    @Test
    @DisplayName("日本語でも英語でも、普通の窓での一番狭い幅で、タブは 1 行に並び、上のボタンの字もはみ出さない")
    void bothLanguagesFit() throws IOException {
        wanted = PanelPlace.NARROW;
        for (String code : List.of("ja_jp", "en_us")) {
            Runnable back = LanguageFiles.useDevTools(code);
            try {
                ClientTemplateManager.clearCache();
                panel.toggle();
                frames();
                for (String tab : List.of("tools", "pages", "time", "console", "problems", "elements")) {
                    press(button("tab:" + tab));
                    frames();
                    String shown = SessionTesting.read(shown(), () -> {
                        StringBuilder out = new StringBuilder();
                        for (String row : List.of(".bar", ".tabs", ".tabs.middle")) {
                            double top = -1;
                            for (var each : shown().dom().querySelectorAll(row + " > button")) {
                                var box = ((Element) each).getBoundingClientRect();
                                if (box.getWidth() == 0) continue;
                                if (box.getX() < 0 || box.getX() + box.getWidth() > wanted + 0.5 || ((Element) each).getScrollWidth() > box.getWidth() + 1) out.append(" はみ出し ").append(each.getTextContent().strip());
                                if (row.equals(".tabs") && ((Element) each).closest(".middle") != null) continue;
                                if (top >= 0 && Math.abs(box.getY() - top) > 1) out.append(" 折り返し ").append(each.getTextContent().strip());
                                top = box.getY();
                            }
                        }
                        return out.toString();
                    });
                    assertEquals("", shown, code + " " + tab);
                }
                panel.toggle();
            } finally {
                back.run();
            }
        }
    }

    @Test
    @DisplayName("パネルのページを窓に直にコピーできない所（Vulkan）では、ゲームを狭めず、上に重ねる")
    void staysOnTopWhereItCannotDivide() {
        window.divides = false;
        panel.toggle();
        frames();
        panel.frameStarts();
        assertTrue(panel.showing());
        assertEquals(WIDTH, window.gameWidth());
        assertEquals(List.of(), window.widths);
    }

    @Test
    @DisplayName("ワールドを離れてパネルのページが先に閉じていても、閉じれば、計測も聞き手もゲームに残らない")
    void leavesNothingBehindWithoutItsPage() {
        panel.toggle();
        panel.frameStarts();
        frames();
        press(button("tab:time"));
        assertTrue(clock.running && window.watched);
        ClientWebManager.clearSession(DevPanel.ID);
        panel.toggle();
        assertFalse(clock.running);
        assertFalse(window.watched);
    }

    /** ページの無い、ふつうの画面。 */
    private static class Plain extends Screen {
        final Button deep = new Button(30, 40, 80, 20, "Deep");

        Plain() {
            super(Component.literal("Settings"));
            width = 1000;
            height = HEIGHT;
            addWidget(deep);
            addWidget(new Button(30, 80, 80, 20, "Far"));
        }
    }

    private static final class Button extends AbstractWidget {
        Button(int x, int y, int width, int height, String text) { super(x, y, width, height, Component.literal(text)); }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override protected void updateWidgetNarration(NarrationElementOutput to) {}
    }

    @Test
    @DisplayName("ページの無い画面では、その画面の部品を木で見せ、「選択」で部品を選べる。中身は、クラスと MOD と場所")
    void looksAtAnyScreenOfTheGame() {
        window.screen = new Plain();
        panel.toggle();
        frames();
        assertNull(panel.content().target());
        assertEquals("game:", SessionTesting.read(shown(), () -> ((io.github.bulixengine.web.HTMLSelectElement) shown().dom().querySelector("select")).getValue()));
        String tree = text("#tree_rows");
        assertTrue(tree.contains("Plain \"Settings\"") && tree.contains("Button \"Deep\"") && tree.contains("HUD"), tree);
        press(button("pick"));
        assertTrue(input.pressed(35, 45, 0));
        assertTrue(input.released(35, 45, 0));
        frames();
        assertTrue(text(".row.on").contains("Deep"), text(".row.on"));
        String details = text(".details");
        assertTrue(details.contains(Button.class.getName()) && details.contains("probe") && details.contains("30, 40 · 80 × 20"), details);
        assertEquals(0, SessionTesting.read(shown(), () -> shown().dom().querySelector(button("detail:style")).getBoundingClientRect().getHeight()), "スタイルは、ページの要素だけ");
        press(button("reload"));
        press(button("shut"));
        assertEquals(List.of("rebuild", "closeScreen"), window.done);
    }

    @Test
    @DisplayName("画面が替わると、前の画面の部品は残らない。ページが出れば、ページへ付いていく")
    void followsWhatIsInFront() {
        window.screen = new Plain();
        panel.toggle();
        frames();
        window.screen = null;
        frames();
        String tree = text("#tree_rows");
        assertTrue(!tree.contains("Deep") && tree.contains("probe:map"), tree);
        window.screen = new AbstractEnderScreen(Component.literal("probe"), PAGE, 400, 300) { };
        frames();
        assertEquals(page, panel.content().target());
    }

    @Test
    @DisplayName("「計測」のタブを出している間だけ集める。処理は長い順に並び、数と図が出る。止めると集めない")
    void showsTheTimeOfTheGame() {
        panel.toggle();
        frames();
        assertFalse(clock.running);
        press(button("tab:time"));
        assertTrue(clock.running);
        assertTrue(text(".numbers").contains("–"), "集め終わるまで、数は出さない");
        fakeSecond();
        frames();
        String tree = text("#times_rows");
        assertTrue(tree.indexOf("render") >= 0 && tree.indexOf("render") < tree.indexOf("tick") && tree.contains("mymod:map"), tree);
        String numbers = text(".numbers");
        for (String each : List.of("fps100", "frame10.0 ms", "gpu40%", "memory1.5 / 4.0 GB", "server–")) assertTrue(numbers.contains(each), numbers);
        assertTrue(SessionTesting.read(shown(), () -> shown().element("graph_bars").getAttribute("d")).length() > 20);
        press(button("time:slowest"));
        assertEquals("on", SessionTesting.read(shown(), () -> shown().dom().querySelector(button("time:slowest")).getAttribute("class")).strip());
        press(button("time:hold"));
        assertFalse(clock.running);
        press(button("time:clear"));
        assertTrue(clock.running && window.done.contains("clear"));
        press(button("tab:elements"));
        assertFalse(clock.running);
        press(button("tab:time"));
        panel.toggle();
        assertFalse(clock.running, "閉じたら、集めない");
    }

    @Test
    @DisplayName("「このページ」に切り替えると、ページを測る。読み直すと、帯と段ごとの時間が出て、段の割合の合計は全体になる。離れると、ページに何も残さない")
    void showsTheTimeOfThePage() {
        panel.toggle();
        frames();
        press(button("tab:time"));
        assertFalse(page.work().on(), "ゲーム全体を見ている間は、ページを測らない");
        press(button("time:page"));
        frames();
        assertFalse(clock.running);
        assertTrue(page.work().on());
        assertTrue(displayed("[data-if=opening_none]") && !displayed(".band") && !displayed("[data-if=time_none]"));
        press(button("time:reload"));
        assertTrue(window.done.contains("reload " + PAGE));
        page.work().asked();
        page.post(() -> page.loadLocalHtml(HTML, 400, 300));
        SessionTesting.step(page);
        page.work().end(WorkPart.DRAW, "", page.work().start(WorkPart.DRAW));
        second();
        String tree = text("#times_rows");
        assertTrue(displayed(".band") && !displayed("[data-if=opening_none]"), tree);
        assertTrue(tree.contains("enderframelib_devtools.time.page.open") && tree.contains("enderframelib_devtools.time.page.style"), tree);
        double[] band = SessionTesting.read(shown(), () -> {
            double end = 0, count = 0;
            for (var all = shown().dom().querySelectorAll(".strip .s").iterator(); all.hasNext(); count++) {
                Element each = (Element) all.next();
                assertEquals(end, percent(each, "left"), 0.2, "隙間なく並ぶ");
                end = percent(each, "left") + percent(each, "width");
            }
            return new double[] {count, end};
        });
        assertTrue(band[0] >= 3, "切れの数 " + band[0]);
        assertEquals(100, band[1], 0.3);
        assertNotNull(SessionTesting.read(shown(), () -> shown().dom().querySelector(".strip .longest")));
        press(button("time:game"));
        frames();
        assertFalse(page.work().on());
        assertTrue(clock.running && !displayed(".band") && !displayed("#page_numbers"));
        press(button("time:page"));
        frames();
        assertTrue(page.work().on());
        panel.toggle();
        assertFalse(page.work().on(), "閉じたら、測らない");
    }

    @Test
    @DisplayName("「このページ」を出している間に開いたページは、開くところから測る。ページを見ていなければ、そう言う")
    void measuresPagesThatOpenWhileTheTabIsShown() {
        panel.toggle();
        frames();
        press(button("tab:time"));
        press(button("time:page"));
        frames();
        SessionContext other = ClientWebManager.getOrCreateSession(OTHER);
        panel.opens(shown());
        panel.opens(other); // 本体は、ページを作る初めに知らせる
        assertTrue(other.work().on());
        assertFalse(shown().work().on(), "パネルのページは測らない");
        open(OTHER, "<p>later</p>");
        frames();
        chooseInTheList(OTHER);
        second();
        assertTrue(text("#times_rows").contains("enderframelib_devtools.time.page.built"), text("#times_rows"));
        chooseInTheList(GameLook.ID);
        frames();
        assertTrue(displayed("[data-if=time_no_page]") && !displayed("[data-if=opening_none]") && !displayed(".band") && !displayed("#page_numbers") && !displayed(button("time:reload")));
        assertEquals("", text("#times_rows"));
        assertFalse(other.work().on() || page.work().on());
    }

    /** ページの時間をまとめ直すまで。 */
    private void second() {
        try {
            Thread.sleep(1050);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        frames();
    }

    private static double percent(Element at, String side) { return Double.parseDouble(at.getAttribute("style").replaceAll(".*" + side + ":([0-9.]+)%.*", "$1")); }

    private static boolean displayed(String selector) {
        return SessionTesting.read(shown(), () -> {
            Element at = shown().dom().querySelector(selector);
            return at != null && at.getClientHeight() > 0;
        });
    }

    /** 1 秒を少し超える、同じ形のフレーム。 */
    private void fakeSecond() {
        FrameSections to = clock.times.sections();
        for (int i = 0; i < 120; i++) {
            to.startTick();
            to.push("tick");
            clock.now += 1_000_000;
            to.popPush("render");
            to.push("mymod:map");
            clock.now += 9_000_000;
            to.pop();
            to.pop();
            to.endTick();
        }
    }

    @Test
    @DisplayName("パネルの上の入力は、全てパネルが取る。外の入力は取らない")
    void takesTheInputOverIt() {
        panel.toggle();
        frames();
        int left = place().left();
        assertTrue(panel.covers(left + 20, 100));
        assertFalse(panel.covers(left - 20, 100));
        assertTrue(input.pressed(left + 20, HEIGHT - 5, 1));
        assertTrue(input.dragged(5, 5), "外へ動かしても、離すまではパネルのもの");
        assertTrue(input.released(5, 5, 1));
        assertTrue(input.wheel(left + 20, 100, 0, 1));
        assertTrue(input.typed("a"), "パネルを押した後の文字は、下の画面に届かない");
        assertFalse(input.pressed(5, 5, 0));
        assertFalse(input.released(5, 5, 0));
        assertFalse(input.wheel(5, 5, 0, 1));
        assertFalse(input.typed("a"));
    }

    @Test
    @DisplayName("「選択」を押してからページの要素を押すと、ページには届かず、木がその行まで開き、書いてあるスタイルが出る")
    void picksAnElementOfThePage() {
        List<String> clicked = new ArrayList<>();
        page.post(() -> page.element("buy").addEventListener("click", e -> clicked.add("click")));
        panel.toggle();
        frames();
        press(button("pick"));
        assertTrue(panel.picking());
        assertTrue(panel.covers(40, 50), "選ぶ間は、ページにポインターが無いことにする");
        panel.marks().clear(); // 26 では、フレームが始まってからページを描くまでの間に、押したことが届く
        assertTrue(input.pressed(40, 50, 0));
        assertTrue(input.released(40, 50, 0));
        assertFalse(panel.picking());
        frames();
        assertEquals(List.of(), clicked);
        assertTrue(text(".row.on").contains("<button id=\"buy\""), text(".row.on"));
        String details = text(".details");
        assertTrue(details.indexOf("style=\"…\"") < details.indexOf("#buy") && details.indexOf("#buy") < details.indexOf("panel.computed"), "直せる規則が先: " + details);
        assertTrue(details.contains("80 × 40") && details.contains("color: red"), details);
        press(button("detail:attributes"));
        assertTrue(text(".details").contains("onclick: buy"), text(".details"));
        press(button("detail:box"));
        assertEquals("66 × 36", text(".box .content"), "ボタンの枠と余白を除いた分");
    }

    @Test
    @DisplayName("木の行を押すと選び、▸ で開け閉めする。選んだ後は、矢印のキーで動ける")
    void walksTheTree() {
        panel.toggle();
        frames();
        assertEquals("8", text(".tabs small"), "閉じた枝の中も数える");
        press(".row:nth-child(5)");
        assertTrue(text(".row.on").contains("id=\"top\""), text(".row.on"));
        assertTrue(panel.content().key(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, 0));
        frames();
        assertTrue(text(".row.on").contains("id=\"buy\""), text(".row.on"));
        assertTrue(panel.content().key(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0));
        assertTrue(panel.content().key(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0));
        frames();
        assertTrue(text(".row.on").startsWith("▸"), text(".row.on"));
        assertFalse(text("#tree_rows").contains("id=\"buy\""));
        press(button("tab:tools"));
        assertFalse(panel.content().key(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN, 0), "木を出していない間は、使わない");
    }

    @Test
    @DisplayName("ページが変わると、木にも出る。変わらなければ、読み直さない")
    void followsThePage() {
        panel.toggle();
        frames();
        var row = SessionTesting.read(shown(), () -> shown().dom().querySelector(".row"));
        frames();
        assertEquals(row, SessionTesting.read(shown(), () -> shown().dom().querySelector(".row")));
        page.post(() -> page.element("p").setTextContent("changed"));
        frames();
        assertTrue(text("#tree_rows").contains("changed"), text("#tree_rows"));

        page.post(() -> page.loadLocalHtml(HTML.replace("text", "read again"), 400, 300));
        SessionTesting.step(page);
        frames();
        assertTrue(text("#tree_rows").contains("read again"), "初めから読み直したページも、枝を開いて出す: " + text("#tree_rows"));
    }

    @Test
    @DisplayName("欄で別のページを選べる。パネル自身は並ばず、ページの一覧にも入らない。題の無いページも、名前で分かる")
    void choosesAnotherPage() {
        SessionContext other = open(OTHER, "<p id=q>other</p>");
        panel.toggle();
        frames();
        assertEquals(page, panel.content().target());
        String options = text("select");
        assertTrue(options.contains("Shop") && options.contains(OTHER) && !options.contains(DevPanel.ID), options);
        assertEquals(PAGE, SessionTesting.read(shown(), () -> ((io.github.bulixengine.web.HTMLSelectElement) shown().dom().querySelector("select")).getValue()));
        assertFalse(OpenPage.all().stream().anyMatch(p -> p.session().sessionId().equals(DevPanel.ID)));
        chooseInTheList(OTHER);
        assertEquals(other, panel.content().target());
        assertTrue(text("#tree_rows").contains("id=\"q\""), text("#tree_rows"));
        press(button("shut"));
        press(button("reload"));
        assertEquals(List.of("close " + OTHER, "reload " + OTHER), window.done);
        assertEquals("enderframelib_devtools.panel.reload.made", text(".notice"));
    }

    @Test
    @DisplayName("欄で選んだページが閉じると、一番手前のページに戻る。欄の選択も同じページになる")
    void leavesAPageThatWasClosed() {
        SessionContext other = open(OTHER, "<p id=q>other</p>");
        panel.toggle();
        frames();
        chooseInTheList(OTHER);
        assertEquals(other, panel.content().target());
        ClientWebManager.clearSession(OTHER);
        frames();
        assertEquals(page, panel.content().target());
        assertEquals(PAGE, SessionTesting.read(shown(), () -> ((io.github.bulixengine.web.HTMLSelectElement) shown().dom().querySelector("select")).getValue()));
    }

    /** 使う人が、欄で {@code id} を選ぶ。 */
    private void chooseInTheList(String id) {
        shown().post(() -> {
            var select = (io.github.bulixengine.web.HTMLSelectElement) shown().dom().querySelector("select");
            select.setValue(id);
            select.dispatchEvent(SessionTesting.event(shown().dom(), "change"));
        });
        frames();
    }

    @Test
    @DisplayName("ページが 1 つも無いワールドで開くと、ツールから始まり、欄はゲームの画面。ページが出れば、それを見る")
    void startsWithTheToolsInAnEmptyWorld() {
        ClientWebManager.clearSession(PAGE);
        panel.content().openedAlone();
        panel.toggle();
        for (int i = 0; i < 4; i++) {
            time += 400;
            panel.frame(place(), window.x, window.y, time);
            SessionTesting.step(shown());
        }
        assertTrue(SessionTesting.read(shown(), () -> shown().dom().querySelector(button("tool:devkit")).getBoundingClientRect().getHeight() > 0));
        assertTrue(text("select").startsWith("enderframelib_devtools.panel.game"), text("select"));
        page = open(PAGE, HTML);
        frames();
        assertEquals(page, panel.content().target());
        assertTrue(text("select").contains("Shop"), text("select"));
    }

    @Test
    @DisplayName("エラーのタブは、数と、直す所と、何が誤りかを出す")
    void listsTheProblems() {
        panel.toggle();
        frames();
        assertEquals("", text(".tabs b"));
        found.add(new PageProblem(ProblemKind.FILE, "gone.css", "", "mymod:ui/shop.html", 12, 3));
        press(button("tab:problems"));
        assertEquals("1", text(".tabs b"));
        assertEquals("mymod:ui/shop.html:12", text(".bad .code"));
        assertTrue(text(".bad").endsWith("×3"), text(".bad"));
    }

    @Test
    @DisplayName("ツールのボタンは、名前どおりのツールを動かし、答えをパネルに出す")
    void runsTheTools() {
        panel.toggle();
        frames();
        press(button("tab:tools"));
        assertEquals(0, SessionTesting.read(shown(), () -> shown().dom().querySelector(button("tool:profile.stop")).getBoundingClientRect().getHeight()), "測っていない間は、やめるボタンを出さない");
        press(button("tool:profile.start"));
        press(button("tool:test/shop"));
        assertEquals("answer of test/shop", text(".output p"));
        press(button("copy"));
        assertEquals(List.of("tool profile.start", "tool test/shop", "copy answer of test/shop"), window.done);
    }

    @Test
    @DisplayName("上のボタン: 重ねる形にするとページの幅が戻り、「閉じる」でパネルが閉じる。端をつかむと幅が変わる")
    void changesItsShape() {
        panel.toggle();
        frames();
        press(button("side"));
        assertEquals(WIDTH, window.gameWidth());
        press(button("side"));
        int left = place().left();
        assertTrue(input.pressed(left, 300, 0));
        assertTrue(input.dragged(left - 100, 300));
        assertEquals(left, window.gameWidth(), "動かしている間は、組み直さない");
        assertTrue(input.released(left - 100, 300, 0));
        assertEquals(left - 100, window.gameWidth());
        shown().post(() -> ((io.github.bulixengine.web.HTMLElement) shown().dom().querySelector(button("hide"))).click());
        assertFalse(panel.showing());
        assertNull(shown());
    }
}
