package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 続けて打った値が、打った順にサーバーへ届く（EF2-19）。入力は、頁のスレッドが空いていれば Minecraft のスレッドがその場で処理し、塞がっていれば
 * 頁のスレッドが処理する。ここでは、2 つのスレッドの番を手で進める。
 */
class TypedOrderTest {
    private static final String ID = "typed_order";
    private final Thread game = Thread.currentThread();
    /** Minecraft の列と、頁のスレッドの列。 */
    private final Queue<Runnable> gameTasks = new ConcurrentLinkedQueue<>(), logic = new ConcurrentLinkedQueue<>();
    private final List<String> sent = new ArrayList<>();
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
        ClientScreenInteractionManager.setServerSender(packet -> { if (packet instanceof UiActionC2SPacket action) sent.add(action.value()); });
        session = ClientWebManager.getOrCreateSession(ID);
        new EnderScreenDelegate(ID);
        session.loadLocalHtml("<input id=name oninput='server:rename'>", 200, 100);
        session.requestTick(0, null);
        pageThread();
        session.post(() -> session.element("name").focus());
        session.requestTick(16, null); // 欄を選んだ頁が、もう出ている
        pageThread();
        minecraft();
    }

    @AfterEach
    void restore() {
        ClientWebManager.clearSession(ID);
        ClientLogicThreads.use(was);
        ClientLogicThreads.useGame(Runnable::run);
        ClientScreenInteractionManager.setServerSender(null);
    }

    /** 頁のスレッドの番。 */
    private void pageThread() throws InterruptedException {
        Thread worker = new Thread(() -> run(logic));
        worker.start();
        worker.join();
    }

    /** Minecraft が、自分の列を片付ける番。 */
    private void minecraft() { run(gameTasks); }

    private static void run(Queue<Runnable> tasks) { for (Runnable next; (next = tasks.poll()) != null;) next.run(); }

    /** 頁のスレッドが塞がっている間に、1 字目を打つ。 */
    private void typeWhileThePageIsBusy() throws InterruptedException {
        session.post(() -> { });
        session.input().text("a");
        pageThread();
    }

    @Test
    void aLaterValueDoesNotOvertakeOneThatWaitsForMinecraft() throws InterruptedException {
        typeWhileThePageIsBusy();
        assertEquals(List.of(), sent, "Minecraft の列で待っている");
        assertTrue(session.input().text("b"), "欄が使う字は、画面へ渡さない");
        minecraft();
        pageThread();
        minecraft();
        assertEquals(List.of("a", "ab"), sent);
        session.input().text("c");
        assertEquals(List.of("a", "ab", "abc"), sent, "待っているものが無ければ、その場で済む");
        assertTrue(logic.isEmpty());
    }

    /** 答えは、最後に出たフレームではなく、頁のスレッドが処理し終えた所から（違えば、欄に打った E で持ち物の画面が閉じる）。 */
    @Test
    void aFieldFocusedSinceTheLastFrameTakesTheKeyWhileMinecraftIsBehind() throws InterruptedException {
        session.post(() -> session.element("name").blur());
        session.requestTick(32, null);
        pageThread();
        minecraft();
        assertFalse(session.frame().editing());
        session.post(() -> { });
        session.input().press(40, 22, 0); // 欄の中
        session.input().text("a");
        pageThread();
        assertEquals(1, session.fieldValue("name").length(), "押した欄に入った");
        assertFalse(session.frame().editing(), "フレームはまだ前のまま");
        assertTrue(session.input().text("e"));
        assertEquals(List.of(), sent, "追い越していない");
    }

    /** Minecraft は、ワールドを離れるときに自分の列を捨てる。 */
    @Test
    void tasksThatMinecraftDropsAreNotWaitedForForever() throws InterruptedException {
        typeWhileThePageIsBusy();
        gameTasks.clear();
        session.input().text("b");
        pageThread();
        minecraft();
        assertEquals(List.of("ab"), sent);
        session.input().text("c");
        assertEquals(List.of("ab", "abc"), sent, "その場で済む");
        assertTrue(logic.isEmpty());
    }
}
