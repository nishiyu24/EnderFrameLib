package com.nishiyu.enderframelib.client;


import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * MOD のセッションの論理のスレッドを動かす実行器（M3f-9b。計画書 §1.18 決定 CE）。セッションごとに直列の仕事の列（{@link SessionLoop}）を
 * 持ち、その仕事をここで渡す実行器で動かす（セッションが何枚あっても、スレッドの数は実行器が決める）。既定は呼び手のスレッド（テスト・
 * ゲームの外。経路は同じで、仕事がどのスレッドで動くかだけが違う）。セッションを作るときに読む。
 */
public final class ClientLogicThreads {
    /** 呼び手のスレッドでそのまま動かす実行器。 */
    static final Executor CALLER = Runnable::run;
    private static volatile Executor executor = CALLER;
    /**
     * 論理の側から Minecraft に触る仕事（パケット・音・画面・クリップボード・利用者の受け皿）を動かす実行器。既定は呼び手のスレッド
     * （論理のスレッドが呼び手のスレッドで回る間は、そのまま Minecraft のスレッド）。ワーカーで回すホストは Minecraft のスレッドへ渡す実行器を渡す。
     */
    private static volatile Executor game = CALLER;

    private ClientLogicThreads() {}

    /** これから作るセッションの論理のスレッドを動かす実行器。 */
    public static Executor executor() {
        return executor;
    }

    /** これから作るセッションの論理のスレッドを動かす実行器を替える（ホストの起動のとき）。 */
    public static void use(Executor e) {
        executor = Objects.requireNonNull(e, "executor");
    }

    /**
     * ゲームの既定の実行器: 名前 {@code enderframe-logic-N} のデーモンのワーカー {@code threads} 本を全てのセッションで分ける（セッションの仕事は
     * セッションごとに 1 つずつ順に動く）。
     */
    public static Executor workers(int threads) {
        java.util.concurrent.atomic.AtomicInteger made = new java.util.concurrent.atomic.AtomicInteger();
        return java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "enderframe-logic-" + made.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /** 論理の側から Minecraft に触る仕事を Minecraft のスレッドで動かす（決定 CE ④。論理のスレッドは Minecraft の状態を触らない）。 */
    public static void toGame(Runnable task) {
        game.execute(task);
    }

    /** Minecraft のスレッドが答えないときに待つ上限（読み込みの画面などで止まっているとき）。 */
    private static final long FROM_GAME_WAIT_MS = 1_000L;

    /**
     * Minecraft の状態を 1 つ読んで返す（論理の側が値を要るとき。Minecraft のスレッドで {@code read} を呼び、答えを待つ）。ビューを描く間の
     * Minecraft のスレッドは、論理の側を待っていることがあり（画像の知らせ）、そのときは上限まで互いに待ち合う（EF3-14）。使うのは利用者の
     * 操作（貼り付け）とビューを作るときだけにし、組むたびに要る値は先に写しておく（{@code McGlyphAdvances}）。答えが無い・投げたときは
     * {@code fallback}。
     */
    public static <T> T fromGame(java.util.function.Supplier<T> read, T fallback) {
        java.util.concurrent.CompletableFuture<T> done = new java.util.concurrent.CompletableFuture<>();
        toGame(() -> {
            try {
                done.complete(read.get());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return await(done, FROM_GAME_WAIT_MS * 1_000_000, fallback);
    }

    /** Minecraft のスレッドの答えを {@code nanos} まで待つ（0 以下なら、届いている分だけを見る）。 */
    static <T> T await(java.util.concurrent.CompletableFuture<T> answer, long nanos, T fallback) {
        if (nanos <= 0 && !answer.isDone()) return fallback;
        try {
            T value = answer.get(Math.max(0, nanos), java.util.concurrent.TimeUnit.NANOSECONDS);
            return value != null ? value : fallback;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (Exception e) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("Reading Minecraft state from the logic thread failed: {}", e.toString());
            return fallback;
        }
    }

    /** 論理の側から Minecraft に触る仕事を動かす実行器を替える（ホストの起動のとき）。 */
    public static void useGame(Executor e) {
        game = Objects.requireNonNull(e, "game");
    }
}
