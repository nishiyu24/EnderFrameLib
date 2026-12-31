package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import io.github.bulixengine.host.ElementHandle;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** パネルに出す、開いた枝だけの木（EF13-12）。 */
class PageOutlineTest {
    private static final String ID = "devtools_outline";
    private static final String PAGE = "<main id=top><section id=a><p id=deep><b id=deeper>x</b><i>y</i></p><p>z</p></section><section id=b></section></main>";

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static SessionContext open(String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> session.loadLocalHtml(html, 400, 300));
        SessionTesting.step(session);
        return session;
    }

    private static ElementHandle handle(SessionContext session, String id) { return SessionTesting.read(session, () -> session.view().elements().handle(session.element(id))); }

    private static List<String> lines(Outline<ElementHandle> outline) {
        return outline.rows().stream().map(r -> r.depth() + " " + r.text().replaceAll("^<(\\w+)(?: id=\"(\\w+)\")?>.*$", "$1#$2").replaceAll("#$", "") + (r.open() ? " -" : r.parent() ? " +" : "")).toList();
    }

    @Test
    @DisplayName("初めは浅い所だけを開き、閉じた枝の中は並べない。数は、閉じた枝の中も数える")
    void opensOnlyTheTopAtFirst() {
        SessionContext session = open(PAGE);
        Outline<ElementHandle> outline = new OpenPage(session).outline(null, null).join();
        assertEquals(List.of("0 html -", "1 head", "1 body -", "2 main#top -", "3 section#a +", "3 section#b"), lines(outline));
        assertEquals(10, outline.total());
        assertFalse(outline.left());
    }

    @Test
    @DisplayName("見せたい要素の外は開き、使う人が閉じた枝は閉じたまま")
    void opensTheWayToAnElement() {
        SessionContext session = open(PAGE);
        OpenPage page = new OpenPage(session);
        Outline<ElementHandle> first = page.outline(null, null).join();
        Outline<ElementHandle> shown = page.outline(first.open(), handle(session, "deeper")).join();
        assertEquals(List.of("0 html -", "1 head", "1 body -", "2 main#top -", "3 section#a -", "4 p#deep -", "5 b#deeper", "5 i", "4 p", "3 section#b"), lines(shown));
        assertEquals(6, shown.indexOf(handle(session, "deeper")));
        Set<ElementHandle> folded = new HashSet<>(shown.open());
        folded.remove(handle(session, "top"));
        Outline<ElementHandle> closed = page.outline(folded, null).join();
        assertEquals(List.of("0 html -", "1 head", "1 body -", "2 main#top +"), lines(closed));
        assertEquals(-1, closed.indexOf(handle(session, "deeper")));
    }

    @Test
    @DisplayName("行の数には上限があり、残りがあることが分かる")
    void stopsAtTheMost() {
        SessionContext session = open("<main>" + "<i></i>".repeat(Outline.MOST) + "</main>");
        OpenPage page = new OpenPage(session);
        Outline<ElementHandle> all = page.outline(page.outline(null, SessionTesting.read(session, () -> session.view().elements().handle(session.dom().querySelector("i")))).join().open(), null).join();
        assertEquals(Outline.MOST, all.rows().size());
        assertTrue(all.left());
    }

    @Test
    @DisplayName("ページが変わったときだけ、変わったと答える。見終わったら、何も覚えない")
    void tellsWhenThePageChanged() {
        SessionContext session = open(PAGE);
        PageChanges changes = new PageChanges(session);
        assertTrue(changes.take(), "初めて");
        assertTrue(changes.take(), "見始めるまでの間の分");
        SessionTesting.step(session);
        assertFalse(changes.take());
        session.post(() -> session.element("b").setAttribute("title", "t"));
        assertTrue(changes.take(), "属性");
        session.post(() -> session.element("deeper").getFirstChild().setTextContent("new"));
        assertTrue(changes.take(), "文字");
        session.post(() -> session.element("b").appendChild(session.dom().createElement("u")));
        assertTrue(changes.take(), "要素");
        assertFalse(changes.take());
        session.post(() -> session.loadLocalHtml("<p>other</p>", 400, 300));
        assertTrue(changes.take(), "文書が替わった");
        changes.take();
        changes.close();
        session.post(() -> session.dom().getBody().setAttribute("title", "t"));
        assertFalse(changes.take());
    }

    @Test
    @DisplayName("名前は、題、ファイルの名前、ID の順")
    void namesThePage() {
        assertEquals(ID, new OpenPage(open("<p>a</p>")).name());
        assertEquals("Shop", new OpenPage(open("<title> Shop </title><p>a</p>")).name());
    }
}
