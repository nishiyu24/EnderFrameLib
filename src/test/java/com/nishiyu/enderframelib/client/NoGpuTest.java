package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ページを描く準備（Minecraft の OpenGL の上の、描画の入れ物）に失敗する PC（EF1-19）: 例外は抜けず、ページは動くだけで、描く所に理由が出る。 */
class NoGpuTest {
    private static final String ID = "no_gpu";

    @BeforeEach
    void breakTheGpu() { SessionTesting.breakTheGpu(); }

    @AfterEach
    void close() {
        SessionTesting.noHostWindow();
        ClientWebManager.clearSession(ID);
    }

    @Test
    @DisplayName("ページの画面を作っても例外が抜けず、値もクリックも届く")
    void aScreenOpensAndWorks() {
        EnderScreenDelegate screen = new EnderScreenDelegate(ID);
        screen.bindScreen();
        SessionContext session = ClientWebManager.getSession(ID);
        session.loadLocalHtml("<body style='margin:0'><button id=b style='width:80px;height:30px'>0</button></body>", 200, 100);
        SessionTesting.step(session);
        SessionTesting.read(session, () -> {
            session.element("b").addEventListener("click", e -> session.element("b").setTextContent("1"));
            return null;
        });
        session.input().press(10, 10, 0);
        session.input().release(10, 10, 0);
        SessionTesting.step(session);
        assertEquals("1", SessionTesting.read(session, () -> session.element("b").getTextContent()));
        screen.closeScreen();
    }

    @Test
    @DisplayName("追跡表示の板を作っても例外が抜けず、描けない板は組まない")
    void trackersAreLeftOut() {
        SessionTesting.noHostWindow();
        ClientWebManager.initOrBindSession(ID, "<div data-tracker style='display:none'><b>{{name}}</b></div>", null, 640, 360, false);
        SessionContext session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        assertNotNull(session.hud().tracker());
        breakTheGpu(); // ページは描けて、板の分だけが作れない
        try (TrackerBoards boards = new TrackerBoards(session, session.hud().tracker(), 1)) {
            UUID cow = new UUID(0, 1);
            for (int i = 0; i < 10; i++) {
                boards.want(List.of(new TrackerBoards.Wanted(cow, Map.of("name", "cow"))), Set.of(cow), Map::of);
                boards.step(1000 + i * 16, true);
            }
            assertTrue(boards.shown().boards().isEmpty(), "出しても見えない板に、フレームごとの仕事をしない");
        }
    }

    /** ページ {@code i} を開き、描けるかを返す。 */
    private static boolean opens(int i) {
        SessionContext session = ClientWebManager.getOrCreateSession(ID + i);
        try {
            return !ClientViews.cannotDraw(session.view());
        } finally {
            ClientWebManager.clearSession(ID + i);
        }
    }

    @Test
    @DisplayName("1 分の間ページを開き続けても、準備を試すのは 8 回までで、記録は 1 度だけ")
    void theFailureIsRememberedAndLoggedOnce() {
        double[] now = {0};
        int[] asked = {0};
        SessionTesting.hostWindow(() -> {
            asked[0]++;
            throw new IllegalStateException("no OpenGL context");
        }, () -> now[0]);
        List<String> logged = LoggedLines.during(() -> {
            for (int i = 0; i < 240; i++) {
                assertFalse(opens(i));
                now[0] += 250;
            }
        });
        assertTrue(asked[0] >= 6 && asked[0] <= 8, "試した回数 " + asked[0]);
        assertEquals(1, logged.stream().filter(line -> line.contains("could not prepare drawing")).count(), logged::toString);
    }

    @Test
    @DisplayName("ビューを作れないのが、描く準備のせいでなければ、前のとおり例外を返し、描けない PC とはみなさない")
    void aPageThatFailsForAnotherReasonIsNotBlamedOnTheGpu() {
        int[] asked = {0};
        SessionTesting.hostWindow(() -> {
            asked[0]++;
            throw new IllegalStateException("no OpenGL context");
        }, () -> 0);
        List<String> logged = LoggedLines.during(() -> {
            for (int i = 0; i < 2; i++) assertThrows(IllegalStateException.class, () -> ClientViews.create(40, 30, 1f, n -> n, b -> { throw new IllegalArgumentException("a broken extension"); }));
        });
        assertEquals(2, asked[0], "次のページも、初めから試す");
        assertEquals(List.of(), logged);
        IllegalStateException same = new IllegalStateException("thrown twice");
        SessionTesting.hostWindow(() -> { throw same; }, () -> 0);
        assertSame(same, assertThrows(IllegalStateException.class, () -> ClientViews.create(40, 30, 1f, n -> n, b -> { throw same; })));
    }

    @Test
    @DisplayName("描けないことは、どのページを開いても、ゲームを終えるまで 1 度だけ知らせる")
    void thePlayerIsToldOnce() {
        PageNotices notices = new PageNotices();
        assertEquals(new PageNotices.Notice("cannot_draw", "", 0), notices.cannotDraw("a", 0));
        assertNull(notices.cannotDraw("a", 9 * PageNotices.GAP_MS));
        assertNull(notices.cannotDraw("b", 18 * PageNotices.GAP_MS));
        notices.leaveWorld();
        assertNull(notices.cannotDraw("a", 27 * PageNotices.GAP_MS), "次のワールド");
        for (String language : List.of("en_us", "ja_jp")) {
            Map<String, String> texts = LanguageFiles.read(language);
            assertNotNull(texts.get("enderframelib.notice.cannot_draw"), language);
            assertNotNull(texts.get("enderframelib.notice.cannot_draw.text"), language);
        }
    }
}
