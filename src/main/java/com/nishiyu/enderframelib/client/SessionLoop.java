package com.nishiyu.enderframelib.client;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 1 つのセッションの論理の側の直列の列（エンジンの計画書 §2.5 の M6f-7C。計画書 §1.18 決定 CE）。ビューは呼び手の方式で、MOD はセッションの仕事を
 * 共有の実行器（{@link ClientLogicThreads#executor()}。ゲームはワーカー、試験は呼び手のスレッド）の上で 1 つずつ順に動かす。セッションが何枚
 * あっても、スレッドの数は実行器が決める。
 *
 * <p>閉じるとき（{@link #close}）、Minecraft のスレッドは動いている仕事を待たない（EF1-14）。まだ始まっていない仕事を捨て、動いている仕事が
 * 終わってから、Minecraft のスレッドの番でビューを閉じる。</p>
 *
 * <p>Minecraft のスレッドでしかできない仕事（描画器を作り直す）も、この列に並べる（{@link #postToGame}。EF2-20）。ビューの列は、触ったスレッドが
 * ほかのスレッドの入れた仕事まで片付けるので、番の外で触ると、ページの処理を Minecraft のスレッドが引き受けてしまう。</p>
 */
final class SessionLoop {
    /** 閉じ始めて、まだビューを閉じていない列。 */
    private static final Set<SessionLoop> CLOSING = ConcurrentHashMap.newKeySet();

    /** 仕事と、動かさずに捨てたときにすること。{@code game} なら、Minecraft のスレッドが動かす。 */
    private record Job(Runnable task, Runnable dropped, boolean game) {}

    private static final Runnable NOTHING = () -> { };

    private final Executor executor;
    /** 実行器に渡す、この列の番（{@link LogicWorkers}）。 */
    private final LogicWorkers.Turn turn;
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    /** 列を片付けている途中のスレッド（片付けていなければ null）。 */
    private Thread running;
    /** 実行器へ片付けを頼んだ（まだ始まっていない・片付けている途中・Minecraft のスレッドを待っている）。 */
    private boolean scheduled;
    /** 順番が来て、Minecraft のスレッドを待っている仕事（無ければ null）。動かすまで、後ろの仕事は待つ。 */
    private Runnable forGame;
    /** 閉じ始めた後の仕事（{@link #close} の {@code closer}）。閉じ始めていなければ null。 */
    private Runnable closer;
    /**
     * 列の仕事が Minecraft に何かを頼むたびに、その後ろに積む目印の番号（{@link #mark}）と、Minecraft に着いた最後の番号。違えば、列の仕事が
     * 頼んだものが、まだ Minecraft の列で待っている。
     */
    private int marked;
    private volatile int arrived;
    /** 閉じ始めた後、動いている仕事も終わった。 */
    private final CountDownLatch stopped = new CountDownLatch(1);

    /** @param front 手前の列か（{@link LogicWorkers}。どのスレッドからも聞く） */
    SessionLoop(Executor executor, BooleanSupplier front) {
        this.executor = executor;
        turn = new LogicWorkers.Turn() {
            @Override public boolean front() { return front.getAsBoolean(); }

            @Override public boolean runFor(long nanos) { return drain(nanos); }

            @Override public void run() { while (drain(Long.MAX_VALUE)); }
        };
    }

    /** {@code task} を入れる（入れた順に動く。閉じ始めた後なら捨てる）。 */
    void post(Runnable task) {
        post(task, NOTHING);
    }

    /** {@code task} を入れる。動かさずに捨てたら、代わりに {@code dropped} を 1 度呼ぶ（閉じる側か、入れた側のスレッド）。 */
    void post(Runnable task, Runnable dropped) {
        boolean start, late;
        synchronized (this) {
            late = closer != null;
            if (!late) queue.add(new Job(task, dropped, false));
            start = !late && !scheduled;
            if (start) scheduled = true;
        }
        if (late) dropped.run();
        if (start) executor.execute(turn);
    }

    /**
     * Minecraft のスレッドが動かす仕事を入れる。順番が来たら、列を止めて Minecraft のスレッドに番を渡し、終えたら続きを実行器へ返す。列が空いて
     * いて、呼び手が Minecraft のスレッドなら、この中で動かす。閉じたら捨てる。
     */
    void postToGame(Runnable task) {
        synchronized (this) {
            if (closer != null) return;
            if (scheduled) {
                queue.add(new Job(task, NOTHING, true));
                return;
            }
            scheduled = true;
            forGame = task;
        }
        ClientLogicThreads.toGame(this::runForGame);
    }

    /**
     * Minecraft のスレッドを待っている仕事があれば動かし、列を続ける（Minecraft のスレッド。頼んだ番と、次のフレームの始めの早い方。Minecraft は、
     * ワールドを離れるときに、頼んだ番を捨てる）。
     */
    void runForGame() {
        Runnable task;
        synchronized (this) {
            task = forGame;
            if (task == null) return;
            forGame = null;
            running = Thread.currentThread();
        }
        runSafely(task);
        if (leave()) executor.execute(turn);
    }

    /** もう入っている仕事を全て終えたら届く（捨てたら取り消し）。ビューの仕事は足さない: 足すと、ビューは次のフレームが要ると見る。 */
    CompletableFuture<Void> caughtUp() {
        CompletableFuture<Void> done = new CompletableFuture<>();
        post(() -> done.complete(null), () -> done.cancel(false));
        return done;
    }

    /**
     * 閉じる（どのスレッドからでもよく、待たない。列の上の仕事の中からでもよい）: まだ始まっていない仕事を捨て、動いている仕事が終わったら
     * （無ければすぐ）、Minecraft のスレッドで {@code closer} を 1 度だけ呼ぶ。2 度目からは何もしない。
     */
    void close(Runnable closer) {
        List<Job> left;
        boolean idle;
        synchronized (this) {
            if (this.closer != null) return;
            this.closer = closer;
            CLOSING.add(this);
            left = List.copyOf(queue);
            queue.clear();
            forGame = null;
            idle = running == null;
        }
        for (Job job : left) runSafely(job.dropped);
        if (idle) stop();
    }

    /** 動いている仕事が終わった。ビューを閉じる番を Minecraft のスレッドに頼む。 */
    private void stop() {
        if (stopped.getCount() == 0) return;
        stopped.countDown();
        ClientLogicThreads.toGame(this::finish);
    }

    /** 閉じ終える（Minecraft のスレッド。頼んだ番と {@link #awaitClosed} の早い方が行う）。 */
    private void finish() {
        if (CLOSING.remove(this)) runSafely(closer);
    }

    /**
     * 閉じ始めた全ての列を、合わせて {@code millis} ミリ秒まで待って閉じ終える（Minecraft のスレッド。ワールドを離れるとき・ゲームを終えるとき）。
     * 間に合わなかった列は、仕事が終わったときに閉じる。全て閉じ終えたら true。
     */
    static boolean awaitClosed(long millis) {
        long until = System.nanoTime() + millis * 1_000_000;
        ClientLogicThreads.waitForLogic(() -> {
            for (SessionLoop loop : CLOSING) {
                try {
                    if (loop.stopped.await(Math.max(0, until - System.nanoTime()), TimeUnit.NANOSECONDS)) loop.finish();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
        return CLOSING.isEmpty();
    }

    /** まだ始まっていない仕事の数。 */
    synchronized int pending() {
        return queue.size();
    }

    /** 列を片付ける。{@code nanos} を過ぎたら、次の仕事の前でやめる。まだ残っていれば true（呼び手が続きを動かす）。 */
    private boolean drain(long nanos) {
        long from = System.nanoTime();
        synchronized (this) {
            running = Thread.currentThread();
        }
        while (true) {
            Job next;
            synchronized (this) {
                next = System.nanoTime() - from >= nanos ? null : queue.poll();
                if (next != null && next.game) {
                    forGame = next.task;
                    running = null;
                }
            }
            if (next == null) return leave();
            if (next.game) {
                ClientLogicThreads.toGame(this::runForGame);
                return false; // 続きは、Minecraft のスレッドが終えてから
            }
            long asked = ClientLogicThreads.askedOfGame();
            runSafely(next.task);
            // 前の目印が着いていなければ、積み直す（Minecraft は、ワールドを離れるときに列を捨てる）
            if (ClientLogicThreads.askedOfGame() != asked || arrived != marked) runSafely(this::mark);
        }
    }

    /** ここまでの仕事が Minecraft に頼んだものの後ろに、目印を積む（列を片付けているスレッド）。 */
    private void mark() {
        int mark = ++marked;
        ClientLogicThreads.toGame(() -> arrived = mark);
    }

    /**
     * 今のスレッドが列を離れる。まだ仕事が残っていれば true（呼び手が続きの番を決める）。離れたことと、残りが無いことは、1 つの錠の中で決める:
     * 分けると、間に始まった次の番の {@link #running} を消してしまう。
     */
    private boolean leave() {
        boolean ended, more;
        synchronized (this) {
            running = null;
            ended = closer != null;
            more = !queue.isEmpty();
            scheduled = more;
        }
        if (ended) stop();
        return more;
    }

    /** 仕事を動かす。{@code Error} でも列は続ける（抜けると scheduled が立ったままになり、画面が固まって仕事だけが溜まる。EF1-2）。 */
    private static void runSafely(Runnable task) {
        try {
            task.run();
        } catch (Throwable t) {
            report(t);
        }
    }

    /** 失敗を記録する（メモリ不足では記録そのものも失敗しうる。それでも列は止めない）。 */
    private static void report(Throwable t) {
        try {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.error("[EnderFrameLib] session logic task failed", t);
        } catch (Throwable ignored) {
            // 記録できない
        }
    }

    /** 今のスレッドがこの列を片付けている途中か。 */
    synchronized boolean onLogicThread() {
        return running == Thread.currentThread();
    }

    /**
     * 論理の側の答え。列の上からか、列が空いていれば、今のスレッドで {@code logic} だけを動かす。その間に積まれた仕事は実行器へ返す（呼び手は
     * 描画のスレッドなので、頼まれていない仕事はしない。EF3-11）。塞がっていれば {@code fromFrame}（確定したフレームからの答え。待たない）。
     * {@code logic} が失敗したら、記録して {@code fromFrame} で答える。閉じ始めた後は、いつも {@code fromFrame}。
     */
    <T> T answer(Supplier<T> logic, Supplier<T> fromFrame) { return answer(logic, fromFrame, false); }

    /**
     * {@link #answer} と同じで、{@code logic} が Minecraft に何かを頼むとき（入力。値を送る・受け皿を呼ぶ）。Minecraft のスレッドの上で頼むと、
     * すぐ動く。前の仕事が頼んだものがまだ Minecraft の列で待っていれば、追い越さないように {@code fromFrame} で答える（EF2-19。以前は、続けて
     * 打った字の、古い値が後から届いた）。
     */
    <T> T act(Supplier<T> logic, Supplier<T> fromFrame) { return answer(logic, fromFrame, true); }

    private <T> T answer(Supplier<T> logic, Supplier<T> fromFrame, boolean acts) {
        if (onLogicThread()) return logic.get();
        synchronized (this) {
            if (!scheduled && closer == null && !(acts && arrived != marked)) {
                scheduled = true;
                running = Thread.currentThread();
            }
        }
        if (!onLogicThread()) return fromFrame.get();
        Object[] out = new Object[1];
        boolean[] answered = new boolean[1];
        runSafely(() -> {
            out[0] = logic.get();
            answered[0] = true;
        });
        if (leave()) executor.execute(turn);
        if (!answered[0]) return fromFrame.get();
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }
}
