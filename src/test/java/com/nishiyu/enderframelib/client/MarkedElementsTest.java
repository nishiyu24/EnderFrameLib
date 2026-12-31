package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface.GhostPlacement;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ゴーストのアイテム（{@code data-ghost-item}）は MOD がアイテムとして重ねて描き、エンジンは描かない（M9-3B ②。決定 CH: 独自の属性の機能をエンジンの
 * 塗りに置かない）。印のついた要素（{@link MarkedElements}）は属性の付け外し・要素の出入り・文書の差し替えに従い、置く位置は確定したフレームの
 * 要素の外形から決める（スクロールに従い、ポートの外は描かない。M6f-7C で公開の FrameSnapshot から引くようにした）。
 */
class MarkedElementsTest {

    private static final String SLOTS = "<html><body style='margin:0'>"
            + "<div id='a' data-ghost-item='minecraft:stone' style='width:18px;height:18px;margin:10px'></div>"
            + "<div id='b' style='width:40px;height:20px'></div></body></html>";

    @Test
    void ghostItemIsCenteredOnTheElementAndNotPaintedByTheEngine() {
        withSession(SLOTS, 200, 100, session -> {
            GhostPlacement ghost = only(ghosts(session));
            assertEquals("minecraft:stone", ghost.item());
            assertEquals(List.of(11.0, 11.0), List.of(ghost.x(), ghost.y()), "枠の箱の中央の 16×16");
            int[] px = pixels(session);
            assertEquals(0, px[20 * session.view().pixelWidth() + 20] >>> 24, "エンジンは独自の属性のアイテムを描かない（透明のまま）");
            assertFalse(session.frame().editing(), "アイテムの重ね描きだけでは編集中にしない（キーを画面が奪わない）");
        });
    }

    @Test
    void followsAttributeChangesAndElementsLeavingAndEntering() {
        withSession(SLOTS, 200, 100, session -> {
            Document doc = session.dom();
            Element b = doc.getElementById("b");
            b.setAttribute("data-ghost-item", "minecraft:dirt");
            assertEquals(List.of("minecraft:stone", "minecraft:dirt"), items(ghosts(session)), "属性を付けた要素が加わる");
            GhostPlacement dirt = ghosts(session).get(1);
            assertEquals(List.of(12.0, 40.0), List.of(dirt.x(), dirt.y()), "b（38px から 20px の高さ）の中央");

            doc.getElementById("a").removeAttribute("data-ghost-item");
            assertEquals(List.of("minecraft:dirt"), items(ghosts(session)), "属性を外した要素は消える");

            b.setAttribute("data-ghost-item", "  ");
            assertEquals(List.of(), items(ghosts(session)), "空の値は描かない");

            b.getParentNode().removeChild(b);
            assertEquals(List.of(), items(ghosts(session)), "文書から外した要素は描かない");

            Element added = doc.createElement("div");
            added.setAttribute("style", "width:20px;height:20px");
            Element inner = doc.createElement("span");
            inner.setAttribute("data-ghost-item", "minecraft:apple");
            inner.setAttribute("style", "display:block;width:20px;height:20px");
            added.appendChild(inner);
            doc.getBody().appendChild(added);
            assertEquals(List.of("minecraft:apple"), items(ghosts(session)), "属性を持つ子孫ごと入れた部分木を拾う");
        });
    }

    @Test
    void documentReplacementDropsTheOldGhosts() {
        withSession(SLOTS, 200, 100, session -> {
            assertEquals(1, ghosts(session).size());
            session.loadLocalHtml("<html><body><p>no slots</p></body></html>", 200, 100);
            assertEquals(List.of(), ghosts(session), "前の文書のアイテムを残さない");
            session.loadLocalHtml("<html><body style='margin:0'><div data-ghost-item='minecraft:egg' style='width:16px;height:16px'></div></body></html>", 200, 100);
            assertEquals(List.of("minecraft:egg"), items(ghosts(session)), "新しい文書のアイテムを問い合わせ直す");
        });
    }

    @Test
    void ghostFollowsScrollingAndIsHiddenOutsideTheScrollport() {
        String html = "<html><body style='margin:0'><div id='box' style='width:100px;height:60px;overflow:auto'>"
                + "<div style='height:20px'></div>"
                + "<div data-ghost-item='minecraft:stone' style='width:20px;height:20px'></div>"
                + "<div style='height:300px'></div></div></body></html>";
        withSession(html, 200, 200, session -> {
            GhostPlacement before = only(ghosts(session));
            assertEquals(List.of(2.0, 22.0), List.of(before.x(), before.y()));
            session.dom().getElementById("box").setScrollTop(10);
            assertEquals(12.0, only(ghosts(session)).y(), "コンテナのスクロールの分だけ上へ");
            session.dom().getElementById("box").setScrollTop(30);
            assertEquals(List.of(), ghosts(session), "スクロールのポートからはみ出すアイテムは描かない（重ね描きは切り抜きを持たない）");
        });
    }

    @Test
    void membershipFollowsASelector() {
        // 動画の要素（video[src]）のように、属性に加えて要素の種類で選ぶ印
        MarkedElements videos = new MarkedElements("src", "video[src]");
        withSession("<video id=v src='a.mp4'></video><img src='b.png'>", 100, 100, session -> {
            assertEquals(List.of("v"), videos.elements(session.dom()).stream().map(Element::getId).toList());
            long v0 = videos.version();
            session.dom().getElementById("v").removeAttribute("src");
            assertTrue(videos.elements(session.dom()).isEmpty());
            assertTrue(videos.version() != v0, "出入りで版が変わる");
        });
    }

    private static void withSession(String html, int w, int h, Consumer<SessionContext> body) {
        String id = "ghostItemSession";
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        try {
            session.loadLocalHtml(html, w, h);
            body.accept(session);
        } finally {
            ClientWebManager.clearSession(id);
        }
    }

    /** 変更を消化して確定し、置くゴーストのアイテムを返す。 */
    private static List<GhostPlacement> ghosts(SessionContext session) {
        SessionFrame f = SessionTesting.step(session);
        return MinecraftHostSurface.ghostPlacements(f.committed(), f.ghosts());
    }

    private static int[] pixels(SessionContext session) {
        SessionFrame f = SessionTesting.step(session);
        assertTrue(session.view().render(f.committed(), session.nowMs(), List.of()));
        return session.view().pixels();
    }

    private static List<String> items(List<GhostPlacement> items) {
        return items.stream().map(GhostPlacement::item).toList();
    }

    private static GhostPlacement only(List<GhostPlacement> items) {
        assertEquals(1, items.size(), "アイテムは 1 つ: " + items);
        return items.get(0);
    }
}
