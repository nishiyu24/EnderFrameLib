package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import org.jetbrains.annotations.Nullable;

/**
 * プレイヤーがページごとに決めた拡大率（%。EF14-4）。ページのファイルか、画面の型の名前で覚え、ゲームを終えても残す。設定の {@code uiZoomPercent}（全部のページ）に
 * 掛ける。初めの 100 は書かない。設定の {@code pageZoom} で切れる。
 */
public final class PageZoom {
    /** 元の大きさ。 */
    public static final int NONE = 100;
    /** 1 目盛りずつ移る値（ブラウザと同じ並び）。 */
    private static final int[] STEPS = {50, 67, 75, 80, 90, NONE, 110, 125, 150, 175, 200, 250, 300};
    /** 一番大きい値。 */
    public static final int MOST = STEPS[STEPS.length - 1];

    private PageZoom() {}

    /** 置き場は、ページが残す値と同じ（{@link PageStorage}）。ゲームの外（試験）では無いことがある。 */
    private static @Nullable KeptValues kept() {
        PageScripting game = PageScripting.current();
        return game != null ? game.storage.own("zoom") : null;
    }

    /** プレイヤーが使うことにしているか。 */
    static boolean on() { return EnderFrameBuiltInConfig.CURRENT.pageZoom; }

    /** ページ {@code page} の拡大率。覚えていない・読めないなら {@code otherwise}。設定で切ってあれば元の大きさ（覚えたものは消さない）。 */
    public static int of(@Nullable String page, int otherwise) {
        if (!on()) return NONE;
        KeptValues kept = page != null ? kept() : null;
        String text = kept != null ? kept.get(page) : null;
        if (text != null) for (int step : STEPS) if (text.equals(Integer.toString(step))) return step;
        return otherwise;
    }

    /**
     * ページ {@code page} の拡大率を覚える。
     *
     * @return 覚える所が無い・いっぱいなら false
     */
    public static boolean keep(@Nullable String page, int percent) {
        KeptValues kept = page != null ? kept() : null;
        if (kept == null) return false;
        if (percent != NONE) return kept.set(page, Integer.toString(percent));
        kept.remove(page);
        return true;
    }

    /** {@code now} から {@code by} 目盛り（正なら大きく）動かした値。{@code most} を超えない。 */
    public static int moved(int now, int by, int most) {
        int at = 0;
        while (at < STEPS.length - 1 && STEPS[at] < now) at++;
        at = Math.clamp(at + by, 0, STEPS.length - 1);
        return Math.min(STEPS[at], most);
    }
}
