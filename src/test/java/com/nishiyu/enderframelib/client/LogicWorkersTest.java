package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 重いページがあっても、ほかのページの論理の仕事が待たされないこと（EF3-10。{@link LogicWorkers}）。 */
class LogicWorkersTest {
    private final LogicWorkers workers = new LogicWorkers(2);
    private final AtomicBoolean stop = new AtomicBoolean();

    @AfterEach
    void close() { stop.set(true); }

    private SessionLoop loop(boolean front) { return new SessionLoop(workers, () -> front); }

    /** いつも次の仕事が並んでいる重いページ（動かしている間に、次のフレームの頼みが入る）。動いた回数を返す。 */
    private AtomicInteger heavy(boolean front, int ms) {
        AtomicInteger ran = new AtomicInteger();
        again(loop(front), ms, ran);
        return ran;
    }

    private void again(SessionLoop loop, int ms, AtomicInteger ran) {
        loop.post(() -> {
            if (stop.get()) return;
            again(loop, ms, ran);
            for (long end = System.nanoTime() + ms * 1_000_000L; System.nanoTime() < end; ) Thread.onSpinWait();
            ran.incrementAndGet();
        });
    }

    /** {@code loop} に入れた仕事が始まるまでのミリ秒。 */
    private static double wait(SessionLoop loop) throws InterruptedException {
        CountDownLatch ran = new CountDownLatch(1);
        long from = System.nanoTime();
        loop.post(ran::countDown);
        assertTrue(ran.await(5, TimeUnit.SECONDS), "5 秒待っても動かない");
        return (System.nanoTime() - from) / 1e6;
    }

    @Test
    @DisplayName("重いページが 2 枚あっても、ほかの奥のページの仕事は動く")
    void heavyPagesDoNotStarveTheOthers() throws Exception {
        heavy(false, 20);
        heavy(false, 20);
        Thread.sleep(50);
        wait(loop(false));
    }

    @Test
    @DisplayName("奥のページがどれだけ重くても、手前のページの仕事は、その 1 つが終わるのを待たない")
    void aFrontPageDoesNotWaitForHeavyPagesBehind() throws Exception {
        for (int i = 0; i < 4; i++) heavy(false, 200);
        Thread.sleep(50);
        SessionLoop front = loop(true);
        double best = Double.MAX_VALUE;
        for (int i = 0; i < 5; i++) best = Math.min(best, wait(front));
        assertTrue(best < 50, "最も短くて " + best + " ms");
    }

    @Test
    @DisplayName("手前のページが全て重くても、奥のページは進む")
    void heavyFrontPagesLeaveOneWorkerForTheRest() throws Exception {
        for (int i = 0; i < 4; i++) heavy(true, 20);
        AtomicInteger behind = heavy(false, 5);
        Thread.sleep(500);
        assertTrue(behind.get() >= 5, "500 ms で " + behind.get() + " 回");
    }

    @Test
    @DisplayName("奥のページは、同時に 2 つまで")
    void onlyTwoPagesBehindRunAtOnce() throws Exception {
        AtomicInteger now = new AtomicInteger(), most = new AtomicInteger();
        CountDownLatch all = new CountDownLatch(12);
        for (int i = 0; i < 12; i++) {
            loop(false).post(() -> {
                most.accumulateAndGet(now.incrementAndGet(), Math::max);
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                now.decrementAndGet();
                all.countDown();
            });
        }
        assertTrue(all.await(5, TimeUnit.SECONDS));
        assertEquals(2, most.get());
    }

    @Test
    @DisplayName("並び直しても、1 つのページの仕事は入れた順に 1 つずつ動く")
    void aPageKeepsItsOrder() throws Exception {
        heavy(false, 3);
        heavy(true, 3);
        SessionLoop[] loops = {loop(false), loop(true)};
        List<List<Integer>> ran = List.of(Collections.synchronizedList(new ArrayList<>()), Collections.synchronizedList(new ArrayList<>()));
        CountDownLatch all = new CountDownLatch(200);
        AtomicInteger[] inside = {new AtomicInteger(), new AtomicInteger()};
        AtomicInteger overlaps = new AtomicInteger();
        for (int i = 0; i < 100; i++) {
            int n = i;
            for (int l = 0; l < 2; l++) {
                int which = l;
                loops[l].post(() -> {
                    if (inside[which].incrementAndGet() > 1) overlaps.incrementAndGet();
                    for (long end = System.nanoTime() + 200_000; System.nanoTime() < end; ) Thread.onSpinWait();
                    ran.get(which).add(n);
                    inside[which].decrementAndGet();
                    all.countDown();
                });
            }
        }
        assertTrue(all.await(10, TimeUnit.SECONDS));
        List<Integer> order = java.util.stream.IntStream.range(0, 100).boxed().toList();
        assertEquals(order, ran.get(0));
        assertEquals(order, ran.get(1));
        assertEquals(0, overlaps.get());
    }

    @Test
    @DisplayName("並び直して待っている間に閉じても、残りを捨てて 1 度だけ閉じる")
    void closingBetweenTurnsClosesOnce() throws Exception {
        SessionLoop page = loop(false);
        AtomicInteger ran = new AtomicInteger(), dropped = new AtomicInteger(), closed = new AtomicInteger();
        for (int i = 0; i < 50; i++) {
            page.post(() -> {
                for (long end = System.nanoTime() + 5_000_000; System.nanoTime() < end; ) Thread.onSpinWait(); // 1 つで区切りを過ぎる
                ran.incrementAndGet();
            }, dropped::incrementAndGet);
        }
        Thread.sleep(30);
        page.close(closed::incrementAndGet);
        assertTrue(SessionLoop.awaitClosed(5_000));
        Thread.sleep(30);
        assertEquals(1, closed.get());
        assertEquals(50, ran.get() + dropped.get());
        assertTrue(dropped.get() > 0);
    }
}
