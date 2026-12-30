package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.function.IntConsumer;

/** 並んだ物を、決めた時間の中で順に見回る。時間が来たら止まり、次は続きから見る。初めの幾つか（手元の物）は、時間が無くても毎回見る。 */
final class Rounds {
    private int next;

    /**
     * @param always 毎回見る、初めの物の数（下の数と時間に入れない）
     * @param size   並んだ物の数
     * @param most   1 回に見る、残りの物の数の上限
     * @param until  この時刻（{@link System#nanoTime}）を過ぎたら止まる（残りの物を、少なくとも 1 つは見る）
     */
    void go(int always, int size, int most, long until, IntConsumer look) {
        int first = Math.min(always, size);
        for (int i = 0; i < first; i++) look.accept(i);
        for (int n = Math.min(most, size - first); n > 0; n--) {
            if (next < first || next >= size) next = first;
            look.accept(next++);
            if (System.nanoTime() >= until) return;
        }
    }
}
