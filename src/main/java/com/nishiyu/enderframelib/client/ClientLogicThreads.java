package com.nishiyu.enderframelib.client;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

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
    private static volatile Game game = new Game(CALLER);

    /** @param asked これまでに頼んだ仕事の数 */
    private record Game(Executor thread, AtomicLong asked) {
        Game(Executor thread) { this(thread, new AtomicLong()); }
    }

    private ClientLogicThreads() {}

    /** これから作るセッションの論理のスレッドを動かす実行器。 */
    public static Executor executor() {
        return executor;
    }

    /** これから作るセッションの論理のスレッドを動かす実行器を替える（ホストの起動のとき）。 */
    public static void use(Executor e) {
        executor = Objects.requireNonNull(e, "executor");
    }

    /** ゲームの既定の実行器: ワールドの面のページを同時に {@code threads} 個まで動かし、手前のページのためにもう 1 本を空けておく（{@link LogicWorkers}）。 */
    public static Executor workers(int threads) {
        return new LogicWorkers(threads);
    }

    /** 論理の側から Minecraft に触る仕事を Minecraft のスレッドで動かす（決定 CE ④。論理のスレッドは Minecraft の状態を触らない）。 */
    public static void toGame(Runnable task) {
        Game to = game;
        to.asked.incrementAndGet();
        to.thread.execute(task);
    }

    /** これまでに {@link #toGame} で頼んだ仕事の数（どのセッションのものも数える）。 */
    static long askedOfGame() { return game.asked.get(); }

    /** Minecraft のスレッドが答えないときに待つ上限（読み込みの画面などで止まっているとき）。 */
    static final long FROM_GAME_WAIT_MS = 1_000L;
    /** Minecraft のスレッドが論理の側を待ち始めたら完了する（待っている間は答えられない。{@link #waitForLogic}）。 */
    private static volatile CompletableFuture<Void> away = new CompletableFuture<>();

    /**
     * Minecraft の状態を 1 つ読んで返す（論理の側が値を要るとき。Minecraft のスレッドで {@code read} を呼び、答えを待つ）。ビューを描く間の
     * Minecraft のスレッドは、論理の側を待っていることがあり（画像の知らせ）、そのときは上限まで互いに待ち合う（EF3-14）。使うのは利用者の
     * 操作（貼り付け）とビューを作るときだけにし、組むたびに要る値は先にコピーしておく（{@code McGlyphAdvances}）。答えが無い・投げたときは
     * {@code fallback}。
     */
    public static <T> T fromGame(Supplier<T> read, T fallback) {
        return fromGame(read, fallback, FROM_GAME_WAIT_MS, value -> { });
    }

    /**
     * {@link #fromGame(Supplier, Object)} と同じで、待つ上限を {@code waitMs} にし、待つのをやめた後で出来た値は {@code unused} へ渡す
     * （Minecraft のスレッド。閉じる物を作るとき）。待つのをやめた時にまだ始まっていなければ、{@code read} は呼ばない。
     */
    static <T> T fromGame(Supplier<T> read, T fallback, long waitMs, Consumer<T> unused) {
        CompletableFuture<T> answer = new CompletableFuture<>();
        toGame(() -> {
            if (answer.isDone()) return;
            T value = null;
            try {
                value = read.get();
            } catch (Throwable t) {
                answer.completeExceptionally(t);
            }
            if (!answer.complete(value) && value != null) unused.accept(value);
        });
        T value = await(answer, waitMs * 1_000_000, fallback);
        if (answer.complete(null) || answer.isCompletedExceptionally()) return value; // 待つのをやめた・投げた
        T made = answer.join(); // 届いた（待つのをやめる間際に届いた分も）
        return made != null ? made : fallback;
    }

    /**
     * Minecraft のスレッドの答えを {@code nanos} まで待つ（0 以下なら、届いている分だけを見る）。Minecraft のスレッドが論理の側を待っている間
     * （{@link #waitForLogic}）は、待たずに {@code fallback}。
     */
    static <T> T await(CompletableFuture<T> answer, long nanos, T fallback) {
        CompletableFuture<Void> gone = away;
        if (!answer.isDone() && (nanos <= 0 || gone.isDone())) return fallback;
        try {
            CompletableFuture.anyOf(answer, gone).get(Math.max(0, nanos), TimeUnit.NANOSECONDS);
            T value = answer.getNow(null);
            return value != null ? value : fallback;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        } catch (Exception e) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("Reading Minecraft state from the logic thread failed: {}", e.toString());
            return fallback;
        }
    }

    /**
     * Minecraft のスレッドが論理の側を待つ仕事 {@code wait} を動かす（ワールドを離れるとき・ゲームを終えるときだけ）。その間は答えられないので、
     * 論理の側は {@link #fromGame} を待たずに代わりの値で続ける（待っている途中のものも起こす。互いに待ち合わない。EF1-14）。
     */
    static void waitForLogic(Runnable wait) {
        away.complete(null);
        try {
            wait.run();
        } finally {
            away = new CompletableFuture<>();
        }
    }

    /** 論理の側から Minecraft に触る仕事を動かす実行器を替える（ホストの起動のとき）。 */
    public static void useGame(Executor e) {
        game = new Game(Objects.requireNonNull(e, "game"));
    }
}
