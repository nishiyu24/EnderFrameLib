package com.nishiyu.enderframelib.client.gui.desktop;

import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.gui.desktop.LinuxDesktopScreen.DesktopLayout;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LinuxDesktopScreen のマウス操作（Applications メニューのトグル・メニュー外クリック・
 * ウィンドウのドラッグ）を、画面を開かずに押下・移動・解放の順で流して確かめる。
 * （M6f-7T で公開 API のみを使用するように書き換え）
 */
public class LinuxDesktopScreenInputTest {

    private boolean prevUiSounds;
    private LinuxDesktopScreen screen;
    private SessionContext session;

    @BeforeEach
    public void setup() throws Exception {
        prevUiSounds = ClientScreenInteractionManager.isEnableDefaultUiSounds();
        ClientScreenInteractionManager.setEnableDefaultUiSounds(false);

        String html;
        try (InputStream is = getClass().getResourceAsStream("/assets/enderframelib/enderframe_ui/linux_desktop.html")) {
            html = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        screen = new LinuxDesktopScreen();
        ClientWebManager.clearSession(screen.getWebSessionId());
        session = ClientWebManager.getOrCreateSession(screen.getWebSessionId());
        session.loadLocalHtml(html, 854, 480);
        screen.registerWebActions();
        screen.layoutInitialWindows(854, 480);
        refresh();
    }

    @AfterEach
    public void teardown() {
        ClientWebManager.clearSession(screen.getWebSessionId());
        ClientScreenInteractionManager.setEnableDefaultUiSounds(prevUiSounds);
    }

    private void refresh() {
        ScreenTesting.syncToDom(screen);
        SessionTesting.step(session);
    }

    private void click(double x, double y) {
        screen.mouseClicked(x, y, 0);
        refresh();
        screen.mouseReleased(x, y, 0);
        refresh();
    }

    private boolean menuOpen() {
        return "true".equals(screen.state().get("app_menu_open"));
    }

    private DOMRect rect(String id) {
        return SessionTesting.read(session, () -> session.element(id).getBoundingClientRect());
    }

    private DOMRect rectOf(Element el) {
        return SessionTesting.read(session, el::getBoundingClientRect);
    }

    private boolean isDrawn(String id) {
        DOMRect r = rect(id);
        return r.getWidth() > 0 && r.getHeight() > 0;
    }

    private double[] center(String id) {
        DOMRect r = rect(id);
        assertTrue(r.getWidth() > 0 && r.getHeight() > 0, "#" + id + " が描画されていること");
        return new double[]{r.getX() + r.getWidth() / 2.0, r.getY() + r.getHeight() / 2.0};
    }

    private String translateOf(String id) {
        return SessionTesting.read(session, () -> session.element(id).getStyle().getPropertyValue("translate"));
    }

    private boolean isInside(Element el, String ancestorId) {
        return SessionTesting.read(session, () -> {
            for (Element n = el; n != null; n = n.getParentElement()) if (ancestorId.equals(n.getId())) return true;
            return false;
        });
    }

    @Test
    public void applicationsButtonTogglesMenu() {
        double[] btn = center("app-menu-btn");
        click(btn[0], btn[1]);
        assertTrue(menuOpen(), "1 回目のクリックで開く");
        click(btn[0], btn[1]);
        assertFalse(menuOpen(), "開いた状態でもう一度押すと閉じる（閉じてすぐ再オープンしない）");
    }

    @Test
    public void lastMenuItemLaunchesSystemMonitor() {
        double[] btn = center("app-menu-btn");
        click(btn[0], btn[1]);
        assertTrue(menuOpen());

        DOMRect menu = rect("app-menu");
        assertTrue(menu.getHeight() > 0);
        double x = menu.getX() + 60;
        double y = menu.getY() + menu.getHeight() - 30;
        assertTrue(y > 260, "4 番目の項目は旧判定の境界 y=260 より下にある: y=" + y);
        click(x, y);

        assertEquals("true", screen.state().get("sysmon_open"), "System Monitor が起動すること");
        assertFalse(menuOpen(), "起動後はメニューが閉じること");
    }

    @Test
    public void outsideClickClosesMenuWithoutClickingBehind() {
        double[] btn = center("app-menu-btn");
        click(btn[0], btn[1]);
        assertTrue(menuOpen());

        Element notes = SessionTesting.read(session, () -> session.dom().querySelector("[onclick='win:toggle:editor']"));
        assertNotNull(notes, "ドックの Notes が存在すること");
        DOMRect notesRect = rectOf(notes);
        assertTrue(notesRect.getWidth() > 0 && notesRect.getHeight() > 0, "ドックの Notes が描画されていること");
        double x = notesRect.getX() + notesRect.getWidth() / 2.0;
        double y = notesRect.getY() + notesRect.getHeight() / 2.0;
        click(x, y);

        assertFalse(menuOpen(), "メニュー外のクリックで閉じること");
        assertEquals("false", screen.state().get("editor_open"), "閉じるためのクリックが背面のドックに届かないこと");

        click(x, y);
        assertEquals("true", screen.state().get("editor_open"), "同じ位置のクリックはドックの Notes に当たること");
    }

    private int[] countClicksOnDesktop() {
        int[] count = {0};
        session.dom().getElementById("desktop").addEventListener("click", e -> count[0]++, null);
        return count;
    }

    @Test
    public void titleBarClickWithoutMovingStillClicks() {
        int[] clicks = countClicksOnDesktop();
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = screen.windowManager().get("docs");
        click(docs.x + 60, docs.y + 12);
        assertEquals(1, clicks[0], "動かさずに離したら通常どおりクリックになる（対照）");
    }

    @Test
    public void draggingWindowMovesItAndDoesNotClickAtDrop() {
        int[] clicks = countClicksOnDesktop();
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = screen.windowManager().get("docs");
        int startX = docs.x;
        int startY = docs.y;
        double pressX = docs.x + 60;
        double pressY = docs.y + 12;

        screen.mouseClicked(pressX, pressY, 0);
        refresh();
        double targetX = pressX + 300;
        double targetY = pressY + 120;
        for (int i = 1; i <= 10; i++) {
            screen.mouseDragged(pressX + (targetX - pressX) * i / 10, pressY + (targetY - pressY) * i / 10, 0, 0, 0);
        }
        screen.mouseReleased(targetX, targetY, 0);
        refresh();

        assertEquals(startX + 300, docs.x, "ドラッグ量だけ横に動くこと");
        assertEquals(startY + 120, docs.y, "ドラッグ量だけ縦に動くこと");
        assertEquals(0, clicks[0], "ドラッグの解放でクリックを合成しないこと");

        click(docs.x + 100, docs.y + 100);
        assertEquals(1, clicks[0], "ドラッグ後の次のクリックは通常どおり届くこと");
    }

    private LinuxDesktopScreen.DesktopWindowManager.WindowState win(String id) {
        return screen.windowManager().get(id);
    }

    private void pressAndDrag(String id, double toX, double toY, int steps) {
        LinuxDesktopScreen.DesktopWindowManager.WindowState w = win(id);
        double pressX = w.x + 60;
        double pressY = w.y + 12;
        screen.mouseClicked(pressX, pressY, 0);
        refresh();
        for (int i = 1; i <= steps; i++) {
            screen.mouseDragged(pressX + (toX - pressX) * i / steps, pressY + (toY - pressY) * i / steps, 0, 0, 0);
        }
    }

    private void release(double x, double y) {
        screen.mouseReleased(x, y, 0);
        refresh();
    }

    @Test
    public void dragMovesWindowByPaintOffsetWithoutTouchingDom() {
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        String domXBefore = screen.state().get("docs_x");
        double pressX = docs.x + 60;
        double pressY = docs.y + 12;
        int startX = docs.x;
        DOMRect before = rect("win-docs");

        pressAndDrag("docs", pressX + 200, pressY + 50, 20);
        refresh();

        assertEquals(domXBefore, screen.state().get("docs_x"), "ドラッグ中は窓の位置の状態を変えない");
        assertFalse(translateOf("win-docs").isEmpty(), "描画上は CSS の translate でカーソルに付いて動く");
        assertEquals(before.getX() + 200, rect("win-docs").getX(), 0.5, "描画上はカーソルに付いて動いていること");
        assertEquals(before.getY() + 50, rect("win-docs").getY(), 0.5);

        var hit = session.input().hitAt(pressX + 200, pressY + 50).orElse(null);
        assertNotNull(hit);
        Element hitEl = SessionTesting.read(session, () -> session.view().elements().resolve(hit.element()).orElse(null));
        assertTrue(isInside(hitEl, "win-docs"), "動かしたウィンドウに当たること");

        release(pressX + 200, pressY + 50);
        assertEquals((startX + 200) + "px", screen.state().get("docs_x"), "離したら DOM に位置を確定する");
        assertEquals("", translateOf("win-docs"), "確定後は描画上の平行移動を外す");
        assertEquals(before.getX() + 200, rect("win-docs").getX(), 1.0, "レイアウト上の位置が移動先になっていること");
    }

    @Test
    public void smallJitterIsNotADrag() {
        int[] clicks = countClicksOnDesktop();
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        int startX = docs.x;
        double pressX = docs.x + 60;
        double pressY = docs.y + 12;
        screen.mouseClicked(pressX, pressY, 0);
        refresh();
        screen.mouseDragged(pressX + 2, pressY + 1, 0, 0, 0);
        release(pressX + 2, pressY + 1);
        assertEquals(startX, docs.x, "閾値未満の手ぶれでは動かさない");
        assertEquals(1, clicks[0], "手ぶれはクリックとして扱う");
    }

    @Test
    public void dragToLeftEdgeShowsPreviewAndTilesLeftHalf() {
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        int origW = docs.width;
        pressAndDrag("docs", 1, 200, 20);
        refresh();
        assertEquals("true", screen.state().get("snap_preview_visible"), "端に触れたらプレビュー枠を出す");
        assertEquals("0px", screen.state().get("snap_x"));
        assertEquals("427px", screen.state().get("snap_w"), "左半分");
        assertTrue(isDrawn("snap-preview"), "プレビュー枠が描画されていること");

        release(1, 200);
        assertTrue(docs.isTiled);
        assertEquals(0, docs.x);
        assertEquals(DesktopLayout.TOP_BAR_HEIGHT, docs.y);
        assertEquals(427, docs.width);
        assertEquals(480 - DesktopLayout.TOP_BAR_HEIGHT - DesktopLayout.DOCK_HEIGHT, docs.height);
        assertEquals("false", screen.state().get("snap_preview_visible"), "離したらプレビュー枠を消す");
        assertFalse(isDrawn("snap-preview"), "プレビュー枠は描画されない");
        assertEquals(origW, docs.prevW, "元の大きさを復元用に覚えている");
    }

    @Test
    public void dragToRightEdgeTilesRightHalf() {
        pressAndDrag("terminal", 853, 200, 20);
        release(853, 200);
        LinuxDesktopScreen.DesktopWindowManager.WindowState term = win("terminal");
        assertTrue(term.isTiled);
        assertEquals(427, term.x);
        assertEquals(427, term.width);
    }

    @Test
    public void dragToTopEdgeMaximizes() {
        pressAndDrag("docs", 400, 5, 20);
        refresh();
        assertEquals("true", screen.state().get("snap_preview_visible"));
        assertEquals("854px", screen.state().get("snap_w"));
        release(400, 5);
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        assertTrue(docs.isMaximized);
        assertEquals("true", screen.state().get("docs_max"));
    }

    @Test
    public void leavingEdgeCancelsPreview() {
        pressAndDrag("docs", 1, 200, 10);
        refresh();
        assertEquals("true", screen.state().get("snap_preview_visible"));
        screen.mouseDragged(300, 200, 0, 0, 0);
        refresh();
        assertEquals("false", screen.state().get("snap_preview_visible"), "端から離れたらプレビューを消す");
        release(300, 200);
        assertFalse(win("docs").isTiled, "端から離れて離したら吸着しない");
    }

    @Test
    public void draggingMaximizedWindowRestoresSizeUnderCursor() {
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        int origW = docs.width;
        int origH = docs.height;
        screen.windowManager().maximize("docs", 854, 480, DesktopLayout.TOP_BAR_HEIGHT, DesktopLayout.DOCK_HEIGHT);
        screen.syncAllStates();
        refresh();
        assertTrue(docs.isMaximized);

        double pressX = 854 * 0.75;
        double pressY = DesktopLayout.TOP_BAR_HEIGHT + 12;
        screen.mouseClicked(pressX, pressY, 0);
        refresh();
        for (int i = 1; i <= 10; i++) {
            screen.mouseDragged(pressX, pressY + 15 * i, 0, 0, 0);
        }
        refresh();
        assertFalse(docs.isMaximized, "引き出したら最大化を解く");
        assertEquals(origW, docs.width, "元の幅に戻る");
        assertEquals(origH, docs.height, "元の高さに戻る");
        double cursorY = pressY + 150;
        assertTrue(pressX >= docs.x && pressX <= docs.x + docs.width, "カーソルはウィンドウの上にある");
        assertEquals(0.75, (pressX - docs.x) / docs.width, 0.02, "掴んだ位置の割合を保つ");
        assertTrue(cursorY >= docs.y && cursorY <= docs.y + 32, "カーソルはタイトルバーの上にある");

        release(pressX, cursorY);
        assertFalse(docs.isMaximized);
        assertEquals(docs.x + "px", screen.state().get("docs_x"));
    }

    @Test
    public void draggingTiledWindowRestoresOriginalSize() {
        LinuxDesktopScreen.DesktopWindowManager.WindowState docs = win("docs");
        int origW = docs.width;
        pressAndDrag("docs", 1, 200, 20);
        release(1, 200);
        assertTrue(docs.isTiled);

        pressAndDrag("docs", 400, 300, 20);
        release(400, 300);
        assertFalse(docs.isTiled, "タイルから引き出したら解除");
        assertEquals(origW, docs.width, "タイル前の幅に戻る");
    }

    @Test
    public void boundTextsFollowTheirWindowWhileDragging() {
        screen.windowManager().open("sysmon");
        screen.syncAllStates();
        screen.state().set("sys_mem", "433 MB / 16320 MB (2%)");
        refresh();

        Element memEl = SessionTesting.read(session, () -> session.dom().querySelector("[data-bind*='sys_mem']"));
        Element termEl = SessionTesting.read(session, () -> session.dom().querySelector("[data-bind*='terminal_output']"));
        assertNotNull(memEl, "sys_mem の要素があること");
        assertNotNull(termEl, "terminal_output の要素があること");
        assertTrue(isInside(memEl, "win-sysmon"));
        assertTrue(isInside(termEl, "win-terminal"));

        DOMRect winBefore = rect("win-sysmon");
        DOMRect memBefore = rectOf(memEl);
        double dx = win("sysmon").x + 260 - (win("sysmon").x + 60);
        double dy = win("sysmon").y + 112 - (win("sysmon").y + 12);

        pressAndDrag("sysmon", win("sysmon").x + 260, win("sysmon").y + 112, 10);
        refresh();

        assertFalse(translateOf("win-sysmon").isEmpty(), "ドラッグ中のウィンドウに平行移動が掛かっていること");
        DOMRect winAfter = rect("win-sysmon");
        DOMRect memAfter = rectOf(memEl);
        assertEquals(winBefore.getX() + dx, winAfter.getX(), 1.0);
        assertEquals(winBefore.getY() + dy, winAfter.getY(), 1.0);
        assertEquals(memBefore.getX() + dx, memAfter.getX(), 1.0, "Memory の文字もウィンドウに付いて動く");
        assertEquals(memBefore.getY() + dy, memAfter.getY(), 1.0);
        release(win("sysmon").x + 60, win("sysmon").y + 12);
    }

    @Test
    public void typingIntoTheTerminalRunsTheCommand() {
        screen.openAndFocusWindow("docs");
        refresh();
        DOMRect input = rect("term-input");
        double[] at = {input.getX() + input.getWidth() - 15, input.getY() + input.getHeight() / 2.0};
        click(at[0], at[1]);
        int[] before = terminalPixels();
        for (char c : "help".toCharArray()) screen.charTyped(c, 0);
        refresh();
        screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        refresh();
        refresh();
        assertTrue(screen.state().get("terminal_output").contains("user@enderframe:~$ help"),
                "打った命令がターミナルで動く: " + screen.state().get("terminal_output"));
        assertFalse(Arrays.equals(before, terminalPixels()), "出力の欄の絵が替わる");
    }

    private int[] terminalPixels() {
        DOMRect r = SessionTesting.read(session,
                () -> session.dom().querySelector(".terminal-history").getBoundingClientRect());
        session.view().render(session.frame().committed(), session.nowMs());
        int w = session.view().pixelWidth();
        int[] px = session.view().pixels();
        int x0 = (int) r.getX(), y0 = (int) r.getY(), x1 = (int) (r.getX() + r.getWidth()), y1 = (int) (r.getY() + r.getHeight());
        int[] out = new int[Math.max(0, (x1 - x0) * (y1 - y0))];
        int k = 0;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) out[k++] = px[y * w + x];
        return out;
    }
}
