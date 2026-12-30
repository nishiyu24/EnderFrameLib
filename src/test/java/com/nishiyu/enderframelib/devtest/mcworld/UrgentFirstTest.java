package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class UrgentFirstTest {
    /** 遠くの地形の仕事が並んでいても、手元の変化が次に始まる（EF9-11）。 */
    @Test
    void urgentWorkStartsBeforeEverythingThatWaits() throws InterruptedException {
        try (UrgentFirst line = new UrgentFirst(1, r -> new Thread(r, "urgent-first-test"))) {
            CountDownLatch began = new CountDownLatch(1), go = new CountDownLatch(1), end = new CountDownLatch(1);
            List<String> order = new ArrayList<>(); // スレッドは 1 つだけ。読むのは end の後
            line.execute(() -> {
                began.countDown();
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, false);
            assertTrue(began.await(10, TimeUnit.SECONDS));
            for (int i = 0; i < 20; i++) {
                String name = "遠く " + i;
                line.execute(() -> order.add(name), false);
            }
            line.execute(() -> order.add("手元 0"), true);
            line.execute(() -> order.add("手元 1"), true);
            go.countDown();
            line.execute(end::countDown, false);
            assertTrue(end.await(10, TimeUnit.SECONDS));
            assertEquals(List.of("手元 0", "手元 1", "遠く 0", "遠く 1"), order.subList(0, 4));
            assertEquals("遠く 19", order.get(21));
        }
    }

    @Test
    void nothingIsAcceptedAfterClosing() {
        UrgentFirst line = new UrgentFirst(1, Thread::new);
        line.close();
        assertThrows(RejectedExecutionException.class, () -> line.execute(() -> { }, true));
    }
}
