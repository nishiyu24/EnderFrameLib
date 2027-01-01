package com.nishiyu.enderframelib;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * ほかの MOD が渡した条件や、上書きしたメソッドの失敗を受け止める。サーバーの tick とクライアントの描画の中で呼ぶものは、例外をそのまま抜けさせると、
 * ゲームが落ちる（EF1-17・EF1-18）。受け止めるのは {@link RuntimeException} と、別の版のために組んだ MOD の {@link LinkageError}。
 *
 * <p>呼ぶ回数は、フレームや tick の数と、画面のブロックやエンティティの数だけあるので、記録は「失敗した型と所」ごとに、ゲームの間に 1 度だけにする。1 つの
 * ページの失敗は、{@link com.nishiyu.enderframelib.resource.PageProblems} に載せて、DevTools にも出す。</p>
 */
public final class ModCode {
    /** もう記録した所と型の名前。数が MOD の型の数で決まるように、場所やプレイヤーは入れない。 */
    private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();

    private ModCode() {}

    /** 条件 {@code condition} が真か。例外を投げた条件は、真でないとする。{@code what} と {@code outcome} は {@link #failed} と同じ。 */
    public static <T> boolean holds(Predicate<? super T> condition, T value, String what, String outcome) {
        try {
            return condition.test(value);
        } catch (RuntimeException | LinkageError e) {
            failed(condition, what, outcome, e);
            return false;
        }
    }

    /**
     * ほかの MOD の {@code code} が失敗した。型の名前から、どの MOD のものかが分かる。
     *
     * @param what    失敗した所（ログの英文の主語。数の増え続ける名前を入れない）
     * @param outcome 代わりにどうしたか（ログの英文）
     */
    public static void failed(Object code, String what, String outcome, Throwable error) {
        String name = code.getClass().getName();
        if (TOLD.add(what + ' ' + name)) EnderFrameLib.LOGGER.error("[EnderFrameLib] {} of {} failed; {} (logged once)", what, name, outcome, error);
    }
}
