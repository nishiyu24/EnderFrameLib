package com.nishiyu.enderframelib.client.media;

/**
 * サーバーの画像を、一度に何切れまで頼むか（EF11-5）。回線が受けられるより多く頼むと、溜まった分だけ、ほかのパケット（歩く・壊す・ページの値）も遅れる。返事が、
 * 最も早かったときより {@link #SLOW_MS} 以上遅れたら半分に減らし、今の量の返事が全て遅れずに来たら 1 つ増やす。
 */
final class DownloadPace {
    static final int MOST = 16;
    static final long SLOW_MS = 100;

    private long best = Long.MAX_VALUE;
    private int window = 1;
    /** 今の量にしてから、遅れずに来た返事の数。 */
    private int inTime;

    int window() { return window; }

    void answered(long tookMs) {
        best = Math.min(best, Math.max(0, tookMs));
        if (tookMs - best > SLOW_MS) use(window / 2);
        else if (++inTime >= window) use(window + 1);
    }

    /** 返事が無かった。 */
    void lost() { use(1); }

    private void use(int parts) {
        window = Math.clamp(parts, 1, MOST);
        inTime = 0;
    }
}
