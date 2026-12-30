package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/** 裏のスレッドから Minecraft のスレッドに頼み、答えを待つ。Minecraft のスレッドからは呼ばない（自分を待って止まる）。 */
public final class OnGame {
    /** 答えを待つ上限（秒）。読み込みの画面などで、ゲームが長く止まることがある。 */
    private static final int MOST_SECONDS = 30;

    private OnGame() {}

    /** {@code task} を Minecraft のスレッドで動かした答え。{@code task} の例外は、そのまま投げる。 */
    public static <T> T call(Supplier<T> task) {
        CompletableFuture<T> answer = new CompletableFuture<>();
        ClientLogicThreads.toGame(() -> {
            try {
                answer.complete(task.get());
            } catch (Throwable t) {
                answer.completeExceptionally(t);
            }
        });
        return await(answer);
    }

    public static void run(Runnable task) {
        call(() -> {
            task.run();
            return null;
        });
    }

    /** {@code answer} が届くのを待つ。失敗は、元の例外で投げる。 */
    public static <T> T await(Future<T> answer) {
        try {
            return answer.get(MOST_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new CompletionException(e.getCause());
        } catch (TimeoutException e) {
            throw new IllegalStateException("no answer from the game for " + MOST_SECONDS + " seconds");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted");
        }
    }
}
