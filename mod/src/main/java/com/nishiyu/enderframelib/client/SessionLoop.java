package com.nishiyu.enderframelib.client;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * 1 つのセッションの論理の側の直列の列（PUBLIC_API_DESIGN の M6f-7C。計画書 §1.18 決定 CE）。ビューは呼び手の方式で、MOD はセッションの仕事を
 * 共有の実行器（{@link ClientLogicThreads#executor()}。ゲームはワーカー、試験は呼び手のスレッド）の上で 1 つずつ順に動かす。セッションが何枚
 * あっても、スレッドの数は実行器が決める。
 */
final class SessionLoop {
    private final Executor executor;
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    /** 列を片付けている途中のスレッド（片付けていなければ null）。 */
    private Thread running;
    /** 実行器へ片付けを頼んだ（まだ始まっていない・片付けている途中）。 */
    private boolean scheduled;

    SessionLoop(Executor executor) {
        this.executor = executor;
    }

    /** {@code task} を入れる（入れた順に動く）。 */
    void post(Runnable task) {
        boolean start;
        synchronized (this) {
            queue.add(task);
            start = !scheduled;
            scheduled = true;
        }
        if (start) executor.execute(this::drain);
    }

    private void drain() {
        synchronized (this) {
            running = Thread.currentThread();
        }
        try {
            while (true) {
                Runnable next;
                synchronized (this) {
                    next = queue.poll();
                    if (next == null) {
                        scheduled = false;
                        return;
                    }
                }
                try {
                    next.run();
                } catch (RuntimeException e) {
                    com.nishiyu.enderframelib.EnderFrameLib.LOGGER.error("[EnderFrameLib] session logic task failed", e);
                }
            }
        } finally {
            synchronized (this) {
                running = null;
            }
        }
    }

    /** 今のスレッドがこの列を片付けている途中か。 */
    synchronized boolean onLogicThread() {
        return running == Thread.currentThread();
    }

    /**
     * 論理の側の答え: 列の上からならその場で、列が空いていれば呼び手のスレッドで列を片付けてから答え、塞がっていれば {@code fromFrame}
     * （確定したフレームからの答え。待たない）。
     */
    <T> T answer(Supplier<T> logic, Supplier<T> fromFrame) {
        if (onLogicThread()) return logic.get();
        synchronized (this) {
            if (scheduled) return fromFrame.get();
            scheduled = true;
        }
        Object[] out = new Object[1];
        synchronized (this) {
            queue.addFirst(() -> out[0] = logic.get());
        }
        drain();
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }
}
