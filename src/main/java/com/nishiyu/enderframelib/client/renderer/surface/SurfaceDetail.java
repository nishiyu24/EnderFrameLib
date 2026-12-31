package com.nishiyu.enderframelib.client.renderer.surface;

import com.nishiyu.enderframelib.config.WorldSharpness;
import net.minecraft.util.Mth;

/**
 * ワールドの面を、どれだけ細かく・何回描くか（EF3-2）、そもそも描くか（EF5-5）。どれも距離ではなく、見かけの大きさ（{@link #share}）で決める:
 * 大きければ遠くても鮮明に映し、小さければ描き直しを減らし、点いているか分からない大きさになったら溶けて消える。望遠鏡で覗けば、また映る。
 *
 * <p>細かさを距離で行き来させない: 変えるたびに描画器を作り直し、1 枚 約 20 ms 止まる。ページを作るときに、近くで見ても足りる細かさを 1 度だけ
 * 選び、足りない所まで寄られたら細かくする（戻さない）。縮んで映る面はミップマップで読むので、足りる細かさなら 2 倍と見分けが付かない。</p>
 */
public final class SurfaceDetail {
    /** 選べる細かさ（1 CSS px の画素数）。 */
    public static final float COARSE = 1f, FINE = 2f;
    /** 面を近くで見る距離（ブロック）。視野角 70 度で、高さ 3 ブロックの画面が窓いっぱいになる。 */
    static final double NEAR = 2;
    /** 必要な細かさがこの割合まで満たされれば足りる（わずかな不足は見分けられない）。 */
    static final float TOLERANCE = 0.9f;
    /** 長い辺が、窓の高さのこの割合より小さく映る面は、描き直しを減らす。 */
    static final double SMALL = 0.10, TINY = 0.03;
    /** 小さく映る面・ごく小さく映る面の、描き直しの間隔（ms。約 15 回・5 回/秒）。 */
    static final int SMALL_MS = 67, TINY_MS = 200;
    /** これより小さく映る面は、点いているか消えているか見分けられないので描かない（窓の高さが 1080 画素なら約 11 画素）。 */
    public static final double FAINTEST = 0.01;
    /** 混み合ってメモリが足りないときでも、これより大きく映る面は描く。 */
    public static final double KEPT = SMALL;
    /** 描かない大きさの何倍から溶け始めるか。 */
    static final double FADES_FROM = 1.5;
    /** 足りないまま映り続けて、細かくするまで（ms）。通り過ぎるだけの面では作り直さない。 */
    static final double FINER_AFTER_MS = 250;
    /** 前に足りないと聞いてからこの時間が過ぎていれば、数え直す（ms）。 */
    private static final double FORGET_MS = 100;

    private double lackSince, lackAt = Double.NEGATIVE_INFINITY;

    /**
     * この面が足りない細かさで映っている間、描くたびに呼ぶ。細かくする時なら true。同じページが近くと遠くの両方にあっても、近い方だけが呼べば
     * 数え続ける。
     */
    public boolean lacking(double now) {
        if (now - lackAt > FORGET_MS) lackSince = now;
        lackAt = now;
        return now - lackSince >= FINER_AFTER_MS;
    }

    /** {@code distance} だけ離れた長さ {@code length} が、窓の高さの何割に映るか。{@code scale} は射影の縦の倍率（視野角の半分の正接の逆数）。 */
    public static double share(double length, double scale, double distance) { return length * Math.abs(scale) / (2 * Math.max(0.05, distance)); }

    /** 縦の視野角 {@code fov}（度）の、射影の縦の倍率。 */
    public static double scale(double fov) { return 1 / Math.tan(Math.toRadians(Mth.clamp(fov, 1, 170)) / 2); }

    /**
     * 見かけの大きさ {@code share} の面を、どれだけ濃く描くか（0 なら描かず、ページも頼まない）。急に消えず、{@code faintest} に近づくほど溶ける。
     *
     * @param faintest 描かなくなる大きさ（{@link #FAINTEST} 以上）
     */
    public static float presence(double share, double faintest) {
        double t = Mth.clamp((share / faintest - 1) / (FADES_FROM - 1), 0, 1);
        return (float) (t * t * (3 - 2 * t));
    }

    /** 描き直しが混み合ったときの重み。映る面積に比例し、間を空けない大きさ（{@link #SMALL}）なら 1。 */
    public static double weight(double share) {
        double side = Math.min(1, share / SMALL);
        return side * side;
    }

    /** 1 CSS px が窓の {@code needed} 画素に映る面が、細かさ {@code density} で足りるか。 */
    public static boolean enough(float density, double needed) { return needed * TOLERANCE <= density; }

    /** 細かさ {@code own} で作ったページの、1 CSS px が窓の {@code needed} 画素に映るとき、{@link #FINE} で描き直すか。 */
    public static boolean finer(WorldSharpness choice, float own, double needed) {
        return switch (choice) {
            case AUTO -> !enough(own, needed);
            case ONE -> false;
            case TWO -> true;
        };
    }

    /**
     * ページを作るときの細かさ。{@code choice} が自動なら、{@code width × height}（CSS px）のページを {@code blocksW × blocksH} ブロックの面に収めて、
     * {@link #NEAR} から見たときに足りる値。面の大きさが分からない（0）なら {@link #FINE}。
     *
     * @param choice       プレイヤーの設定
     * @param windowHeight 窓の高さ（画素）
     * @param fov          縦の視野角（度）
     */
    public static float initial(WorldSharpness choice, int width, int height, float blocksW, float blocksH, int windowHeight, double fov) {
        if (choice == WorldSharpness.ONE) return COARSE;
        if (choice == WorldSharpness.TWO || !(blocksW > 0 && blocksH > 0)) return FINE;
        double cssPerBlock = Math.max(width / blocksW, height / blocksH);
        double pixelsPerBlock = windowHeight * scale(fov) / (2 * NEAR);
        return enough(COARSE, pixelsPerBlock / cssPerBlock) ? COARSE : FINE;
    }

    /**
     * 動くページを描き直す間隔（ms）: 決めた間隔 {@code ms}（0 なら毎フレーム）を、小さく映る面では延ばす。
     *
     * @param share 面の長い辺が、窓の高さの何割に映るか
     */
    public static int frameMs(int ms, double share) {
        if (ms <= 0 || share >= SMALL) return ms;
        return Math.max(ms, share >= TINY ? SMALL_MS : TINY_MS);
    }
}
