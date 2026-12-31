package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.host.ViewOutput;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ゲームが動かしているページを、裏のスレッドから操作する（EF13-4）。自分で時刻を進めるページは {@code PageTestsTest} が見る。 */
class PageHandsTest {
    private static final String ID = "devtools_hands";

    private final SessionContext session = ClientWebManager.getOrCreateSession(ID);

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    /** プレイヤーのマウスが、ページの別の所にあるか（ゲームは、ページが変わるたびにその場所を送る）。 */
    private volatile boolean realMouse;

    /** {@code work} を裏で動かし、終わるまで、ゲームの代わりにフレームを進める。 */
    private void whileTheGameRuns(Runnable work) throws Exception {
        CompletableFuture<Void> done = CompletableFuture.runAsync(work);
        for (long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20); !done.isDone() && System.nanoTime() < end; Thread.sleep(1)) {
            if (realMouse) session.input().hover(210, 210);
            SessionTesting.step(session);
        }
        done.get(1, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("出ているページの時計は、ゲームのフレームを待つ。操作の後には、その結果が見える")
    void waitsForTheFramesOfTheGame() throws Exception {
        session.post(() -> session.loadLocalHtml("<button id=a>a</button><p id=n>0</p>", 400, 300));
        SessionTesting.step(session);
        SessionTesting.read(session, () -> {
            session.element("a").addEventListener("click", e -> session.element("n").setTextContent("1"));
            return null;
        });
        PageHands hands = new PageHands(session, new PageClock.Live(session));
        whileTheGameRuns(() -> {
            hands.click("#a");
            assertEquals("1", hands.text("#n"));
            hands.settle();
        });
        assertTrue(hands.clock().now() > 0);
    }

    @Test
    @DisplayName("画面に出ているページでは、ゲームが毎フレーム本当のマウスの場所を送っても、頼んだ所が押される")
    void clicksWhileTheRealMouseIsElsewhere() throws Exception {
        session.post(() -> session.loadLocalHtml("<style>#a:hover{color:red}#z:hover{color:blue}</style><button id=a>a</button><p id=n>0</p><p id=z style='position:absolute;left:200px;top:200px'>z</p>", 400, 300));
        SessionTesting.step(session);
        SessionTesting.read(session, () -> {
            session.element("a").addEventListener("click", e -> session.element("n").setTextContent("1"));
            return null;
        });
        PageHands hands = new PageHands(session, new PageClock.Live(session));
        realMouse = true;
        whileTheGameRuns(() -> {
            hands.click("#a");
            assertEquals("1", hands.text("#n"));
        });
    }

    @Test
    @DisplayName("止まっているページは、ゲームが休ませる。操作の後に待つのは、次のフレームまで")
    void aRestingPageDoesNotMakeUsWait() throws Exception {
        session.post(() -> session.loadLocalHtml("<h1>Shop</h1><p id=n>0</p>", 400, 300));
        SessionTesting.step(session);
        PageHands hands = new PageHands(session, new PageClock.Live(session), true);
        int frames = 0;
        try (ViewOutput screen = session.view().openOutput(1)) { // 描いていないページのビューは、いつも次のフレームが要ると答える
            CompletableFuture<Void> done = null;
            for (double now = session.nowMs() + 16; (done == null || !done.isDone()) && frames < 20_000; now += 16, frames++, Thread.sleep(1)) {
                if (frames == 50) done = CompletableFuture.runAsync(hands::settle); // もう休んでいる
                SessionTesting.gameFrame(session, now);
                screen.render(session.frame().committed(), now);
            }
            done.get(1, TimeUnit.SECONDS);
        }
        assertTrue(frames < 50 + 300, "待ったフレーム " + (frames - 50));
    }

    @Test
    @DisplayName("つかむ要素と行き先の要素は、両方が見える所まで送ってから、場所を答える。同時に見えないなら断る（EF13-15）")
    void bothEndsOfADragAreInView() {
        session.steer();
        session.post(() -> session.loadLocalHtml("""
                <style>body{margin:0} #list{height:100px;overflow:auto} #list div{height:30px} .gap{height:300px!important}</style>
                <div id=list><div id=a>a</div><div class=gap></div><div id=b>b</div><div id=c>c</div><div class=gap></div><div id=d>d</div></div>""", 400, 300));
        PageHands hands = new PageHands(session, new PageClock.Steered(session, Map.of()));
        PageHands.Spot[] near = hands.spots("#b", "#c");
        assertEquals(30, near[1].y() - near[0].y(), 0.5, "同じ送りで測った 2 つの場所");
        PageHands.Spot[] back = hands.spots("#c", "#b");
        assertEquals(-30, back[1].y() - back[0].y(), 0.5);
        for (PageHands.Spot each : back) assertTrue(each.y() > 0 && each.y() < 100, "どちらも見えている: " + each);
        assertEquals("#a and #d cannot be seen at the same time", assertThrows(PageHands.Missed.class, () -> hands.spots("#a", "#d")).getMessage());
        assertEquals("no element matches #e", assertThrows(PageHands.Missed.class, () -> hands.spots("#a", "#e")).getMessage());
    }

    @Test
    @DisplayName("動かないページは、待たずに落ち着く")
    void aStillPageSettlesAtOnce() {
        session.steer();
        session.post(() -> session.loadLocalHtml("<h1>Shop</h1><button>Buy</button><input type=password data-model=pin>", 400, 300));
        PageClock clock = new PageClock.Steered(session, Map.of("@lang", "en_us", "@fps", "60"));
        PageHands hands = new PageHands(session, clock);
        hands.settle();
        double at = clock.now();
        hands.settle();
        assertTrue(clock.now() - at < 60, "進んだ " + (clock.now() - at) + " ms");
    }

    @Test
    @DisplayName("回り続ける 3D のあるページは、いつも同じ時刻（1 秒後）で落ち着く。ビューは、Minecraft の中身が動くことを知らない")
    void aTurningSceneSettlesAfterOneSecond() {
        session.steer();
        session.post(() -> session.loadLocalHtml("<mc-scene id=s auto-rotate=true style='display:block;width:50px;height:50px'></mc-scene>", 400, 300));
        PageClock clock = new PageClock.Steered(session, Map.of());
        new PageHands(session, clock).settle();
        assertEquals(1000, clock.now(), 40);
        double before = clock.now();
        new PageHands(session, clock, true).settle();
        assertEquals(before, clock.now(), 40, "3D を止めて撮るなら、待たない");
    }

    @Test
    @DisplayName("3D を止めて撮るなら、ゲームが出しているページでも待たない。まだ描いていないフレームがあることを、動きと見ない")
    void aShownPageWithATurningSceneSettlesAtOnce() throws Exception {
        session.post(() -> session.loadLocalHtml("<mc-scene id=s auto-rotate=true style='display:block;width:50px;height:50px'></mc-scene>", 400, 300));
        SessionTesting.step(session);
        PageHands hands = new PageHands(session, new PageClock.Live(session), true);
        whileTheGameRuns(() -> {
            double at = hands.clock().now();
            hands.settle();
            assertTrue(hands.clock().now() - at < 500, "進んだ " + (hands.clock().now() - at) + " ms");
        });
    }

    @Test
    @DisplayName("自分で進めるページでは、届く物を待っても、時刻は動かない")
    void waitingDoesNotMoveTheClock() {
        session.steer();
        session.post(() -> session.loadLocalHtml("<p id=n>0</p>", 400, 300));
        PageClock clock = new PageClock.Steered(session, Map.of());
        clock.frame();
        double at = clock.now();
        session.post(() -> session.element("n").setTextContent("1"));
        clock.receive();
        assertEquals("1", new PageHands(session, clock).text("#n"));
        assertEquals(at, clock.now());
        clock.pass(100);
        assertEquals(at + 100, clock.now(), 1);
    }

    @Test
    @DisplayName("ゲームが時刻を進めるページを、自分では進めない")
    void refusesToSteerAPageOfTheGame() {
        assertFalse(session.steered());
        assertThrows(IllegalArgumentException.class, () -> new PageClock.Steered(session, Map.of()));
    }
}
