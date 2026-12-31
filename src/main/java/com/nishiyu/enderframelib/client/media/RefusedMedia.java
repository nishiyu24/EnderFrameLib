package com.nishiyu.enderframelib.client.media;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** 1 つのページで、設定か yt-dlp のせいで出なかった画像・動画の理由（EF5-3）。どのスレッドからでもよい。 */
public final class RefusedMedia {
    /** 理由を調べる数の上限。何枚の画像を使うかは、サーバーのページが決める。 */
    private static final int MAX_ASKED = 256;

    /** 調べた {@code src}。描くたびに同じ画像を聞かれる。 */
    private final Set<String> asked = new HashSet<>();
    private final Set<Refusal> found = new LinkedHashSet<>();

    /** {@code src} が出なかった。 */
    synchronized void missing(@Nullable String src, Function<String, @Nullable Refusal> why) {
        if (src == null || asked.size() >= MAX_ASKED || !asked.add(src)) return;
        Refusal refusal = why.apply(src);
        if (refusal != null) found.add(refusal);
    }

    /** 見つかった順（コピー）。 */
    public synchronized List<Refusal> found() { return List.copyOf(found); }

    /** 文書が替わったか、許可が変わった。 */
    synchronized void clear() {
        asked.clear();
        found.clear();
    }
}
