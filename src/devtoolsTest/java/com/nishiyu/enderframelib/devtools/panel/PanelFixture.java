package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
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
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

/** F12 のパネルを、実物の {@code panel.html} で、Minecraft の窓なしで動かす道具。 */
abstract class PanelFixture {
    static final String PAGE = "devtools_panel_page", OTHER = "devtools_panel_other";
    static final String HTML = "<title>Shop</title><style>body{margin:0}#buy{position:absolute;left:20px;top:30px;width:80px;height:40px;color:red}</style>"
            + "<main id=top><button id=buy style='opacity: 1' onclick=buy>Buy</button><p id=p>text</p></main>";
    static final int WIDTH = 1500, HEIGHT = 800;

    /** ページの画面が開いている窓。GUI の 1 単位が 1 CSS px。 */
    static final class Window extends PanelWindow {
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

    static final KeyMapping KEY = new KeyMapping("key.devpaneltest", GLFW.GLFW_KEY_F12, "key.categories.misc");

    final Window window = new Window();
    final List<PageProblem> found = new ArrayList<>();
    int asked;
    boolean checks;
    int checked = -1;
    final PanelProblems problems = new PanelProblems() {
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
    final PanelTools tools = new PanelTools() {
        @Override
        public void run(String name, Consumer<Component> say) {
            window.done.add("tool " + name);
            say.accept(Component.literal("answer of " + name));
        }

        @Override public Map<String, Object> state() { return Map.of("measuring", false, "not_measuring", true, "tests", List.of(Map.of("name", "shop")), "ai_off", true); }
    };
    /** 集める所の代わり。 */
    final class Clock implements FrameSource {
        long now = 1;
        final FrameTimes times = new FrameTimes(() -> now);
        boolean running;

        @Override public FrameTimes times() { return times; }

        @Override public void run() { running = true; }

        @Override public void leave() { running = false; }

        @Override public void clear() { window.done.add("clear"); }

        @Override public Around around() { return new Around(40, 0, 1_500_000_000L, 4_000_000_000L, 12); }
    }

    final Clock clock = new Clock();
    final DevPanel panel = new DevPanel();
    final DevPanel.Input input = panel.new Input();
    SessionContext page;
    long time = 1000;

    @BeforeEach
    void start() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/panel.html")) {
            SourcedText text = SourcedText.own(new String(in.readAllBytes(), StandardCharsets.UTF_8), "enderframelib_devtools:enderframe_ui/panel.html");
            McResourceText.client(name -> name.equals(text.at()) ? text : look(name));
        }
        ClientTemplateManager.clearCache();
        panel.start(window, KEY, problems, tools, clock);
        page = open(PAGE, HTML);
    }

