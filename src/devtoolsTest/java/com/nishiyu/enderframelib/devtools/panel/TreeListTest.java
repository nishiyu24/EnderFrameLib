package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import io.github.bulixengine.host.ElementHandle;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 木の行のうち、見える分だけを作る（EF13-12）。 */
class TreeListTest {
    private static final String PANEL = "devtools_tree", PAGE = "devtools_tree_page";
    private static final int VIEW = 380;

    private final List<String> touched = new ArrayList<>();
    private final TreeList tree = new TreeList("tree", new TreeList.Touched() {
        @Override public void pressed(Outline.Row<?> row, boolean fold) { touched.add((fold ? "fold " : "row ") + row.text()); }

        @Override public void over(@Nullable Object at) {}
    });

    @AfterEach
    void close() {
        ClientWebManager.clearSession(PANEL);
        ClientWebManager.clearSession(PAGE);
    }

    private static SessionContext open(String id, String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.post(() -> session.loadLocalHtml(html, 400, VIEW));
        SessionTesting.step(session);
        return session;
    }

    /** 要素が 1500 個を超えるページの、全て開いた木。 */
    private static Outline<ElementHandle> large() {
        StringBuilder html = new StringBuilder("<main id=top>");
        for (int i = 0; i < 1500; i++) html.append("<p id=p").append(i).append("><b>x</b></p>");
        SessionContext session = open(PAGE, html + "</main>");
        OpenPage page = new OpenPage(session);
        ElementHandle first = SessionTesting.read(session, () -> session.view().elements().handle(session.element("p0")));
        return page.outline(page.outline(null, null).join().open(), first).join();
    }

    private static SessionContext panel() {
        return open(PANEL, "<style>*{margin:0}#tree{height:" + VIEW + "px;overflow:auto;white-space:nowrap}.row{height:19px;line-height:19px}</style><div id=tree><div id=tree_rows></div></div>");
    }

    private static String at(SessionContext panel, int row) {
        var hit = panel.input().hitAt(100, row * TreeList.ROW + 5).orElseThrow();
        return SessionTesting.read(panel, () -> panel.view().elements().resolve(hit.element()).orElseThrow().closest(".row").getTextContent());
    }

    @Test
    @DisplayName("1500 個の要素のページでも、作る行は見える分とその上下だけ。送った先も、合った行が出る")
    void makesOnlyTheRowsInView() {
        Outline<ElementHandle> outline = large();
        assertTrue(outline.rows().size() > 1500);
        SessionContext panel = panel();
        int most = VIEW / TreeList.ROW + 2 + 2 * TreeList.SPARE;
        panel.post(() -> tree.show(panel.dom(), new TreeList.Shown(outline, null, ""), -1));
        SessionTesting.step(panel);
        assertTrue(tree.madeRows() <= most, tree.madeRows() + " 行");
        assertEquals("▾<html>", at(panel, 0));
        for (int to : new int[]{700, 1503, 3}) {
            panel.post(() -> panel.element("tree").setScrollTop(to * TreeList.ROW));
            SessionTesting.step(panel);
            SessionTesting.step(panel);
            assertTrue(tree.madeRows() <= most, tree.madeRows() + " 行");
            double top = SessionTesting.read(panel, () -> panel.element("tree").getScrollTop());
            int row = (int) (top / TreeList.ROW) + 1;
            assertEquals(outline.rows().get(row).text(), at(panel, 1).replaceAll("^[▾▸]", ""), row + " 行目のはず");
        }
        double all = SessionTesting.read(panel, () -> (double) panel.element("tree").getScrollHeight());
        assertEquals(outline.rows().size() * TreeList.ROW, all, "つまみの大きさは、全ての行の分");
    }

    @Test
    @DisplayName("同じ木を渡し直しても、行を作り直さない。選んだ行は、見える所まで送る")
    void leavesTheSameTreeAlone() {
        Outline<ElementHandle> outline = large();
        SessionContext panel = panel();
        TreeList.Shown shown = new TreeList.Shown(outline, null, "");
        panel.post(() -> tree.show(panel.dom(), shown, -1));
        var before = SessionTesting.read(panel, () -> panel.dom().querySelector(".row"));
        panel.post(() -> tree.show(panel.dom(), new TreeList.Shown(outline, null, ""), -1));
        assertEquals(before, SessionTesting.read(panel, () -> panel.dom().querySelector(".row")));
        ElementHandle far = outline.rows().get(900).at();
        panel.post(() -> tree.show(panel.dom(), new TreeList.Shown(outline, far, ""), 900));
        SessionTesting.step(panel);
        double top = SessionTesting.read(panel, () -> panel.dom().querySelector(".row.on").getBoundingClientRect().getY());
        assertTrue(top >= 0 && top < VIEW, "選んだ行の場所 " + top);
    }

    @Test
    @DisplayName("行と ▸ を押し分けられる。HTML の記号は、字のまま出る")
    void tellsWhatWasPressed() {
        SessionContext session = open(PAGE, "<main id=top title='<b>&amp;\"'><p>1 &lt; 2</p></main>");
        Outline<ElementHandle> outline = new OpenPage(session).outline(null, null).join();
        SessionContext panel = panel();
        panel.post(() -> tree.show(panel.dom(), new TreeList.Shown(outline, null, ""), -1));
        SessionTesting.step(panel);
        assertEquals("▾<main id=\"top\" title=\"<b>&\"\">", at(panel, 3));
        assertTrue(at(panel, 4).endsWith("<p>1 < 2"), at(panel, 4));
        panel.input().press(100, 3 * TreeList.ROW + 5, 0);
        panel.input().release(100, 3 * TreeList.ROW + 5, 0);
        panel.input().press(4 + 2 * 12 + 5, 3 * TreeList.ROW + 5, 0);
        panel.input().release(4 + 2 * 12 + 5, 3 * TreeList.ROW + 5, 0);
        String top = outline.rows().get(3).text();
        assertEquals(List.of("row " + top, "fold " + top), touched);
    }
}
