package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.dom.control.ControlHint;
import io.github.bulixengine.host.KeyMods;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ページの部品（EF15-1）: 動かせる窓・右クリックのメニュー・ツールチップ・色の選択を、画面と同じ入力の口から使う。 */
class PageControlsTest {
    private static final String ID = "page_controls_test";
    private static final int WIDTH = 400, HEIGHT = 300, LEFT = 0, RIGHT = 1;

    private SessionContext page;
    private final List<String> log = new ArrayList<>();

    private void open(String body, PageControl... controls) {
        page = ClientWebManager.getOrCreateSession(ID);
        page.loadLocalHtml("<html><head><style>body { margin: 0 } button { height: 20px } [popover] { padding: 0; border: 0 }</style></head><body>" + body + "</body></html>", WIDTH, HEIGHT);
        page.input().setLocalEventCallback((session, element, event, action, value) -> log.add(action));
        step();
        for (PageControl control : controls) page.stateStore().addControl(control);
        step();
    }

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private void step() { SessionTesting.step(page); }

    private <T> T read(Supplier<T> read) { return SessionTesting.read(page, read); }

    private Element el(String id) { return page.element(id); }

    private DOMRect rect(String id) { return read(() -> el(id).getBoundingClientRect()); }

    private double[] middle(String id) {
        DOMRect r = rect(id);
        return new double[] {r.getX() + r.getWidth() / 2, r.getY() + r.getHeight() / 2};
    }

    private void press(double x, double y, int button) {
        page.input().press(x, y, button);
        step();
    }

    private void release(double x, double y, int button) {
        page.input().release(x, y, button);
        step();
    }

    private void click(String id, int button) {
        double[] at = middle(id);
        press(at[0], at[1], button);
        release(at[0], at[1], button);
    }

    private boolean key(int key) { return key(key, 0); }

    private boolean key(int key, int mods) {
        boolean used = page.input().key(key, 0, mods, true, false);
        page.input().key(key, 0, mods, false, false);
        step();
        return used;
    }

    private void focus(String id) {
        read(() -> {
            el(id).focus();
            return null;
        });
        step();
    }

    private String focused() {
        Element at = read(() -> page.dom().getActiveElement());
        return at == null || "body".equals(at.getLocalName()) ? "" : at.getId();
    }

    private boolean isOpen(String id) { return read(() -> el(id).matches(":popover-open")); }

    private void assertInside(String id) {
        DOMRect r = rect(id);
        assertTrue(r.getLeft() >= 0 && r.getTop() >= 0 && r.getRight() <= page.width() && r.getBottom() <= page.height(), id + " がはみ出している: " + r);
    }

    // ------------------------------------------------------------------ 窓

    private static final String WINDOWS = """
            <div id="bag" class="window" style="position: absolute; left: 20px; top: 30px; width: 100px; height: 80px"><h2 id="title" style="margin: 0; height: 20px">Bag <button id="x" onclick="shut">x</button></h2><p id="text">text</p></div>
            <div id="map" class="window" style="position: absolute; left: 60px; top: 50px; width: 100px; height: 80px"><h2 id="maptitle" style="margin: 0; height: 20px">Map</h2></div>""";
    private static final PageControl WINDOW = PageControl.window(".window", "h2");

    @Test
    @DisplayName("窓は、題を引いた分だけ動く。何も無い所の上を引いても付いてきて、ページの端で止まり、離すと止まる")
    void aWindowFollowsItsTitle() {
        open(WINDOWS, WINDOW);
        press(25, 35, LEFT);
        page.input().move(225, 135);
        step();
        assertEquals(new DOMRect(220, 130, 100, 80), rect("bag"));
        page.input().move(399, 299); // 下には何も無い
        step();
        assertEquals(new DOMRect(300, 220, 100, 80), rect("bag"));
        page.input().move(-50, -50);
        step();
        assertEquals(new DOMRect(0, 0, 100, 80), rect("bag"));
        release(65, 75, LEFT);
        assertEquals(new DOMRect(60, 70, 100, 80), rect("bag"));
        page.input().move(200, 200);
        step();
        assertEquals(new DOMRect(60, 70, 100, 80), rect("bag"));
    }

