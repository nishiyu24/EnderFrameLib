package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Minecraft のスレッドが、ページの状態を読むたびに、ページのスレッドの仕事を引き受けない（EF2-19）。引き受けると、ページの処理が描画の途中で動くうえ、Minecraft
 * の列で待っている古い値を、新しい値が追い越す。ページのスレッドは本物を使い、引き受けた数を数える（速さには頼らない: 正しければ、いつ走らせても 0）。
 */
class BorrowedThreadTest {
    private static final String ID = "borrowed_thread";
    private static final int TIMES = 3000;

    @Test
    @DisplayName("画面が毎フレーム読むものを読み続けても、ページの仕事はページのスレッドだけで動く")
    void readingAPageNeverRunsItsWork() throws InterruptedException {
        Executor was = ClientLogicThreads.executor();
        ExecutorService page = Executors.newSingleThreadExecutor();
        ClientLogicThreads.use(page);
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(ID);
            EnderScreenDelegate screen = new EnderScreenDelegate(ID);
            Thread minecraft = Thread.currentThread();
            AtomicInteger heard = new AtomicInteger();
            String[] reading = {""};
            Map<String, Integer> borrowed = new ConcurrentHashMap<>();
            CountDownLatch ready = new CountDownLatch(1);
            session.post(() -> session.loadLocalHtml("<style>body{margin:0}</style><input id=name style='width:200px;height:100px'>", 200, 100));
            session.post(() -> {
                session.element("name").focus();
                session.element("name").addEventListener("mouseup", e -> {
                    heard.incrementAndGet();
                    if (Thread.currentThread() == minecraft) borrowed.merge(reading[0], 1, Integer::sum);
                });
            });
            ClientWebManager.beginFrame();
            session.seen(); // 描く側
            session.post(ready::countDown);
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            for (int i = 0; i < TIMES; i++) {
                session.input().release(20 + i % 100, 20, 0); // ページのスレッドに渡る（1 回ずつ届く）
                reading[0] = "editing";
                for (int n = 0; n < 5; n++) screen.editing();
                reading[0] = "drag";
                ClientScreenInteractionManager.handleDrag(ID, 20 + i % 100, 30);
                reading[0] = "frame";
                ClientWebManager.beginFrame();
                session.seen();
                reading[0] = "resize";
                if (i % 10 == 0) session.resize(200 + i / 10 % 2, 100, 1f); // 窓の大きさを変えている間
            }
            CountDownLatch done = new CountDownLatch(1);
            session.post(done::countDown);
            assertTrue(done.await(30, TimeUnit.SECONDS));
            assertEquals(Map.of(), new TreeMap<>(borrowed), heard + " 回のうち、Minecraft のスレッドが引き受けた数");
            assertEquals(TIMES, heard.get());
        } finally {
            ClientWebManager.clearSession(ID);
            ClientLogicThreads.use(was);
            page.shutdown();
        }
    }
}
