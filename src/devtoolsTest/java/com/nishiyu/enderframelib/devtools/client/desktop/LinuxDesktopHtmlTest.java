package com.nishiyu.enderframelib.devtools.client.desktop;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.McFonts;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.client.desktop.LinuxDesktopScreen.DesktopLayout;
import com.nishiyu.enderframelib.devtools.client.desktop.LinuxDesktopScreen.DesktopWindowManager;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Linux デスクトップ HTML のレイアウト・重なり・当たり判定・規約テスト。
 * （M6f-7T で公開 API のみを使用するように書き換え。{@code placeholder} の {@code pointer-events: none} の
 * 内部項目検査は :core の {@code InteractionPipelineTest} へ移設）
 */
public class LinuxDesktopHtmlTest {

    private static String desktopHtml;

    @BeforeAll
    public static void loadHtml() throws Exception {
        try (InputStream is = LinuxDesktopHtmlTest.class.getResourceAsStream("/assets/enderframelib_devtools/enderframe_ui/linux_desktop.html")) {
            assertNotNull(is, "linux_desktop.html が classpath に存在すること");
            desktopHtml = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static SessionContext openWithState(String id, String activeTab, boolean menuOpen) {
        ClientWebManager.clearSession(id);
        SessionContext s = ClientWebManager.getOrCreateSession(id);
        s.loadLocalHtml(desktopHtml, 854, 480);
        ReactiveStateStore store = s.stateStore();
        for (String tab : List.of("overview", "desktop", "terminal", "web", "commands")) {
            store.set("doc_tab_" + tab, String.valueOf(tab.equals(activeTab)));
        }
        store.set("app_menu_open", String.valueOf(menuOpen));
        store.set("clock_time", "12:34");
        DesktopWindowManager wm = new DesktopWindowManager();
        for (String wId : List.of("docs", "terminal", "editor", "sysmon")) wm.registerWindow(wId, wId, 0, 0, 10, 10);
        wm.open("terminal");
        wm.open("docs");
        DesktopLayout.placeInitialWindows(wm, 854, 480);
        for (DesktopWindowManager.WindowState win : wm.allWindows()) {
            store.set(win.id + "_open", String.valueOf(win.isVisible()));
            store.set(win.id + "_active", String.valueOf(win.id.equals(wm.activeWindowId())));
            store.set(win.id + "_max", "false");
            store.set(win.id + "_x", win.x + "px");
            store.set(win.id + "_y", win.y + "px");
            store.set(win.id + "_w", win.width + "px");
            store.set(win.id + "_h", win.height + "px");
            store.set(win.id + "_z", String.valueOf(win.zIndex));
            store.set(win.id + "_dock_active", String.valueOf(win.isVisible()));
        }
        store.syncToDom();
        SessionTesting.step(s);
        return s;
    }

    private static DOMRect rect(SessionContext s, Element el) {
        return SessionTesting.read(s, el::getBoundingClientRect);
    }

    private static DesktopLayout.Rect layoutRect(SessionContext s, String id) {
        Element el = s.dom().getElementById(id);
        if (el == null) return null;
        DOMRect r = rect(s, el);
        return new DesktopLayout.Rect((float) r.getX(), (float) r.getY(), (float) r.getWidth(), (float) r.getHeight());
    }

    @Test
    public void testHtmlParsingAndLayout() {
        SessionContext s = openWithState("desktop-parse", "overview", false);
        try {
            Document doc = s.dom();
            assertNotNull(doc);
            DOMRect bodyRect = rect(s, doc.getBody());
            assertEquals(854, (int) bodyRect.getWidth());
            assertEquals(480, (int) bodyRect.getHeight());
            // デスクトップ UI の既定フォントは Web フォント名であり Minecraft のビットマップ名ではない
            assertFalse(McFonts.names("sans-serif"));
        } finally {
            ClientWebManager.clearSession("desktop-parse");
        }
    }

    @Test
    public void testEveryDocTabStacksContentVertically() {
        for (String tab : List.of("overview", "desktop", "terminal", "web", "commands")) {
            String id = "desktop-tab-" + tab;
            SessionContext s = openWithState(id, tab, false);
            try {
                NodeList pages = s.dom().querySelectorAll(".docs-page");
                List<Element> visible = new ArrayList<>();
                for (int i = 0; i < pages.getLength(); i++) {
                    Element p = (Element) pages.item(i);
                    DOMRect r = rect(s, p);
                    if (r.getWidth() > 0 && r.getHeight() > 0) visible.add(p);
                }
                assertEquals(1, visible.size(), tab + ": 表示中のページは 1 つだけ");
                Element page = visible.get(0);
                DOMRect pageRect = rect(s, page);
                DOMRect contentRect = rect(s, s.dom().querySelector(".docs-content"));

                List<DOMRect> blocks = new ArrayList<>();
                for (int i = 0; i < page.getChildren().getLength(); i++) {
                    DOMRect br = rect(s, page.getChildren().item(i));
                    if (br.getHeight() > 0) blocks.add(br);
                }
                assertTrue(blocks.size() >= 3, tab + ": 見出し・本文・カード/表が並ぶこと");
                for (int i = 1; i < blocks.size(); i++) {
                    DOMRect prev = blocks.get(i - 1);
                    DOMRect cur = blocks.get(i);
                    assertTrue(cur.getY() >= prev.getY() + prev.getHeight() - 0.5,
                            tab + ": 要素は前の要素の下に積まれること (縦並び)");
                    assertEquals(pageRect.getX(), cur.getX(), 1.0, tab + ": 子要素の左端がそろうこと");
                }
                assertTrue(pageRect.getWidth() <= contentRect.getWidth() + 0.5, tab + ": ページが本文領域の幅に収まること");
            } finally {
                ClientWebManager.clearSession(id);
            }
        }
    }

    @Test
    public void testClockAndDockAreHorizontallyCentered() {
        SessionContext s = openWithState("desktop-center", "overview", false);
        try {
            DOMRect clock = rect(s, s.dom().querySelector(".top-center"));
            assertEquals(427.0, clock.getX() + clock.getWidth() / 2.0, 1.5, "時計がトップパネルの中央にあること");

            DOMRect dock = rect(s, s.dom().getElementById("dock"));
            assertEquals(427.0, dock.getX() + dock.getWidth() / 2.0, 1.5, "ドックが画面下部の中央にあること");
        } finally {
            ClientWebManager.clearSession("desktop-center");
        }
    }

    @Test
    public void testAppMenuBoundsCoverAllItems() {
        SessionContext s = openWithState("desktop-menu-bounds", "overview", true);
        try {
            DesktopLayout.Rect menuRect = layoutRect(s, "app-menu");
            assertNotNull(menuRect, "開いたメニューの描画要素があること");

            NodeList menuItems = s.dom().getElementById("app-menu").querySelectorAll(".menu-item");
            assertEquals(4, menuItems.getLength());
            DOMRect last = rect(s, (Element) menuItems.item(3));
            assertTrue(last.getY() + last.getHeight() > 260, "4 番目の項目は y=260 より下まで伸びる");

            DesktopLayout.Rect button = layoutRect(s, "app-menu-btn");
            assertNotNull(button, "Applications ボタンの描画要素があること");
            for (int i = 0; i < menuItems.getLength(); i++) {
                DOMRect item = rect(s, (Element) menuItems.item(i));
                double cx = item.getX() + item.getWidth() / 2.0;
                double cy = item.getY() + item.getHeight() / 2.0;
                assertFalse(DesktopLayout.shouldCloseAppMenu(cx, cy, menuRect, button),
                        "メニュー項目の上の押下でメニューを閉じないこと: y=" + cy);
            }
            assertFalse(DesktopLayout.shouldCloseAppMenu(
                    button.x() + button.width() / 2, button.y() + button.height() / 2, menuRect, button),
                    "Applications ボタンの押下では閉じず、onclick でトグルさせること");
            assertTrue(DesktopLayout.shouldCloseAppMenu(600, 300, menuRect, button), "メニュー外では閉じること");
        } finally {
            ClientWebManager.clearSession("desktop-menu-bounds");
        }
    }

    @Test
    public void testOpenAppMenuItemsWinHitTestOverWindows() {
        SessionContext s = openWithState("desktop-menu-hit", "overview", true);
        try {
            NodeList menuItems = s.dom().getElementById("app-menu").querySelectorAll(".menu-item");
            assertEquals(4, menuItems.getLength());
            for (int i = 0; i < menuItems.getLength(); i++) {
                DOMRect item = rect(s, (Element) menuItems.item(i));
                double cx = item.getX() + 40;
                double cy = item.getY() + item.getHeight() / 2.0;
                var hit = s.frame().committed().hitTest(cx, cy).orElseThrow(
                        () -> new AssertionError("メニュー項目の上で何かに当たること"));
                boolean inMenuItem = SessionTesting.read(s, () -> {
                    Element el = s.view().elements().resolve(hit.element()).orElse(null);
                    for (Element n = el; n != null; n = n.getParentElement()) {
                        if (n.getClassList().contains("menu-item")) return true;
                    }
                    return false;
                });
                assertTrue(inMenuItem, "z-index: 1005 のメニュー項目が背面のウィンドウより優先して当たること: (" + cx + "," + cy + ")");
            }
        } finally {
            ClientWebManager.clearSession("desktop-menu-hit");
        }
    }

    @Test
    public void testHtmlAttributeConventions() {
        assertFalse(desktopHtml.contains("data-action="), "すべての操作は onclick を使用し、data-action は残さないこと");
        assertFalse(desktopHtml.contains("style.zIndex:"), "CSS プロパティ名に合わせて style.z-index を使用すること");
        assertTrue(desktopHtml.contains("onclick=\"menu:toggle\""));
        assertTrue(desktopHtml.contains("onclick=\"win:close:terminal\""));
        assertTrue(desktopHtml.contains("onclick=\"win:min:terminal\""));
        assertTrue(desktopHtml.contains("onclick=\"win:max:terminal\""));
        assertTrue(desktopHtml.contains("onclick=\"win:toggle:terminal\""));
        assertTrue(desktopHtml.contains("onclick=\"win:close:docs\""));
        assertTrue(desktopHtml.contains("onclick=\"win:toggle:docs\""));
        assertTrue(desktopHtml.contains("onclick=\"doc:tab:overview\""));
        assertTrue(desktopHtml.contains("onclick=\"app:launch:docs\""));
        assertTrue(desktopHtml.contains("style.z-index:terminal_z"));
        assertTrue(desktopHtml.contains("style.z-index:docs_z"));
    }
}
