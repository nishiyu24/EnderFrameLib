package com.nishiyu.enderframelib.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * 描画の側が文書について聞いた、問いごとの答え（EF3-11）。聞かれている間は、論理の側がフレームを確定するたびに答え直しておくので、描画の側は
 * 覚えた答えを読むだけで済む。以前は、ページが動くたびに、描画のスレッドで文書を調べていた。
 */
final class LastAnswers {
    private static final int MOST = 256;
    /** 聞かれないまま、これだけのフレームを確定したら、答え直すのをやめる。 */
    private static final int KEEP = 8;

    private static final class Kept {
        final Supplier<?> question;
        @Nullable Object value;
        /** {@link #value} は、最後に確定したフレームのものか。 */
        boolean current = true;
        int unasked;

        Kept(Supplier<?> question) { this.question = question; }
    }

    /** 最後に聞かれたのが古い順。 */
    private final Map<Object, Kept> kept = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, Kept> eldest) {
            return size() > MOST;
        }
    };

    /** {@code key} の問いを聞く。覚えた答えが、最後に確定したフレームのものなら true。 */
    synchronized boolean ask(Object key) {
        Kept k = kept.get(key);
        if (k == null) return false;
        k.unasked = 0;
        return k.current;
    }

    /** 覚えた答え（今のフレームのものとは限らない。まだ無ければ null）。 */
    synchronized @Nullable Object last(Object key) {
        Kept k = kept.get(key);
        return k == null ? null : k.value;
    }

    /** 問いに答えて覚える（論理の側）。 */
    void answer(Object key, Supplier<?> question) {
        Kept k = new Kept(question);
        k.value = question.get();
        synchronized (this) {
            kept.put(key, k);
        }
    }

    /** フレームを確定した: 聞かれている問いに答え直す（論理の側）。 */
    void refresh() {
        List<Kept> asked;
        synchronized (this) {
            if (kept.isEmpty()) return;
            asked = new ArrayList<>(kept.size());
            for (Kept k : kept.values()) {
                if (k.unasked++ < KEEP) asked.add(k);
                else k.current = false;
            }
        }
        for (Kept k : asked) {
            Object value = null;
            boolean answered = false;
            try {
                value = k.question.get();
                answered = true;
            } catch (RuntimeException e) {
                // 次に聞かれたときに、聞いた側で答えて記録する
            }
            synchronized (this) {
                k.current = answered;
                if (answered) k.value = value;
            }
        }
    }

    /** 文書を外した。 */
    synchronized void clear() { kept.clear(); }
}
