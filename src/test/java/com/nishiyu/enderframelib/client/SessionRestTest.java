package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** 要らないページの論理のフレームを動かさない（EF3-1）: 止まったページ・見えないページ・間隔の合うページ・休んだ後の時計。 */
class SessionRestTest {
    private static final String ID = "session_rest";
    private static final int FRAME = 10;
    private double now = 1_000_000;
    private int envReads;
    private boolean painted;
    private final SessionContext session = ClientWebManager.getOrCreateSession(ID);

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private void load(String body) {
        session.onLogic(() -> session.loadLocalHtml("<html><body style='margin:0'>" + body + "</body></html>", 200, 100));
        frames(5, true);
    }

    /** {@code count} フレーム進め、動いた論理のフレームの数を返す。{@code drawn} なら毎フレーム描く。 */
    private long frames(int count, boolean drawn) { return frames(count, drawn, 0); }

    private long frames(int count, boolean drawn, int every) {
        long before = session.stats().logicFrames();
        for (int i = 0; i < count; i++) {
            now += FRAME;
            session.beginFrame(now, () -> {
                envReads++;
                return Map.of("@player.health", "20", "player.health", "20");
            });
            if (!drawn) continue;
            session.seenAt(now);
            session.drawn(now, every);
            painted = session.frame().hasScene() && session.view().render(session.frame().committed(), now, List.of());
        }
        return session.stats().logicFrames() - before;
    }

    private <T> T inPage(java.util.function.Function<Window, T> read) { return SessionTesting.read(session, () -> read.apply(session.view().window())); }

    private boolean is(java.util.function.Predicate<Window> question) { return inPage(question::test); }

    private String text(String id) { return inPage(w -> w.getDocument().getElementById(id).getTextContent()); }

    private float widthInFrame(String id) {
        return (float) session.frame().committed().bounds(inPage(w -> session.view().elements().handle(w.getDocument().getElementById(id)))).orElseThrow().getWidth();
    }

    @Test
    @DisplayName("見えていて止まったページは動かさず、変えたら次のフレームで組む")
    void aStillPageRestsUntilItChanges() {
        load("<div id=a style='width:40px;height:20px;background:#c00'></div>");
        assertEquals(0, frames(300, true));
        session.post(() -> session.element("a").getStyle().setProperty("width", "120px"));
        assertTrue(frames(1, true) >= 1);
        assertEquals(120f, widthInFrame("a"), 0.5f);
        frames(3, true);
        assertEquals(0, frames(300, true));
    }

    @Test
    @DisplayName("同じ所に照準が当たっているだけの止まったページは動かさない。ページが変わったら、動かない照準の下を調べ直す")
    void aRestingPointerDoesNotWakeThePage() {
        load("<style>div{width:50px;height:50px}#b:hover{background:#0c0}</style><div id=a></div><div id=b></div>");
        session.input().hover(10, 60);
        frames(5, true);
        assertTrue(is(w -> w.getDocument().getElementById("b").matches(":hover")));
        session.input().hover(10, 60); // 当たって色が変わったので、もう 1 度だけ調べる
        frames(3, true);
        for (int i = 0; i < 50; i++) {
            session.input().hover(10, 60);
            assertEquals(0, frames(1, true), "i=" + i);
        }
        assertTrue(session.inUse(ClientFrameClock.now()), "照準は当たったまま（描き直しの順番を待たせない）");
        session.post(() -> session.element("a").getStyle().setProperty("height", "80px"));
        frames(2, true);
        session.input().hover(10, 60);
        frames(1, true);
        assertFalse(is(w -> w.getDocument().getElementById("b").matches(":hover")), "下に来た別の要素に当たる");
    }

    @Test
    @DisplayName("休んだ後に登録したタイマーは、休んでいた時間だけ早く動いたりしない")
    void timersSetAfterARestAreNotEarly() {
        load("<p id=n>0</p>");
        assertEquals(0, frames(1000, true), "10 秒休む");
        double set = now;
        double[] fired = {0};
        session.post(() -> session.view().window().setTimeout(() -> {
            fired[0] = now;
            session.element("n").setTextContent("1");
        }, 500));
        frames(40, true);
        assertEquals(0, fired[0], "400 ms ではまだ");
        long moved = frames(40, true);
        assertEquals(500, fired[0] - set, 2 * FRAME);
        assertEquals("1", text("n"));
        assertTrue(moved <= 4, "期限の前後だけ動く: " + moved);
    }

    @Test
    @DisplayName("休んだ後のクリックで登録したタイマーも同じ")
    void timersSetByAClickAfterARestAreNotEarly() {
        load("<button id=b style='width:100px;height:50px'>b</button>");
        double[] fired = {0};
        session.onLogic(() -> session.element("b").addEventListener("click", e -> session.view().window().setTimeout(() -> fired[0] = now, 300)));
        frames(1000, true);
        double set = now;
        session.input().press(20, 20, 0);
        session.input().release(20, 20, 0);
        frames(60, true);
        assertEquals(300, fired[0] - set, 2 * FRAME);
    }

    @Test
    @DisplayName("動くページは、ワールドの面では描き直す間隔、画面では毎フレーム動かす")
    void aMovingPageFollowsThePaceOfItsSurface() {
        load("<p id=n>0</p>");
        AtomicInteger calls = new AtomicInteger();
        session.post(() -> again(session.view().window(), calls));
        frames(5, true);
        calls.set(0);
        assertEquals(100, frames(100, true), 2);
        assertEquals(100, calls.get(), 2);
        frames(5, true, 33);
        calls.set(0);
        assertEquals(1000 / 30.0, frames(100, true, 33), 2, "1 秒に約 30 回（10 ms のフレームでは 30 ms ごと）");
        assertEquals(1000 / 30.0, calls.get(), 2);
    }

