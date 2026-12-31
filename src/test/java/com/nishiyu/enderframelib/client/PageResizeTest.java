package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ページの大きさは、ページの列の順番が来てから、Minecraft のスレッドが変える（EF2-20）。ページの仕事と同時に変えると、ページの仕事を
 * Minecraft のスレッドが引き受けることがある。ここでは、2 つのスレッドの番を手で進める。
 */
class PageResizeTest {
    private static final String ID = "page_resize";
    private final Thread game = Thread.currentThread();
    /** Minecraft の列と、ページのスレッドの列。 */
    private final Queue<Runnable> gameTasks = new ConcurrentLinkedQueue<>(), logic = new ConcurrentLinkedQueue<>();
    private final List<String> seen = new ArrayList<>();
    private Executor was;
    private SessionContext session;

    @BeforeEach
    void threadsLikeTheGame() throws InterruptedException {
        was = ClientLogicThreads.executor();
        ClientLogicThreads.use(logic::add);
        ClientLogicThreads.useGame(task -> { // EnderFrameClientInit#useGameThreads と同じ
            if (Thread.currentThread() == game) task.run();
            else gameTasks.add(task);
        });
        session = ClientWebManager.getOrCreateSession(ID);
        session.loadLocalHtml("<p>a</p>", 200, 100);
        turns();
        assertEquals(200, session.view().width());
    }

    @AfterEach
    void restore() {
        ClientWebManager.clearSession(ID);
        ClientLogicThreads.use(was);
        ClientLogicThreads.useGame(Runnable::run);
    }

    private Thread pageThread() {
        Thread worker = new Thread(() -> run(logic));
        worker.start();
        return worker;
    }

    /** どちらの列も空になるまで、交代で進める。 */
    private void turns() throws InterruptedException {
        while (!logic.isEmpty() || !gameTasks.isEmpty()) {
            pageThread().join();
            run(gameTasks);
        }
    }

    private static void run(Queue<Runnable> tasks) { for (Runnable next; (next = tasks.poll()) != null;) next.run(); }

    private void look() { session.post(() -> seen.add(session.view().width() + (Thread.currentThread() == game ? " game" : " page"))); }

    @Test
    @DisplayName("ページの仕事の途中では変えない。先に頼んだ仕事の後、後から頼んだ仕事の前に変わる")
    void theSizeChangesInItsTurn() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1), go = new CountDownLatch(1);
        session.post(() -> {
            started.countDown();
            try {
                assertTrue(go.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        });
        look();
        Thread page = pageThread();
        assertTrue(started.await(10, TimeUnit.SECONDS));
        try {
            session.resize(300, 100, 1f);
            session.beginFrame(16, Map::of);
            assertEquals(200, session.view().width(), "ページの仕事の途中で変わった");
            assertEquals(300, session.width(), "頼んだ大きさは、すぐに分かる");
            look();
        } finally {
            go.countDown();
            page.join();
        }
        turns();
        assertEquals(List.of("200 page", "300 page"), seen);
        assertEquals(300, session.view().width());
    }

    @Test
    @DisplayName("ページのスレッドが空いていれば、すぐに変わる")
    void anIdlePageChangesAtOnce() {
        session.resize(300, 100, 1f);
        assertEquals(300, session.view().width());
        assertTrue(logic.isEmpty(), "ページのスレッドに、することを残さない");
    }

    @Test
    @DisplayName("Minecraft が自分の列を捨てても、次のフレームで変わり、ページは続く")
    void aTurnThatMinecraftDropsComesBackWithTheNextFrame() throws InterruptedException {
        session.post(() -> {
            session.requestResize(300, 100);
            look();
        });
        pageThread().join();
        gameTasks.clear(); // ワールドを離れるとき
        session.beginFrame(16, Map::of);
        turns();
        assertEquals(300, session.view().width());
        assertEquals(List.of("300 page"), seen);
    }

    @Test
    @DisplayName("Minecraft の番を待っている間に閉じても、閉じ終える")
    void aPageThatWaitsForMinecraftCanClose() throws InterruptedException {
        session.post(() -> {
            session.requestResize(300, 100);
            look();
        });
        pageThread().join();
        ClientWebManager.clearSession(ID);
        assertTrue(session.view().isClosed());
        turns();
        assertEquals(List.of(), seen);
        assertEquals(200, session.view().width());
    }
}
