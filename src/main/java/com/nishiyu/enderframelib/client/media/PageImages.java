package com.nishiyu.enderframelib.client.media;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのページが今使っている外部の画像の合計を、上限で止める（EF4-5）。使い終えた画像をエンジンは知らせないので、溢れたときに、使い終えた画像が
 * あるかもしれなければ数え直す: エンジンに全ての画像を引き直させ、しばらく引かれなかったものを外す。数え直す間、使っている画像はそのまま使わせ、
 * 入り切らない画像は待たせる。どのスレッドからでもよい。
 */
final class PageImages {
    enum Answer { USE, /** 数え直しを始める。済むまで待たせる。 */ RECOUNT, /** 数え直しが済むまで待たせる。 */ WAIT, REFUSE }

    private final long limit;
    private final Map<String, Long> used = new HashMap<>();
    /** 使わせていない画像の大きさ。覚えておかないと、大きさを知るために何度も取り寄せる。 */
    private final Map<String, Long> kept = new HashMap<>();
    private final Set<String> refused = new HashSet<>();
    /** 数え直す間に引かれた画像（数え直していなければ null）。 */
    private @Nullable Set<String> seen;
    private long total;
    private boolean swapped;

    PageImages(long limit) { this.limit = limit; }

    /** 大きさ {@code bytes} の画像 {@code src} を使ってよいか。 */
    synchronized Answer ask(String src, long bytes) {
        if (seen != null) seen.add(src);
        Long before = used.get(src);
        long next = total + bytes - (before == null ? 0 : before);
        if (before != null || next <= limit) {
            used.put(src, bytes);
            total = next;
            kept.remove(src);
            refused.remove(src);
            return Answer.USE;
        }
        kept.put(src, bytes);
        if (seen != null) return Answer.WAIT;
        if (swapped) {
            swapped = false;
            seen = new HashSet<>(Set.of(src));
            return Answer.RECOUNT;
        }
        refused.add(src);
        return Answer.REFUSE;
    }

    /** 前に使わせなかった画像の大きさ（無ければ null）。 */
    synchronized @Nullable Long kept(String src) { return kept.get(src); }

    /** 使い終えた画像があるかもしれない。 */
    synchronized void swapped() { swapped = true; }

    /** 数え直しが済んだ。この後すぐ、エンジンに全ての画像を引き直させる。 */
    synchronized void recounted() {
        if (seen == null) return;
        used.keySet().retainAll(seen);
        kept.keySet().retainAll(seen);
        refused.retainAll(seen);
        total = used.values().stream().mapToLong(Long::longValue).sum();
        seen = null;
    }

    /** 文書が替わった。 */
    synchronized void clear() {
        used.clear();
        kept.clear();
        refused.clear();
        seen = null;
        total = 0;
        swapped = false;
    }

    /** 使わせないと決めたか。数え直す間も変えない（待っていると答えると、エンジンは同じ {@code <img>} に {@code error} をもう 1 度送る）。 */
    synchronized boolean refused(String src) { return refused.contains(src); }

    /** 数え直しを待っているか。 */
    synchronized boolean waits(String src) { return kept.containsKey(src) && !refused.contains(src); }

    /** 上限を超えて、使わせなかった画像があるか。 */
    synchronized boolean full() { return !refused.isEmpty(); }

    synchronized long total() { return total; }
}
