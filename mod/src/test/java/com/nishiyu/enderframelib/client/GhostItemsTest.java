package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.dom.Document;
import com.nishiyu.enderframelib.api.dom.Element;
import com.nishiyu.enderframelib.common.TestItem;
import com.nishiyu.enderframelib.common.TestItems;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.model.ElementType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ゴーストの品物（{@code data-ghost-item}）は MOD の重ね描き（{@link SessionOverlay}・{@link GhostItems}）が描き、エンジンの箱の描画は描かない（M9-3B ②。
 * 決定 CH: 独自の属性の機能をエンジンの塗りに置かない）。属性の付け外し・要素の出入り・文書の差し替え・スクロールに確定のたびに従う。
 */
class GhostItemsTest {

    private static final String SLOTS = "<html><body style='margin:0'>"
            + "<div id='a' data-ghost-item='minecraft:stone' style='width:18px;height:18px;margin:10px'></div>"
            + "<div id='b' style='width:40px;height:20px'></div></body></html>";

    @Test
    void ghostItemIsAnOverlayImageCenteredOnTheElementAndNotPaintedByTheEngine() {
        withSession(SLOTS, 200, 100, session -> {
            TestItem ghost = only(ghosts(session));
            assertEquals(ElementType.IMAGE, ghost.type());
            assertEquals("item:minecraft:stone", ghost.text());
            assertEquals(List.of(11, 11, 16, 16), List.of(ghost.x(), ghost.y(), ghost.width(), ghost.height()), "枠の箱の中央の 16×16");
            assertEquals(SessionOverlay.GHOST_OPACITY, ghost.opacity(), 1e-6f);
            assertTrue(TestItems.of(session.view()).stream().noneMatch(i -> i.text() != null && i.text().startsWith("item:")),
                    "エンジンのシーンは独自の属性の品物を描かない");
            assertFalse(session.frame().editing(), "品物の重ね描きだけでは編集中にしない（キーを画面が奪わない）");
        });
    }

    @Test
    void followsAttributeChangesAndElementsLeavingAndEntering() {
        withSession(SLOTS, 200, 100, session -> {
            Document doc = session.view().domDocument();
            Element b = doc.getElementById("b");
            b.setAttribute("data-ghost-item", "minecraft:dirt");
            assertEquals(List.of("item:minecraft:stone", "item:minecraft:dirt"), texts(ghosts(session)), "属性を付けた要素が加わる");
            TestItem dirt = ghosts(session).get(1);
            assertEquals(List.of(12, 40), List.of(dirt.x(), dirt.y()), "b（38px から 20px の高さ）の中央");

            doc.getElementById("a").removeAttribute("data-ghost-item");
            assertEquals(List.of("item:minecraft:dirt"), texts(ghosts(session)), "属性を外した要素は消える");

            b.setAttribute("data-ghost-item", "  ");
            assertEquals(List.of(), texts(ghosts(session)), "空の値は描かない");

            b.getParentNode().removeChild(b);
            assertEquals(List.of(), texts(ghosts(session)), "文書から外した要素は描かない");

            Element added = doc.createElement("div");
            added.setAttribute("style", "width:20px;height:20px");
            Element inner = doc.createElement("span");
            inner.setAttribute("data-ghost-item", "minecraft:apple");
            inner.setAttribute("style", "display:block;width:20px;height:20px");
            added.appendChild(inner);
            doc.getBody().appendChild(added);
            assertEquals(List.of("item:minecraft:apple"), texts(ghosts(session)), "属性を持つ子孫ごと入れた部分木を拾う");
        });
    }

    @Test
    void documentReplacementDropsTheOldGhosts() {
        withSession(SLOTS, 200, 100, session -> {
            assertEquals(1, ghosts(session).size());
            session.loadLocalHtml("<html><body><p>no slots</p></body></html>", 200, 100);
            assertEquals(List.of(), ghosts(session), "前の文書の品物を残さない");
            session.loadLocalHtml("<html><body style='margin:0'><div data-ghost-item='minecraft:egg' style='width:16px;height:16px'></div></body></html>", 200, 100);
            assertEquals(List.of("item:minecraft:egg"), texts(ghosts(session)), "新しい文書の品物を問い合わせ直す");
        });
    }

    @Test
    void ghostFollowsScrollingAndIsHiddenOutsideTheScrollport() {
        String html = "<html><body style='margin:0'><div id='box' style='width:100px;height:60px;overflow:auto'>"
                + "<div style='height:20px'></div>"
                + "<div data-ghost-item='minecraft:stone' style='width:20px;height:20px'></div>"
                + "<div style='height:300px'></div></div></body></html>";
        withSession(html, 200, 200, session -> {
            TestItem before = only(ghosts(session));
            assertEquals(List.of(2, 22), List.of(before.x(), before.y()));
            HtmlNode box = session.view().document().root.getElementById("box");
            session.view().scrollState().setScroll(box, 0f, 10f);
            TestItem scrolled = only(ghosts(session));
            assertEquals(12, scrolled.y(), "コンテナのスクロールの分だけ上へ");
            session.view().scrollState().setScroll(box, 0f, 30f);
            assertEquals(List.of(), ghosts(session), "スクロールのポートからはみ出す品物は描かない（重ね描きは切り抜きを持たない）");
        });
    }

    private static void withSession(String html, int w, int h, Consumer<SessionContext> body) {
        SessionContext session = new SessionContext("ghostItemSession");
        try {
            session.loadLocalHtml(html, w, h);
            body.accept(session);
        } finally {
            session.view().close();
        }
    }

    /** 変更を消化して確定し、重ね描きのゴーストの品物を返す。 */
    private static List<TestItem> ghosts(SessionContext session) {
        session.view().flushInvalidation();
        session.commit();
        return TestItems.of(session.frame().overlay()).stream().filter(i -> i.id().endsWith("_ghost")).toList();
    }

    private static List<String> texts(List<TestItem> items) {
        return items.stream().map(TestItem::text).toList();
    }

    private static TestItem only(List<TestItem> items) {
        assertEquals(1, items.size(), "品物は 1 つ: " + items);
        return items.get(0);
    }
}
