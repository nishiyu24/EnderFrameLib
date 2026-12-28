package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * 画面を閉じるとき、Minecraft のスレッドは論理の側の仕事を待たない（EF1-14）。以前は動いている仕事が終わるまで待ち、その仕事が Minecraft の
 * スレッドの答えを待っていると、時間切れ（聞くたびに 1 秒）まで互いに待ち合ってゲームが止まった。
 */
@Timeout(20)
class SessionCloseTest {
    private static final String ID = "session-close";
    /** 待たなかったとみなす時間（以前は 1 回聞くごとに 1,000 ms）。 */
    private static final long SHORT_MS = 300;

    private final Thread game = Thread.currentThread();
    /** Minecraft のスレッドの次の番に動く仕事。 */
    private final ConcurrentLinkedQueue<Runnable> gameTasks = new ConcurrentLinkedQueue<>();
    private Executor was;
    private ExecutorService logic;

    @BeforeEach
    void threadsLikeTheGame() {
        was = ClientLogicThreads.executor();
        logic = java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().factory());
        ClientLogicThreads.use(logic);
        ClientLogicThreads.useGame(task -> {
            if (Thread.currentThread() == game) task.run();
            else gameTasks.add(task);
        });
    }

    @AfterEach
    void restore() {
        for (SessionContext s : ClientWebManager.sessions()) ClientWebManager.clearSession(s.sessionId());
        logic.shutdownNow();
        ClientLogicThreads.use(was);
        ClientLogicThreads.useGame(Runnable::run);
    }

    /** 論理の側で、Minecraft に {@code times} 回聞く仕事を始めさせる。 */
    private List<String> askTheGame(SessionContext session, int times) throws InterruptedException {
        List<String> answers = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch started = new CountDownLatch(1);
        session.post(() -> {
            started.countDown();
            for (int i = 0; i < times; i++) answers.add(ClientLogicThreads.fromGame(() -> "game", "none"));
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        while (gameTasks.isEmpty()) Thread.onSpinWait(); // 聞いて、待ち始めた
        return answers;
    }

    private void runGameUntil(java.util.function.BooleanSupplier done) {
        while (!done.getAsBoolean()) {
            Runnable task = gameTasks.poll();
            if (task != null) task.run();
            else Thread.onSpinWait();
        }
    }

    private static long millis(Runnable work) {
        long t0 = System.nanoTime();
        work.run();
        return (System.nanoTime() - t0) / 1_000_000;
    }

    @Test
    void closingDoesNotWaitForATaskThatAsksTheGame() throws Exception {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        List<String> answers = askTheGame(session, 3);
        long waited = millis(() -> ClientWebManager.clearSession(ID));
        assertTrue(waited < SHORT_MS, "閉じる間にゲームが " + waited + " ms 止まった");
        assertNull(ClientWebManager.getSession(ID));
        runGameUntil(session.view()::isClosed);
        assertEquals(List.of("game", "game", "game"), answers, "動いている仕事は、答えを受け取って最後まで動く");
    }

    /** 閉じると決めた後は、まだ始まっていない仕事を動かさない。欄の値を待っている受け手には「読めない」と知らせる。 */
    @Test
    void tasksThatHaveNotStartedAreDropped() throws Exception {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        askTheGame(session, 1);
        List<String> ran = Collections.synchronizedList(new ArrayList<>());
        session.post(() -> ran.add("queued"));
        session.readFieldValue("name", value -> ran.add("value " + value));
        ClientWebManager.clearSession(ID);
        session.post(() -> ran.add("later"));
        assertEquals("frame", session.answer(() -> "logic", () -> "frame"), "閉じた後は論理の側に聞かない");
        runGameUntil(session.view()::isClosed);
        runGameUntil(() -> !ran.isEmpty());
        assertEquals(List.of("value null"), ran);
    }

    /** 論理の側の仕事の中から閉じても、その仕事の後で閉じる。 */
    @Test
    void aTaskCanCloseItsOwnSession() {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> ClientWebManager.clearSession(ID));
        runGameUntil(session.view()::isClosed);
        assertNull(ClientWebManager.getSession(ID));
    }

    /** ワールドを離れるときは、閉じ終わるまで待つ。その間の仕事は、答えられない Minecraft のスレッドを待たない。 */
    @Test
    void leavingAWorldClosesEverythingWithoutWaitingForEachOther() throws Exception {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        List<String> answers = askTheGame(session, 3);
        long waited = millis(ClientWorld::leave);
        assertTrue(waited < SHORT_MS, "ワールドを離れる間にゲームが " + waited + " ms 止まった");
        assertTrue(session.view().isClosed(), "戻ったときには閉じ終わっている");
        assertEquals(3, answers.size());
        assertEquals("none", answers.getLast(), "答えられないので、代わりの値で続ける");
    }

    /** 追跡表示の板も、板の仕事を待たずに閉じる。 */
    @Test
    void closingABoardDoesNotWaitForItsTasks() throws Exception {
        CountDownLatch started = new CountDownLatch(1), go = new CountDownLatch(1);
        SessionLoop loop = new SessionLoop(logic, () -> false);
        boolean[] closed = new boolean[1];
        loop.post(() -> {
            started.countDown();
            ClientLogicThreads.fromGame(() -> "game", "none");
            try {
                go.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertTrue(millis(() -> loop.close(() -> closed[0] = true)) < SHORT_MS);
        assertEquals(false, closed[0], "動いている仕事の途中では閉じない");
        go.countDown();
        runGameUntil(() -> closed[0]);
    }

    /** 終わらない仕事があっても、ゲームは終われる。 */
    @Test
    void aTaskThatNeverEndsDoesNotKeepTheGameOpen() throws Exception {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        CountDownLatch started = new CountDownLatch(1), never = new CountDownLatch(1);
        session.post(() -> {
            started.countDown();
            try {
                never.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        try {
            long waited = millis(ClientWorld::exitGame);
            assertTrue(waited < 5_000, "終わるまでに " + waited + " ms 待った");
        } finally {
            never.countDown();
            runGameUntil(session.view()::isClosed);
            ClientViews.shutdown();
        }
    }

    /** 時間切れの後に、遅れて出来た物を放っておかない。始まってもいなければ、作らない。 */
    @Test
    void whatIsMadeTooLateIsHandedBack() throws Exception {
        List<String> made = Collections.synchronizedList(new ArrayList<>()), unused = Collections.synchronizedList(new ArrayList<>());
        var asked = logic.submit(() -> ClientLogicThreads.fromGame(() -> "never", "none", 1, unused::add));
        assertEquals("none", asked.get());
        runGameUntil(gameTasks::isEmpty);
        assertEquals(List.of(), unused, "誰も待っていないので、作り始めない");

        CountDownLatch making = new CountDownLatch(1), finish = new CountDownLatch(1);
        var slow = logic.submit(() -> ClientLogicThreads.fromGame(() -> {
            making.countDown();
            try {
                finish.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            made.add("view");
            return "view";
        }, "none", 200, unused::add));
        while (gameTasks.isEmpty()) Thread.onSpinWait();
        Thread maker = new Thread(() -> gameTasks.poll().run());
        maker.start();
        assertTrue(making.await(5, TimeUnit.SECONDS));
        assertEquals("none", slow.get());
        finish.countDown();
        maker.join();
        assertEquals(List.of("view"), made);
        assertEquals(List.of("view"), unused, "遅れて出来た物は、片付ける側へ渡す");
    }
}
