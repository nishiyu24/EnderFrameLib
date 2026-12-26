package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.function.IntConsumer;

/** 並んだ物を、決めた時間の中で順に見回る。時間が来たら止まり、次は続きから見る。 */
final class Rounds {
    private int next;

    /**
     * @param size  並んだ物の数
     * @param most  1 回に見る数の上限
     * @param until この時刻（{@link System#nanoTime}）を過ぎたら止まる（少なくとも 1 つは見る）
     */
    void go(int size, int most, long until, IntConsumer look) {
        for (int n = Math.min(most, size); n > 0; n--) {
            if (next >= size) next = 0;
            look.accept(next++);
            if (System.nanoTime() >= until) return;
        }
    }
}