    private static void again(Window w, AtomicInteger calls) {
        w.requestAnimationFrame(t -> {
            calls.incrementAndGet();
            again(w, calls);
        });
    }

    @Test
    @DisplayName("見えないページは休む: requestAnimationFrame は止まり、タイマーは 1 秒に 1 度まで。見えたら溜まった変更をまとめて出す")
    void anUnseenPageRestsAndCatchesUpWhenSeen() {
        load("<p id=n>0</p><div id=a style='width:40px;height:20px'></div>");
        AtomicInteger frames = new AtomicInteger(), ticks = new AtomicInteger();
        List<Boolean> hidden = new ArrayList<>();
        session.post(() -> {
            Window w = session.view().window();
            again(w, frames);
            w.setInterval(ticks::incrementAndGet, 100);
            w.getDocument().addEventListener("visibilitychange", e -> hidden.add(w.getDocument().isHidden()));
        });
        frames(5, true);
        frames(110, false);
        assertEquals(List.of(true), hidden);
        frames.set(0);
        ticks.set(0);
        long moved = frames(500, false);
        assertEquals(0, frames.get());
        assertEquals(5, ticks.get(), 1);
        assertTrue(moved <= 7, "5 秒でタイマーの分だけ: " + moved);

        session.post(() -> session.element("a").getStyle().setProperty("width", "120px"));
        frames(3, false);
        assertEquals(40f, widthInFrame("a"), 0.5f, "見えない間は組まない");
        frames(1, true);
        assertEquals(120f, widthInFrame("a"), 0.5f, "見えたフレームで頼む（試験では、その場で組み終わる）");
        assertEquals(List.of(true, false), hidden);
        frames(10, true);
        assertTrue(frames.get() >= 9);
    }

    @Test
    @DisplayName("途中で失敗した仕事も、それまでの変更を次のフレームで出す")
    void aFailedTaskStillShowsWhatItChanged() {
        load("<div id=a style='width:40px;height:20px'></div>");
        frames(100, true);
        session.post(() -> {
            session.element("a").getStyle().setProperty("width", "120px");
            throw new IllegalStateException("test");
        });
        assertTrue(session.touched());
        frames(1, true);
        assertEquals(120f, widthInFrame("a"), 0.5f);
    }

    @Test
    @DisplayName("描いているページは、ほかの知らせが無くても隠れない")
    void drawingAloneKeepsAPageVisible() {
        load("<p>x</p>");
        for (int i = 0; i < 300; i++) {
            now += FRAME;
            session.beginFrame(now, Map::of);
            session.drawn(now, 33);
        }
        assertFalse(is(w -> w.getDocument().isHidden()));
    }

    @Test
    @DisplayName("背を向けた、止まったページは 1 度も動かさない")
    void anUnseenStillPageNeverMoves() {
        load("<p>x</p>");
        frames(110, false);
        assertEquals(0, frames(1000, false));
    }

    @Test
    @DisplayName("見えない間に入れ替えたページは、見えたときに出る")
    void aPageLoadedOutOfSightIsShownWhenSeen() {
        load("<p id=n style='width:40px'>old</p>");
        frames(110, false);
        session.post(() -> session.loadLocalHtml("<p id=n style='width:120px'>new</p>", 200, 100));
        frames(3, false);
        assertEquals("new", text("n"), "文書は届いたときに入れ替わる");
        long before = session.frame().committed().frameNumber();
        frames(1, true);
        assertTrue(session.frame().committed().frameNumber() > before);
        assertEquals(120f, widthInFrame("n"), 0.5f);
    }

    @Test
    @DisplayName("見えなくても動かすと決めたページは、休まない")
    void aPageMayAskToRunOutOfSight() {
        load("<p id=n>0</p>");
        AtomicInteger calls = new AtomicInteger();
        session.post(() -> again(session.view().window(), calls));
        session.runsWhenHidden(true);
        frames(110, false);
        calls.set(0);
        frames(100, false);
        assertEquals(1000 / 30.0, calls.get(), 3);
        assertFalse(is(w -> w.getDocument().isHidden()));
        session.runsWhenHidden(false);
        frames(2, false);
        assertTrue(is(w -> w.getDocument().isHidden()));
    }

    @Test
    @DisplayName("Java で変えた場面は、止まったページでも描き直す。自分で回る場面は動かし続ける")
    void scenesWakeTheirPage() {
        load("<mc-scene id=s style='display:block;width:50px;height:50px'></mc-scene>");
        frames(5, true);
        assertEquals(0, frames(100, true), "止まった場面");
        WebSceneContext.getOrCreate(ID, "s").setZoom(2f);
        assertTrue(frames(1, true) >= 1);
        assertTrue(painted);
        frames(3, true);
        assertEquals(0, frames(100, true));
        session.post(() -> session.element("s").setAttribute("auto-rotate", "true"));
        frames(3, true);
        assertEquals(100, frames(100, true), 1);
    }

    @Test
    @DisplayName("テンプレート変数は、見えているページの分だけ、使うページだけにコピーする")
    void variablesAreReadOnlyForPagesThatShowThem() {
        load("<p>x</p>");
        envReads = 0;
        frames(100, true);
        assertEquals(0, envReads, "変数の無いページ");
        load("<p id=n>{{@player.health}}</p>");
        envReads = 0;
        assertTrue(frames(100, true) <= 12, "コピーするときだけ動く");
        assertEquals(10, envReads, 1);
        assertEquals("20", text("n"));
        frames(110, false);
        envReads = 0;
        frames(100, false);
        assertEquals(0, envReads);
    }
}
