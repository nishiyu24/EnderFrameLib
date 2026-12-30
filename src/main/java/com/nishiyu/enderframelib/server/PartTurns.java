package com.nishiyu.enderframelib.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * 頼まれた画像の切れを、頼んだ人を順に回って、1 tick に決まった数だけ渡す（EF11-5）。大きな画像を頼んだ 1 人が、ほかの人の分も、サーバーの回線も使い切らない。
 *
 * @param <P> 頼んだ人
 */
final class PartTurns<P> {
    /** 1 人が待たせておける数。超えた分は受けない（返事が無ければ、クライアントが頼み直す）。 */
    static final int MOST_WAITING = 32;
    /** 1 tick に渡す数: 1 人（16 KB の切れで 2.5 MB/s）と、全員（10 MB/s）。 */
    static final int EACH = 8, EVERYONE = 32;

    record Part(String name, int from) {}

    private final Map<P, ArrayDeque<Part>> waiting = new HashMap<>();
    private final ArrayDeque<P> turns = new ArrayDeque<>();

    /** 受けたら true。 */
    boolean add(P who, Part part) {
        ArrayDeque<Part> parts = waiting.get(who);
        if (parts == null) {
            waiting.put(who, parts = new ArrayDeque<>());
            turns.add(who);
        }
        return parts.size() < MOST_WAITING && parts.add(part);
    }

    void remove(P who) {
        waiting.remove(who);
        turns.remove(who);
    }

    void clear() {
        waiting.clear();
        turns.clear();
    }

    boolean isEmpty() { return turns.isEmpty(); }

    /** 1 tick の分を渡す。{@code give} は、渡したら true、まだ渡せない（ファイルを読んでいる途中）なら false。false なら、その人の番は次の tick に回す。 */
    void next(BiPredicate<P, Part> give) {
        Map<P, Integer> given = new HashMap<>();
        List<P> later = new ArrayList<>();
        for (int left = EVERYONE; left > 0 && !turns.isEmpty(); ) {
            P who = turns.poll();
            ArrayDeque<Part> parts = waiting.get(who);
            if (parts.isEmpty()) {
                waiting.remove(who);
            } else if (!give.test(who, parts.peek())) {
                later.add(who);
            } else {
                left--;
                parts.poll();
                if (given.merge(who, 1, Integer::sum) < EACH) turns.add(who);
                else later.add(who);
            }
        }
        turns.addAll(later);
    }
}
