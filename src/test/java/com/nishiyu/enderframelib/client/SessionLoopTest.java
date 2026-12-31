package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 仕事が {@code Error} を投げても、セッションの論理の列は続く（EF1-2。以前は列が止まり、画面が固まったまま仕事だけが溜まった）。 */
class SessionLoopTest {

    private final List<String> ran = new ArrayList<>();
    private final SessionLoop loop = new SessionLoop(Runnable::run, () -> false);

    @Test
    @DisplayName("post: Error の後に入れた仕事も、同じ片付けの中の次の仕事も動く")
    void postContinuesAfterAnError() {
        assertDoesNotThrow(() -> loop.post(() -> {
            loop.post(() -> ran.add("queued behind"));
            throw new StackOverflowError("test");
        }));
        assertDoesNotThrow(() -> loop.post(() -> {
            throw new OutOfMemoryError("test");
        }));
        loop.post(() -> ran.add("later"));
        assertEquals(List.of("queued behind", "later"), ran);
        assertFalse(loop.onLogicThread());
    }

    @Test
    @DisplayName("answer: 呼び手のスレッドで動くのは頼んだ答えだけで、その間に積まれた仕事は実行器へ返す（EF3-11）")
    void answerRunsNothingElseOnTheAskingThread() {
        ArrayDeque<Runnable> worker = new ArrayDeque<>();
        SessionLoop asked = new SessionLoop(worker::add, () -> false);
        assertEquals("logic", asked.answer(() -> {
            asked.post(() -> ran.add("first"));
            asked.post(() -> ran.add("second"));
            return "logic";
        }, () -> "frame"));
        assertEquals(List.of(), ran, "呼び手のスレッドで動いた");
        assertEquals("frame", asked.answer(() -> "logic", () -> "frame"), "積まれた仕事を追い越さない");
        assertEquals(1, worker.size(), "列は 1 度だけ並ぶ");
        worker.poll().run();
        assertEquals(List.of("first", "second"), ran);
        assertEquals("logic", asked.answer(() -> "logic", () -> "frame"));
        assertEquals(0, worker.size(), "残りが無ければ、並ばない");
    }

    @Test
    @DisplayName("answer: 答えの途中で閉じたら、積まれた仕事は捨て、答えの後で閉じる")
    void closingWhileAnswering() {
        ArrayDeque<Runnable> worker = new ArrayDeque<>();
        SessionLoop asked = new SessionLoop(worker::add, () -> false);
        asked.answer(() -> {
            asked.post(() -> ran.add("task"), () -> ran.add("dropped"));
            asked.close(() -> ran.add("closed"));
            ran.add("answered");
            return null;
        }, () -> null);
        assertEquals(List.of("dropped", "answered", "closed"), ran);
        assertEquals(0, worker.size());
    }

    @Test
    @DisplayName("postToGame: 順番が来たら Minecraft の番を待ち、終えるまで後ろの仕事は動かない（EF2-20）")
    void workForMinecraftTakesItsTurn() {
        ArrayDeque<Runnable> worker = new ArrayDeque<>(), game = new ArrayDeque<>();
        ClientLogicThreads.useGame(game::add);
        try {
            SessionLoop asked = new SessionLoop(worker::add, () -> false);
            asked.post(() -> ran.add("before"));
            asked.postToGame(() -> ran.add("resize " + asked.onLogicThread()));
            asked.postToGame(() -> {
                throw new StackOverflowError("test");
            });
            asked.post(() -> ran.add("after"));
            worker.poll().run();
            assertEquals(List.of("before"), ran);
            assertEquals("frame", asked.answer(() -> "logic", () -> "frame"), "待っている仕事を追い越さない");
            assertEquals(0, worker.size(), "Minecraft を待つ間、ワーカーを塞がない");
            for (int i = 0; i < 2; i++) { // 失敗しても、列は続く
                while (!game.isEmpty()) game.poll().run();
                worker.poll().run();
            }
            assertEquals(List.of("before", "resize true", "after"), ran);
            assertEquals("logic", asked.answer(() -> "logic", () -> "frame"));

            asked.postToGame(() -> ran.add("dropped")); // 空いていても、Minecraft のスレッドの外からなら待つ
            asked.close(() -> ran.add("closed"));
            while (!game.isEmpty()) game.poll().run();
            asked.postToGame(() -> ran.add("too late"));
            assertEquals(List.of("before", "resize true", "after", "closed"), ran);
            assertEquals(0, worker.size() + game.size());
        } finally {
            ClientLogicThreads.useGame(Runnable::run);
        }
    }

    @Test
    @DisplayName("文書のある面の同期の確かめは、論理の列に仕事を入れない（EF3-8）")
    void syncedSurfacesPostNothing() {
        String id = "loop_test:synced";
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        try {
            session.post(() -> session.loadLocalHtml("<p>x", 100, 100));
            int[] waiting = new int[1];
            session.post(() -> { // 列を片付けている途中なので、入れた仕事は待つ
                for (int i = 0; i < 10; i++) ClientScreenInteractionManager.ensureSynced(id);
                waiting[0] = session.pendingLogic();
            });
            assertEquals(0, waiting[0]);
        } finally {
            ClientWebManager.clearSession(id);
        }
    }

    @Test
    @DisplayName("answer: 論理の側が失敗したら確定したフレームから答え、列は続く")
    void answerFallsBackAndContinues() {
        assertEquals("frame", assertDoesNotThrow(() -> loop.<String>answer(() -> {
            throw new StackOverflowError("test");
        }, () -> "frame")));
        assertEquals("frame", loop.<String>answer(() -> {
            throw new IllegalStateException("test");
        }, () -> "frame"));
        assertEquals("logic", loop.answer(() -> "logic", () -> "frame"));
        loop.post(() -> ran.add("later"));
        assertEquals(List.of("later"), ran);
    }
}