    @Test
    @DisplayName("題の中のボタンと、題でない所と、右ボタンでは動かない")
    void onlyTheHandleMoves() {
        open(WINDOWS, WINDOW);
        DOMRect before = rect("bag");
        for (String id : List.of("x", "text")) {
            double[] at = middle(id);
            press(at[0], at[1], LEFT);
            page.input().move(200, 200);
            release(200, 200, LEFT);
        }
        press(25, 35, RIGHT);
        page.input().move(200, 200);
        release(200, 200, RIGHT);
        assertEquals(before, rect("bag"));
        click("x", LEFT);
        assertEquals(List.of("shut"), log);
    }

    @Test
    @DisplayName("窓は、題にフォーカスして矢印キーでも動く。Shift で細かく")
    void theArrowKeysMoveTheWindow() {
        open(WINDOWS, WINDOW);
        key(GLFW.GLFW_KEY_TAB);
        assertEquals("title", focused());
        assertTrue(key(GLFW.GLFW_KEY_RIGHT));
        key(GLFW.GLFW_KEY_DOWN);
        key(GLFW.GLFW_KEY_LEFT, KeyMods.SHIFT);
        assertEquals(new DOMRect(35, 46, 100, 80), rect("bag"));
        for (int i = 0; i < 10; i++) key(GLFW.GLFW_KEY_UP);
        assertEquals(new DOMRect(35, 0, 100, 80), rect("bag"));
        assertEquals("title", focused());
        assertEquals(List.of(ControlHint.WINDOW), read(() -> page.input().hints(el("title"))));
    }

    @Test
    @DisplayName("触った窓が手前に来る")
    void theUsedWindowComesToTheFront() {
        open(WINDOWS, WINDOW);
        assertEquals("map", at(100, 90));
        press(25, 100, LEFT);
        release(25, 100, LEFT);
        assertEquals("bag", at(100, 90));
        focus("maptitle");
        assertEquals("map", at(100, 90));
    }

    private String at(double x, double y) {
        return read(() -> page.view().elements().resolve(page.input().hitAt(x, y).orElseThrow().element()).orElseThrow().closest(".window").getId());
    }

    @Test
    @DisplayName("ページが小さくなる・窓が大きくなると、ページの中へ寄る。値がスタイルを書き直しても、動かした所に残る")
    void staysInsideThePage() {
        open(WINDOWS.replace("width: 100px; height: 80px\"><h2 id=\"title\"", "width: 100px; height: {{h}}px\"><h2 id=\"title\""), WINDOW);
        page.stateStore().set("h", 80);
        step();
        focus("title");
        for (int i = 0; i < 30; i++) key(GLFW.GLFW_KEY_RIGHT);
        for (int i = 0; i < 30; i++) key(GLFW.GLFW_KEY_DOWN);
        assertEquals(new DOMRect(300, 220, 100, 80), rect("bag"));
        page.stateStore().set("h", 120);
        step();
        step();
        assertEquals(new DOMRect(300, 180, 100, 120), rect("bag"));
        page.requestResize(250, 200);
        step();
        step();
        assertEquals(new DOMRect(150, 80, 100, 120), rect("bag"));
    }

    // ------------------------------------------------------------------ メニュー

    private static final String ROWS = """
            <button id="first">first</button>
            <div id="row1" class="row" style="height: 30px; width: 390px">one <menu id="menu1" class="row-menu" popover><li><button id="use1" onclick="use:1">Use</button></li><li><button id="no1" disabled>No</button></li><li><button id="drop1" onclick="drop:1">Drop</button></li></menu></div>
            <div id="row2" class="row" style="height: 30px"><button id="in2">two</button></div>
            <menu id="shared" class="row-menu" popover><li id="item" role="menuitem" onclick="shared">Shared</li></menu>""";
    private static final PageControl MENU = PageControl.menu(".row", ".row-menu");

    @Test
    @DisplayName("右クリックで、その行のメニューがマウスの所に開く。無ければ外のメニュー。選ぶと動作が 1 度起きて閉じる")
    void aRightClickOpensTheMenu() {
        open(ROWS, MENU);
        press(30, 30, RIGHT);
        release(30, 30, RIGHT);
        assertTrue(isOpen("menu1"));
        assertEquals(30, rect("menu1").getX());
        assertEquals(30, rect("menu1").getY());
        assertEquals("use1", focused());
        click("drop1", LEFT);
        assertFalse(isOpen("menu1"));
        click("row2", RIGHT);
        assertTrue(isOpen("shared"));
        click("item", LEFT);
        assertFalse(isOpen("shared"));
        assertEquals(List.of("drop:1", "shared"), log);
    }