    /** パネルの見た目（初めの物か、組み込みのテーマ）と、{@link #PAGES} の店のページ。 */
    static @Nullable SourcedText look(String name) {
        if (name.equals("mymod:enderframe_ui/shop.html")) return SourcedText.own("<p>{{gold}}</p><p data-for='g in goods'>{{g.name}}</p><button onclick='buy:3'>Buy</button>", name);
        if (McResources.theme(name) != null) return SourcedText.own(McResources.theme(name), name);
        if (!name.equals("enderframelib_devtools:enderframe_ui/panel.css")) return null;
        try (InputStream in = PanelFixture.class.getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/panel.css")) {
            return SourcedText.own(new String(in.readAllBytes(), StandardCharsets.UTF_8), name);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void stop() {
        for (String id : List.of(DevPanel.ID, PAGE, OTHER)) ClientWebManager.clearSession(id);
        McResourceText.client(null);
        McResourceText.folder(null);
        ClientTemplateManager.clearCache();
    }

    static SessionContext open(String id, String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.post(() -> session.loadLocalHtml(html, 400, 300));
        SessionTesting.step(session);
        return session;
    }

    /** プレイヤーが決めた、パネルの幅（決めていなければ 0）。 */
    int wanted;

    PanelPlace place() { return PanelPlace.of(WIDTH, HEIGHT, 1, wanted, 1, 1); }

    /** 描く側の 1 フレーム（絵は描かない）。 */
    void frame() {
        time += 400;
        panel.marks().clear();
        if (window.screen instanceof AbstractEnderScreen) panel.drawn(page, 0, 0, 1);
        if (!panel.showing()) return;
        panel.frame(place(), window.x, window.y, time);
        SessionTesting.step(page);
        SessionTesting.step(shown());
    }

    void frames() { for (int i = 0; i < 4; i++) frame(); }

    static SessionContext shown() { return ClientWebManager.getSession(DevPanel.ID); }

    static String text(String selector) {
        return SessionTesting.read(shown(), () -> {
            var el = shown().dom().querySelector(selector);
            return el == null ? null : el.getTextContent().strip();
        });
    }

    /** パネルの中の要素の真ん中を、見える所まで送ってから、窓の上で押して離す。 */
    void press(String selector) {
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

    /** 出ているパネルの端をつかんで、この幅にする。 */
    void widen(int width) {
        int left = place().left();
        assertTrue(input.pressed(left, 300, 0));
        assertTrue(input.dragged(WIDTH - width, 300));
        assertTrue(input.released(WIDTH - width, 300, 0));
        wanted = width;
        frames();
    }

    /** 要素の真ん中に、ポインターを乗せる。 */
    void over(String selector) {
        var box = SessionTesting.read(shown(), () -> shown().dom().querySelector(selector).getBoundingClientRect());
        window.x = place().left() + box.getX() + box.getWidth() / 2;
        window.y = box.getY() + box.getHeight() / 2;
        frames();
    }

    /** パネルの欄を押し、本物のキーと同じ口から打つ。 */
    void type(String selector, String text) {
        press(selector);
        for (char c : text.toCharArray()) assertTrue(input.typed(String.valueOf(c)));
        frames();
    }

    boolean key(int code) { return panel.key(new KeyPress(window.screen, code, 0, 0)); }

    static int count(String selector) { return SessionTesting.read(shown(), () -> shown().dom().querySelectorAll(selector).getLength()); }

    static String button(String action) { return "[onclick='" + action + "']"; }

    static final String CSS = ".b {\n  color: red;\n  opacity: 1;\n}\n";

    @TempDir Path game;

    /** 置いたページを開き、ボタンを選んで「スタイル」を出す。 */
    Path showStyles() throws IOException {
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

    void chooseTheButton() {
        panel.content().choose(new PageMarks.OnPage(page, SessionTesting.read(page, () -> page.view().elements().handle(page.element("buy")))));
        frames();
    }

    String color() { return SessionTesting.read(page, () -> page.dom().getDefaultView().getComputedStyle(page.element("buy")).getPropertyValue("color")); }

    /** 「スタイル」の、{@code name} の行の中（{@code part}）のセレクター。 */
    static String line(String name, String part) {
        return SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.own")) {
                if (each instanceof Element row && row.getTextContent().contains(name + ":")) return part + "[onclick='" + row.querySelector(part).getAttribute("onclick") + "']";
            }
            throw new AssertionError(name);
        });
    }

    static final String INPUT = ".details input:not([hidden])";

    static String placeOf(String selector) {
        return SessionTesting.read(shown(), () -> {
            for (var each : shown().dom().querySelectorAll(".details p.head")) {
                if (each instanceof Element head && head.querySelector(".n").getTextContent().equals(selector)) return head.querySelector(".place").getTextContent();
            }
            return null;
        });
    }

    boolean control(int code) { return panel.key(new KeyPress(window.screen, code, 0, GLFW.GLFW_MOD_CONTROL)); }

    String onPage(String selector) {
        return SessionTesting.read(page, () -> page.dom().querySelector(selector) instanceof Element at ? at.getOuterHTML() : null);
    }

    static String fieldText() { return SessionTesting.read(shown(), () -> ((HTMLInputElement) shown().dom().querySelector(INPUT)).getValue()); }

    static boolean displayed(String selector) {
        return SessionTesting.read(shown(), () -> {
            Element at = shown().dom().querySelector(selector);
            return at != null && at.getClientHeight() > 0;
        });
    }

    static final List<KnownPage> PAGES = List.of(new KnownPage("mymod:shop", false, "mod/mymod"), new KnownPage("other:empty", false, "file/pack"), new KnownPage("mymod:rules", false, "mod/mymod"));

    /** 「ページ」のタブに、3 つのページを並べる。 */
    void showPages() {
        McResourceText.folder(null);
        window.pages = PAGES;
        panel.toggle();
        frames();
        press(button("tab:pages"));
    }

    /** ページの時間をまとめ直すまで。 */
    void second() {
        try {
            Thread.sleep(1050);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        frames();
    }

    /** 1 秒を少し超える、同じ形のフレーム。 */
    void fakeSecond() {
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
}
