package com.nishiyu.enderframelib.client.gui.desktop;

import io.github.bulixengine.common.TestItems;
import io.github.bulixengine.common.TestBoxes;
import io.github.bulixengine.core.dom.node.HtmlNode;
import io.github.bulixengine.common.Document;
import io.github.bulixengine.common.UiDocumentCompiler;
import com.nishiyu.enderframelib.client.gui.desktop.LinuxDesktopScreen.DesktopLayout;
import com.nishiyu.enderframelib.client.gui.desktop.LinuxDesktopScreen.DesktopWindowManager;
import io.github.bulixengine.core.css.CssProperty;
import io.github.bulixengine.core.dom.InteractionState;
import io.github.bulixengine.core.paint.scene.DisplayScene;
import io.github.bulixengine.core.paint.scene.PropertyTrees;
import io.github.bulixengine.core.paint.scene.SceneHit;
import io.github.bulixengine.core.paint.scene.SceneHitTest;
import io.github.bulixengine.common.ScrollState;
import io.github.bulixengine.common.TestItem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

public class LinuxDesktopHtmlTest {

    private static String desktopHtml;

    @BeforeAll
    public static void loadHtml() throws Exception {
        try (InputStream is = LinuxDesktopHtmlTest.class.getResourceAsStream("/assets/enderframelib/enderframe_ui/linux_desktop.html")) {
            assertNotNull(is, "linux_desktop.html が classpath に存在すること");
            desktopHtml = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void testHtmlParsingAndLayout() {
        UiDocumentCompiler compiler = new UiDocumentCompiler();
        Document doc = compiler.parseDocument(desktopHtml, "", 854, 480);
        assertNotNull(doc, "HTML がパースできること");
        assertNotNull(doc.root, "ルートノードが存在すること");

        TestBoxes.Box rootBox = TestBoxes.root(compiler.layoutDocument(
                doc, 854, 480, Map.of(), new ScrollState(), io.github.bulixengine.core.text.font.SystemFonts.system().withLocale(java.util.Locale.getDefault()), new InteractionState()
        ));
        assertNotNull(rootBox, "レイアウトツリーが構築できること");
        assertEquals(854, (int) rootBox.w());
        assertEquals(480, (int) rootBox.h());
    }

    /** LinuxDesktopScreen#syncAllStates と同じ形の状態を DOM に適用してレイアウトした結果。 */
    private record Laid(Document doc, DisplayScene scene, TestBoxes.Box root, List<TestItem> items) {}

    private static Laid layoutWithState(String activeTab, boolean menuOpen) {
        UiDocumentCompiler compiler = new UiDocumentCompiler();
        Document doc = compiler.parseDocument(desktopHtml, "", 854, 480);

        Map<String, String> values = new HashMap<>();
        for (String tab : List.of("overview", "desktop", "terminal", "web", "commands")) {
            values.put("doc_tab_" + tab, String.valueOf(tab.equals(activeTab)));
        }
        values.put("app_menu_open", String.valueOf(menuOpen));
        values.put("clock_time", "12:34");
        DesktopWindowManager wm = new DesktopWindowManager();
        for (String id : List.of("docs", "terminal", "editor", "sysmon")) wm.registerWindow(id, id, 0, 0, 10, 10);
        wm.open("terminal");
        wm.open("docs");
        DesktopLayout.placeInitialWindows(wm, 854, 480);
        for (DesktopWindowManager.WindowState win : wm.allWindows()) {
            values.put(win.id + "_open", String.valueOf(win.isVisible()));
            values.put(win.id + "_active", String.valueOf(win.id.equals(wm.activeWindowId())));
            values.put(win.id + "_max", "false");
            values.put(win.id + "_x", win.x + "px");
            values.put(win.id + "_y", win.y + "px");
            values.put(win.id + "_w", win.width + "px");
            values.put(win.id + "_h", win.height + "px");
            values.put(win.id + "_z", String.valueOf(win.zIndex));
            values.put(win.id + "_dock_active", String.valueOf(win.isVisible()));
        }
        new io.github.bulixengine.core.dom.ReactiveDomBinder().sync(doc.root, values, Map.of(), Set.of(io.github.bulixengine.core.dom.TemplateDeps.ALWAYS));

        DisplayScene scene = compiler.layoutDocument(
                doc, 854, 480, Map.of(), new ScrollState(), io.github.bulixengine.core.text.font.SystemFonts.system().withLocale(java.util.Locale.getDefault()), new InteractionState()
        );
        List<TestItem> items = TestItems.of(io.github.bulixengine.common.FrameRender.document(doc, 854, 480, java.util.Map.of(), new ScrollState(), io.github.bulixengine.core.text.font.SystemFonts.system().withLocale(java.util.Locale.getDefault()), new io.github.bulixengine.core.dom.InteractionState()));
        return new Laid(doc, scene, TestBoxes.root(scene), items);
    }

    private static void collect(TestBoxes.Box box, Predicate<TestBoxes.Box> filter, List<TestBoxes.Box> out) {
        if (box == null) return;
        if (box.node != null && filter.test(box)) out.add(box);
        for (TestBoxes.Box child : box.paintChildren()) collect(child, filter, out);
    }

    private static List<TestBoxes.Box> find(TestBoxes.Box root, Predicate<TestBoxes.Box> filter) {
        List<TestBoxes.Box> out = new ArrayList<>();
        collect(root, filter, out);
        return out;
    }

    private static TestBoxes.Box byId(TestBoxes.Box root, String id) {
        List<TestBoxes.Box> found = find(root, b -> b.node != null && id.equals(b.node.getId()));
        assertFalse(found.isEmpty(), "#" + id + " の箱があること");
        return found.get(0);
    }

    private static TestBoxes.Box byClass(TestBoxes.Box root, String cls) {
        List<TestBoxes.Box> found = find(root, b -> b.node.hasClass(cls));
        assertFalse(found.isEmpty(), "." + cls + " の箱があること");
        return found.get(0);
    }

    @Test
    public void testEveryDocTabStacksContentVertically() {
        for (String tab : List.of("overview", "desktop", "terminal", "web", "commands")) {
            Laid laid = layoutWithState(tab, false);
            List<TestBoxes.Box> pages = find(laid.root(), b -> b.node.hasClass("docs-page") && b.w() > 0 && b.h() > 0);
            assertEquals(1, pages.size(), tab + ": 表示中のページは 1 つだけ");
            TestBoxes.Box page = pages.get(0);
            TestBoxes.Box content = byClass(laid.root(), "docs-content");

            List<TestBoxes.Box> blocks = page.paintChildren().stream().filter(c -> !c.tag.isEmpty()
                    && !c.tag.startsWith("#") && c.h() > 0).toList();
            assertTrue(blocks.size() >= 3, tab + ": 見出し・本文・カード/表が並ぶこと");
            for (int i = 1; i < blocks.size(); i++) {
                TestBoxes.Box prev = blocks.get(i - 1);
                TestBoxes.Box cur = blocks.get(i);
                assertTrue(cur.y() >= prev.y() + prev.h() - 0.5f,
                        tab + ": <" + cur.tag + "> は前の <" + prev.tag + "> の下に積まれること (縦並び)");
                assertEquals(page.x(), cur.x(), 1.0f, tab + ": 子要素の左端がそろうこと");
            }
            assertTrue(page.w() <= content.w() + 0.5f, tab + ": ページが本文領域の幅に収まること");
        }
    }

    @Test
    public void testClockAndDockAreHorizontallyCentered() {
        Laid laid = layoutWithState("overview", false);

        TestBoxes.Box clock = byClass(laid.root(), "top-center");
        float[] clockTr = DisplayListBuilderAccess.translate(clock);
        assertEquals(427f, clock.x() + clockTr[0] + clock.w() / 2f, 1.5f, "時計がトップパネルの中央にあること");

        TestBoxes.Box dock = byId(laid.root(), "dock");
        float[] dockTr = DisplayListBuilderAccess.translate(dock);
        assertEquals(427f, dock.x() + dockTr[0] + dock.w() / 2f, 1.5f, "ドックが画面下部の中央にあること");

        TestItem dockItem = laid.items().stream().filter(i -> "dock".equals(i.id())).findFirst().orElse(null);
        assertNotNull(dockItem, "ドックの描画要素があること");
        assertEquals(-dock.w() / 2f, dockItem.translateX(), 1.0f, "描画要素に translate(-50%, 0) が反映されること");
    }

    @Test
    public void testAppMenuBoundsCoverAllItems() {
        Laid laid = layoutWithState("overview", true);
        TestBoxes.Box menu = byId(laid.root(), "app-menu");
        DisplayLayoutRect menuRect = DisplayLayoutRect.of(laid.scene(), "app-menu");
        assertNotNull(menuRect.rect(), "開いたメニューの描画要素があること");

        List<TestBoxes.Box> menuItems = find(menu, b -> b.node.hasClass("menu-item"));
        assertEquals(4, menuItems.size());
        TestBoxes.Box last = menuItems.get(3);
        assertTrue(last.y() + last.h() > 260, "4 番目の項目は y=260 より下まで伸びる（旧判定ではメニュー外扱いだった）");
        for (TestBoxes.Box item : menuItems) {
            double cx = item.x() + item.w() / 2.0;
            double cy = item.y() + item.h() / 2.0;
            assertFalse(DesktopLayout.shouldCloseAppMenu(cx, cy, menuRect.rect(), DisplayLayoutRect.of(laid.scene(), "app-menu-btn").rect()),
                    "メニュー項目の上の押下でメニューを閉じないこと: y=" + cy);
        }

        DesktopLayout.Rect button = DisplayLayoutRect.of(laid.scene(), "app-menu-btn").rect();
        assertNotNull(button, "Applications ボタンの描画要素があること");
        assertFalse(DesktopLayout.shouldCloseAppMenu(button.x() + button.width() / 2, button.y() + button.height() / 2, menuRect.rect(), button),
                "Applications ボタンの押下では閉じず、onclick でトグルさせること");
        assertTrue(DesktopLayout.shouldCloseAppMenu(600, 300, menuRect.rect(), button), "メニュー外では閉じること");
    }

    @Test
    public void testOpenAppMenuItemsWinHitTestOverWindows() {
        Laid laid = layoutWithState("overview", true);
        SceneHitTest.Context ctx = SceneHitTest.Context.of(PropertyTrees.of(null, 854, 480));
        List<TestBoxes.Box> menuItems = find(byId(laid.root(), "app-menu"), b -> b.node.hasClass("menu-item"));
        assertEquals(4, menuItems.size());
        for (TestBoxes.Box item : menuItems) {
            double cx = item.x() + 40;
            double cy = item.y() + item.h() / 2.0;
            SceneHit hit = SceneHitTest.hitTest(laid.scene(), ctx, cx, cy);
            assertNotNull(hit, "メニュー項目の上で何かに当たること");
            HtmlNode node = laid.doc().root.getNodeById(hit.baseId());
            boolean inMenuItem = false;
            for (HtmlNode n = node; n != null; n = n.parent()) {
                if (n.hasClass("menu-item")) { inMenuItem = true; break; }
            }
            assertTrue(inMenuItem, "z-index: 1005 のメニュー項目が背面のウィンドウより優先して当たること: ("
                    + cx + "," + cy + ") -> " + hit.baseId());
        }
    }

    /** 要素の id から外形を引く（LinuxDesktopScreen#elementRect の getBoundingClientRect と同じくシーンの位置に変形の平行移動を足す）。 */
    private record DisplayLayoutRect(DesktopLayout.Rect rect) {
        static DisplayLayoutRect of(DisplayScene scene, String id) {
            var loc = io.github.bulixengine.core.paint.scene.SceneQuery.locateById(scene, PropertyTrees.of(null, 854, 480), id);
            if (loc == null) return new DisplayLayoutRect(null);
            var t = loc.layer().transform; // getBoundingClientRect と同じく変形の平行移動を含める（拡大・回転は扱わない）
            float tx = t != null ? t.tx() : 0f, ty = t != null ? t.ty() : 0f;
            return new DisplayLayoutRect(new DesktopLayout.Rect(loc.x() + tx, loc.y() + ty, loc.w(), loc.h()));
        }
    }

    /** 箱の transform の平行移動量（描画と同じ解釈）。 */
    private static final class DisplayListBuilderAccess {
        static float[] translate(TestBoxes.Box box) {
            return io.github.bulixengine.core.paint.TransformParseTestBridge.translate(
                    box.style().get(CssProperty.TRANSFORM), box.w(), box.h());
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

    @Test
    public void testPlaceholderHasPointerEventsNone() {
        UiDocumentCompiler compiler = new UiDocumentCompiler();
        String html = "<input id=\"test-input\" placeholder=\"hello\">";
        Document doc = compiler.parseDocument(html, "", 854, 480);
        List<TestItem> items = TestItems.of(io.github.bulixengine.common.FrameRender.document(doc, 854, 480, java.util.Map.of(), new ScrollState(), io.github.bulixengine.core.text.font.SystemFonts.system().withLocale(java.util.Locale.getDefault()), new io.github.bulixengine.core.dom.InteractionState()));
        TestItem phItem = items.stream()
                .filter(i -> i.id().equals("test-input_ph"))
                .findFirst()
                .orElse(null);
        assertNotNull(phItem, "test-input の placeholder 要素が存在すること");
        assertTrue(phItem.pointerEventsNone(), "placeholder はクリックを透過するため pointer-events: none であること");
    }
}