    @Test
    @DisplayName("ページの端では、メニューは内側へ開く。ページより長ければ、中でスクロールする")
    void theMenuStaysInsideThePage() {
        open(ROWS + "<div id='low' class='row' style='position: absolute; right: 0; bottom: 0; width: 40px; height: 20px'>low</div>", MENU);
        press(398, 298, RIGHT);
        release(398, 298, RIGHT);
        assertTrue(isOpen("shared"));
        assertInside("shared");
        read(() -> {
            el("shared").setInnerHTML("<li role='menuitem'>more</li>".repeat(40));
            return null;
        });
        step();
        step();
        assertInside("shared"); // 開いている間に、中身が増えた
        press(20, 30, RIGHT);
        release(20, 30, RIGHT);
        press(398, 298, RIGHT);
        release(398, 298, RIGHT);
        assertInside("shared");
        assertEquals(HEIGHT, rect("shared").getHeight());
    }

    @Test
    @DisplayName("キーボードだけで、開き・選び・閉じ、フォーカスは元の所へ戻る")
    void theKeyboardUsesTheMenu() {
        open(ROWS, MENU);
        focus("first");
        key(GLFW.GLFW_KEY_TAB);
        assertEquals("row1", focused(), "フォーカスできるものの無い行にも届く");
        assertEquals(List.of(ControlHint.MENU), read(() -> page.input().hints(el("row1"))));
        assertTrue(key(GLFW.GLFW_KEY_MENU));
        assertEquals("use1", focused());
        key(GLFW.GLFW_KEY_DOWN);
        assertEquals("drop1", focused(), "使えない項目は飛ばす");
        key(GLFW.GLFW_KEY_DOWN);
        assertEquals("use1", focused());
        key(GLFW.GLFW_KEY_END);
        assertEquals("drop1", focused());
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE), "Esc はメニューだけを閉じる（画面は閉じない）");
        assertFalse(isOpen("menu1"));
        assertEquals("row1", focused());
        key(GLFW.GLFW_KEY_F10, KeyMods.SHIFT);
        key(GLFW.GLFW_KEY_ENTER);
        assertEquals(List.of("use:1"), log);
        assertEquals("row1", focused());
        focus("in2");
        assertEquals(List.of(ControlHint.MENU), read(() -> page.input().hints(el("in2"))));
        key(GLFW.GLFW_KEY_MENU);
        assertEquals("item", focused());
        key(GLFW.GLFW_KEY_SPACE);
        assertEquals(List.of("use:1", "shared"), log);
        assertFalse(key(GLFW.GLFW_KEY_ESCAPE));
        key(GLFW.GLFW_KEY_MENU);
        key(GLFW.GLFW_KEY_TAB);
        assertFalse(isOpen("shared"));
    }

    @Test
    @DisplayName("外を押すと、どのボタンでも、何も無い所でも、メニューが閉じる。ほかの行の右クリックは、そちらを開く")
    void aPressOutsideClosesTheMenu() {
        open(ROWS, MENU);
        click("row1", RIGHT);
        press(390, 290, LEFT); // 何も無い所
        assertFalse(isOpen("menu1"));
        release(390, 290, LEFT);
        assertEquals("", focused());
        press(300, 30, RIGHT);
        release(300, 30, RIGHT);
        press(380, 60, RIGHT);
        release(380, 60, RIGHT);
        assertFalse(isOpen("menu1"));
        assertTrue(isOpen("shared"));
        click("first", LEFT);
        assertFalse(isOpen("shared"));
        assertEquals("first", focused());
    }

    @Test
    @DisplayName("後から足した行にも効き、部品を外せば開かない。ページが取り消した右クリックでは開かない")
    void newRowsAndRemovedControls() {
        open("<div id='list'></div>" + ROWS, MENU);
        read(() -> {
            el("list").setInnerHTML("<div id='late' class='row' style='height: 20px'>late</div>");
            return null;
        });
        step();
        assertEquals("0", read(() -> el("late").getAttribute("tabindex")));
        click("late", RIGHT);
        assertTrue(isOpen("menu1") || isOpen("shared"));
        key(GLFW.GLFW_KEY_ESCAPE);
        read(() -> {
            el("row2").addEventListener("contextmenu", e -> e.preventDefault());
            return null;
        });
        click("row2", RIGHT);
        assertFalse(isOpen("shared"));
        page.stateStore().removeControl(MENU);
        step();
        click("row1", RIGHT);
        assertFalse(isOpen("menu1"));
    }

    // ------------------------------------------------------------------ ツールチップ

    private static final String TIPS = """
            <button id="first">first</button>
            <span id="heart" class="tipped" style="display: inline-block; width: 40px; height: 20px">heart</span>
            <div id="tip" popover="manual" style="width: 90px; height: 40px"><b>Health</b> 20</div>""";
    private static final PageControl TIP = PageControl.tooltip(".tipped", "#tip");

    private void after(int ms) { SessionTesting.step(page, page.nowMs() + ms); }

    private void hover(String id) {
        double[] at = middle(id);
        page.input().hover(at[0], at[1]);
        step();
    }

    @Test
    @DisplayName("マウスを止めて少し後に出て、ツールチップの上でも消えず、離れると消える")
    void theTooltipFollowsTheMouse() {
        open(TIPS, TIP);
        hover("heart");
        after(300);
        assertFalse(isOpen("tip"));
        after(300);
        assertTrue(isOpen("tip"));
        assertEquals(rect("heart").getBottom() + 4, rect("tip").getY());
        hover("tip");
        after(1000);
        assertTrue(isOpen("tip"));
        hover("first");
        after(200);
        assertFalse(isOpen("tip"));
        assertFalse(key(GLFW.GLFW_KEY_ESCAPE));
    }

    @Test
    @DisplayName("キーボードでフォーカスしたときにも出て、Esc で消える。読み上げは、ツールチップの文も読む")
    void theTooltipFollowsTheFocus() {
        open(TIPS, TIP);
        page.narrate(true);
        key(GLFW.GLFW_KEY_TAB);
        key(GLFW.GLFW_KEY_TAB);
        assertEquals("heart", focused());
        assertTrue(isOpen("tip"));
        assertEquals("Health 20", page.frame().speech().words().description());
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        assertFalse(isOpen("tip"));
        assertFalse(key(GLFW.GLFW_KEY_ESCAPE));
        key(GLFW.GLFW_KEY_TAB, KeyMods.SHIFT);
        key(GLFW.GLFW_KEY_TAB);
        assertTrue(isOpen("tip"));
        key(GLFW.GLFW_KEY_TAB, KeyMods.SHIFT);
        assertFalse(isOpen("tip"));
    }

    @Test
    @DisplayName("下に入らなければ上に出て、右の端でもはみ出さない")
    void theTooltipStaysInsideThePage() {
        open(TIPS + "<span id='low' class='tipped' style='position: absolute; right: 0; bottom: 0; width: 40px; height: 20px'>low</span>", TIP);
        hover("low");
        after(600);
        assertTrue(isOpen("tip"));
        assertInside("tip");
        assertEquals(rect("low").getY() - 4, rect("tip").getBottom());
    }

    // ------------------------------------------------------------------ 色

    private static final String COLOR = "<button id='first'>first</button><input id='tint' type='color' value='#3c44aa' data-model='tint' onchange='changed'>";
    private static final PageControl PICKER = PageControl.colorPicker("#tint");

    private Element part(String selector) { return read(() -> page.dom().querySelector(".mc-color-picker" + selector)); }

    private String value() { return read(() -> ((HTMLInputElement) el("tint")).getValue()); }

    private double[] point(Element el, double x, double y) {
        DOMRect r = read(el::getBoundingClientRect);
        return new double[] {r.getX() + r.getWidth() * x, r.getY() + r.getHeight() * y};
    }

    @Test
    @DisplayName("色の欄をクリックすると開き、押した所の色が欄と data-model に入り、閉じると change が 1 度起きる")
    void theMousePicksAColor() {
        open(COLOR, PICKER);
        click("tint", LEFT);
        double[] corner = point(part(" .mc-color-area"), 1, 0), red = point(part(" .mc-color-hue"), 0, 0.5);
        press(corner[0] - 20, corner[1] + 20, LEFT);
        assertNotEquals("#3c44aa", value());
        page.input().move(corner[0] + 100, corner[1] - 100); // 面の外へ引いても、端の色
        release(corner[0] + 100, corner[1] - 100, LEFT);
        press(red[0], red[1], LEFT);
        release(red[0], red[1], LEFT);
        assertEquals("#ff0000", value());
        assertEquals("#ff0000", page.stateStore().get("tint"));
        assertEquals(List.of(), log);
        click("tint", LEFT);
        assertNull(part(""));
        assertEquals(List.of("changed"), log);
    }

    @Test
    @DisplayName("キーボードだけで、色を選んで閉じられる。フォーカスは窓の外へ出ず、閉じると欄へ戻る")
    void theKeyboardPicksAColor() {
        open(COLOR, PICKER);
        focus("tint");
        assertEquals(List.of(ControlHint.COLOR), read(() -> page.input().hints(el("tint"))));
        assertTrue(key(GLFW.GLFW_KEY_SPACE));
        Element area = part(" .mc-color-area");
        assertEquals(area, read(() -> page.dom().getActiveElement()));
        assertEquals(List.of(ControlHint.SLIDER), read(() -> page.input().hints(area)));
        for (int i = 0; i < 11; i++) key(GLFW.GLFW_KEY_RIGHT, KeyMods.SHIFT);
        for (int i = 0; i < 11; i++) key(GLFW.GLFW_KEY_UP, KeyMods.SHIFT);
        key(GLFW.GLFW_KEY_TAB);
        for (int i = 0; i < 40; i++) key(GLFW.GLFW_KEY_LEFT, KeyMods.SHIFT);
        assertEquals("#ff0000", value());
        key(GLFW.GLFW_KEY_TAB);
        key(GLFW.GLFW_KEY_TAB);
        key(GLFW.GLFW_KEY_RIGHT);
        key(GLFW.GLFW_KEY_DOWN);
        key(GLFW.GLFW_KEY_ENTER);
        assertEquals("#5e7c16", value(), "2 段目の 2 つ目（緑）");
        key(GLFW.GLFW_KEY_TAB);
        assertEquals(area, read(() -> page.dom().getActiveElement()));
        assertTrue(key(GLFW.GLFW_KEY_ESCAPE));
        assertNull(part(""));
        assertEquals("tint", focused());
        assertEquals(List.of("changed"), log);
    }

    @Test
    @DisplayName("色のコードを打っても選べる。途中の字では変わらない")
    void aCodeCanBeTyped() {
        open(COLOR, PICKER);
        click("tint", LEFT);
        key(GLFW.GLFW_KEY_TAB);
        key(GLFW.GLFW_KEY_TAB);
        read(() -> {
            ((HTMLInputElement) part(" .mc-color-hex")).select();
            return null;
        });
        for (String each : "#80c71f".split("")) {
            assertEquals("#3c44aa", value());
            page.input().text(each);
            step();
        }
        assertEquals("#80c71f", value());
        assertEquals("true", read(() -> part(" button[value='#80c71f']").getAttribute("aria-pressed")));
        click("first", LEFT);
        assertNull(part(""));
        assertEquals(List.of("changed"), log);
    }

    @Test
    @DisplayName("ページの端でもはみ出さず、ページが小さくなれば閉じる。部品を付けない欄は、何も開かない")
    void thePickerStaysInsideThePage() {
        open("<input id='tint' type='color' style='position: absolute; right: 0; bottom: 0'><input id='plain' type='color'>", PICKER);
        click("plain", LEFT);
        assertNull(part(""));
        click("tint", LEFT);
        part("").setId("picker");
        assertInside("picker");
        page.requestResize(300, 200);
        step();
        step();
        assertNull(part(""));
    }

    // ------------------------------------------------------------------ 共通

    @Test
    @DisplayName("読めないセレクターは、そのページのエラーに出て、ほかの部品は動く")
    void aBrokenSelectorIsReported() {
        open(ROWS, PageControl.window("#a[", ".b"), MENU);
        assertTrue(page.problems().list().stream().anyMatch(p -> p.toString().contains("#a[")), page.problems().list().toString());
        click("row1", RIGHT);
        assertTrue(isOpen("menu1"));
    }

    @Test
    @DisplayName("ページを読み直しても、部品は残る")
    void controlsStayWhenThePageIsReadAgain() {
        open(ROWS, MENU);
        page.loadLocalHtml("<html><body>" + ROWS + "<p>again</p></body></html>", WIDTH, HEIGHT);
        step();
        step();
        click("row1", RIGHT);
        assertTrue(isOpen("menu1"));
    }
}
