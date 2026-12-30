package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.host.View;
import io.github.bulixengine.host.ViewLifecycleListener;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * MOD のエンジンの終了（M6f-7H-7B）: {@link ClientViews#shutdown} は閉じる相手を錠の中で決め、錠の外で閉じる。
 *
 * <p>ビューを閉じる側は、そのビューの論理の側で動いている仕事が終わるのを待つ。MOD のセッションの仕事はワーカーのスレッドで動き、その中で
 * {@link ClientViews#live} などを呼ぶ（計測器・新しい面）。以前は錠を持ったまま閉じ終えるのを待ったので、論理の側の仕事が錠を待つと
 * 互いに待ち合って止まった。閉じる待ちが割り込まれたら、呼び直したときに続きを閉じる。</p>
 */
class ClientViewsShutdownTest {
    private final List<Thread> started = new ArrayList<>();
    /** 待ち合って止まったスレッドが残った（後片付けの終了も同じ錠で止まるので呼ばない）。 */
    private boolean stuck;

    @AfterEach
    void cleanUp() throws InterruptedException {
        for (Thread t : started) t.join(10_000);
        if (!stuck) ClientViews.shutdown();
    }

    private Thread start(String name, Runnable body) {
        Thread t = new Thread(body, name);
        t.setDaemon(true);
        started.add(t);
        t.start();
        return t;
    }

    /**
     * {@code view} の論理の側の仕事を別のスレッドで始め、その仕事が {@code release} まで止まる。仕事の終わりに {@code then} を呼ぶ。MOD のビューは
     * 呼び手の方式なので、セッションの列（ワーカーのスレッド）が {@code post} した仕事はそのスレッドの上で動く。
     */
    private Thread holdLogic(View view, CountDownLatch inside, CountDownLatch release, Runnable then) {
        return start("session-logic", () -> view.post(w -> {
            inside.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            then.run();
        }));
    }

    @Test
    void logicThatListsTheViewsWhileTheEngineClosesDoesNotDeadlock() throws Exception {
        View view = ClientViews.create(40, 30, 1f, n -> n, b -> { });
        CountDownLatch inside = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicReference<List<View>> listed = new AtomicReference<>();
        Thread logic = holdLogic(view, inside, release, () -> listed.set(ClientViews.live()));
        assertTrue(inside.await(10, TimeUnit.SECONDS), "論理の側の仕事が始まらない");

        Thread closer = start("game-exit", ClientViews::shutdown);
        Thread.sleep(200); // 閉じる側がビューの仕事の終わりを待ち始める
        release.countDown();

        logic.join(5_000);
        closer.join(5_000);
        stuck = logic.isAlive() || closer.isAlive();
        assertFalse(logic.isAlive(), "論理の側の仕事が ClientViews の錠を待ったまま止まった");
        assertFalse(closer.isAlive(), "終了がビューの仕事の終わりを待ったまま止まった");
        assertTrue(view.isClosed());
        assertTrue(listed.get() != null);
    }

    @Test
    void aCloseNotificationCanListTheViews() throws Exception {
        View view = ClientViews.create(40, 30, 1f, n -> n, b -> { });
        AtomicReference<List<View>> seen = new AtomicReference<>();
        view.addLifecycleListener(new ViewLifecycleListener() {
            @Override
            public void onDocumentDetached(io.github.bulixengine.web.Document document) {
                seen.set(ClientViews.live());
            }
        });
        Thread closer = start("game-exit", ClientViews::shutdown);
        closer.join(5_000);
        stuck = closer.isAlive();
        assertFalse(closer.isAlive(), "終了の知らせから一覧を読むと止まった");
        assertTrue(view.isClosed());
        assertTrue(seen.get() != null, "知らせの中で一覧を読めた");
    }

    @Test
    void anInterruptedShutdownFinishesWhenCalledAgain() throws Exception {
        View view = ClientViews.create(40, 30, 1f, n -> n, b -> { });
        CountDownLatch inside = new CountDownLatch(1), release = new CountDownLatch(1);
        Thread logic = holdLogic(view, inside, release, () -> { });
        assertTrue(inside.await(10, TimeUnit.SECONDS));

        AtomicReference<Throwable> first = new AtomicReference<>();
        Thread closer = start("game-exit", () -> {
            try {
                ClientViews.shutdown();
            } catch (Throwable t) {
                first.set(t);
            }
        });
        Thread.sleep(200);
        closer.interrupt(); // 閉じる待ちが割り込まれた
        closer.join(5_000);
        assertFalse(closer.isAlive());
        assertTrue(first.get() instanceof IllegalStateException, "割り込まれた終了は閉じ終えていないことを知らせる: " + first.get());
        assertTrue(view.isClosed(), "閉じ始めたビューは閉じたまま");

        release.countDown();
        logic.join(5_000);
        ClientViews.shutdown(); // 呼び直すと続きを閉じる
        assertEquals(List.of(), ClientViews.live());
        View next = ClientViews.create(40, 30, 1f, n -> n, b -> { });
        assertFalse(next.isClosed(), "閉じた後は新しいエンジンで作る");
    }

    @Test
    void viewsCreatedWhileShuttingDownAreEitherOpenOnANewEngineOrClosed() throws Exception {
        List<View> made = java.util.Collections.synchronizedList(new ArrayList<>());
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int round = 0; round < 20; round++) {
            CountDownLatch go = new CountDownLatch(1);
            Thread creator = start("create-" + round, () -> {
                try {
                    go.await();
                    for (int i = 0; i < 5; i++) made.add(ClientViews.create(20, 20, 1f, n -> n, b -> { }));
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                }
            });
            Thread closer = start("exit-" + round, () -> {
                try {
                    go.await();
                    ClientViews.shutdown();
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                }
            });
            go.countDown();
            creator.join(10_000);
            closer.join(10_000);
            assertFalse(creator.isAlive() || closer.isAlive(), "作成と終了が待ち合った");
        }
        if (failure.get() != null) throw new AssertionError("作成か終了が投げた", failure.get());
        List<View> live = ClientViews.live();
        for (View v : made) {
            assertTrue(v.isClosed() || live.contains(v), "閉じたエンジンの上に開いたまま残ったビュー");
        }
        ClientViews.shutdown();
        for (View v : made) assertTrue(v.isClosed(), "終了は開いている全てのビューを閉じる");
    }
}
