package com.nishiyu.enderframelib.client.renderer.surface;

/**
 * ワールドの中の面（ブロック・ホログラム・手に持った面）を、テクスチャに何倍の細かさで描くかを決める。
 *
 * <p>以前は 2 倍に固定していた。3×2 ブロックの画面（1152×768 のページ）なら 2304×1536 を描くことになり、
 * 動くページでは毎フレームそれを描き直して重かった（実測で GPU 約 13 ms/フレーム）。実際に画面に映る画素数は
 * 距離で大きく変わるので、映る細かさに足りる段階（{@link #LEVELS}）を選ぶ。</p>
 *
 * <p>段階を変えると描画器（共有コンテキストとテクスチャ）を別に用意するので、行き来しないよう余裕を持たせる:
 * 細かくするのは短い時間続いたら（近づいた文字がぼやけたままにならない）、粗くするのは十分小さい状態が長く続いたら。</p>
 */
public final class SurfaceDensity {

    /** 選べる倍率（小さい順）。少ないほど描画器を作る回数が減る。 */
    static final float[] LEVELS = {0.5f, 1f, 2f};
    /** 必要な細かさがこの割合までなら、下の段階で足りるとみなす（わずかな不足は見分けられない）。 */
    static final float TOLERANCE = 0.9f;
    /** 粗くするのは、必要な細かさが下の段階のこの割合を下回ったときだけ。 */
    static final float DOWN_MARGIN = 0.75f;
    static final long UP_DELAY_MS = 150;
    static final long DOWN_DELAY_MS = 1500;

    private float level;
    private float pending;
    private double pendingSince;

    /** @param initial 最初の倍率（{@link #levelFor} で選んだもの） */
    public SurfaceDensity(float initial) {
        this.level = initial;
        this.pending = initial;
    }

    public float level() {
        return level;
    }

    /**
     * 必要な細かさ（面の 1 px が画面の何画素か）を足りる最小の段階に丸める。上限を超えれば最大の段階。
     */
    public static float levelFor(float needed) {
        for (float l : LEVELS) {
            if (l >= needed * TOLERANCE) return l;
        }
        return LEVELS[LEVELS.length - 1];
    }

    /**
     * 今のフレームで必要な細かさを受け取り、使う倍率を返す。
     *
     * @param needed 面の 1 px が画面の何画素か
     * @param nowMs  今の時刻（ミリ秒）
     */
    public float update(float needed, double nowMs) {
        float target = levelFor(needed);
        if (target < level) {
            // 粗くするのは、余裕を見込んでも（必要量を DOWN_MARGIN で割っても）下の段階で足りるときだけ。
            // 境目の近くで行き来しない（例: 1 倍 → 0.5 倍は約 0.42 未満、0.5 倍 → 1 倍は約 0.56 超）
            target = Math.min(level, levelFor(needed / DOWN_MARGIN));
        }
        if (target == level) {
            pending = level;
            return level;
        }
        if (target != pending) {
            pending = target;
            pendingSince = nowMs;
        }
        long delay = target > level ? UP_DELAY_MS : DOWN_DELAY_MS;
        if (nowMs - pendingSince >= delay) level = target;
        return level;
    }
}
