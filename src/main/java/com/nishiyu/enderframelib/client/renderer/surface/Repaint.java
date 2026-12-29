package com.nishiyu.enderframelib.client.renderer.surface;

import com.nishiyu.enderframelib.client.ClientFrameClock;

/**
 * 面 1 枚を、いつ描き直したか。このフレームで描き直すかを、渡された値だけで決める（GL・時計・セッションに触らないので、フレームの並びを試験で
 * 進められる）。
 *
 * @param paintedAt 絵が変わった最後の時刻（まだ描いていなければ負の無限大）
 * @param frame     最後にビューへ渡したフレームの番号
 * @param moving    そのとき絵が変わったか（変わり続ける頁は、番号が同じでも補間で動く）
 */
public record Repaint(double paintedAt, long frame, boolean moving) {
    public static final Repaint NEVER = new Repaint(Double.NEGATIVE_INFINITY, -1, false);

    /** {@link #PAINT} 描く。{@link #TURN} 順番が来れば描く（{@link RepaintTurns}）。{@link #REUSE} 前の絵を貼る。 */
    public enum Step { PAINT, TURN, REUSE }

    /** 待つ間に音を足す間隔の上限（ms）。音の緩衝は約 0.3 秒ぶん。 */
    private static final int SOUND_MS = 33;

    public boolean painted() { return paintedAt != NEVER.paintedAt; }

    /**
     * @param everyMs     描き直す最短の間隔（0 なら毎フレーム）
     * @param frame       今のフレームの番号
     * @param world       世界の面か（画面に平行な面は待たせない）
     * @param inUse       照準が当たっているか入力中か（待たせない）
     * @param shownBefore 同じ頁が、別の描画器で 1 度は見えていたか（作り直したばかりの描画器は待たせない）
     */
    public Step next(double now, int everyMs, long frame, boolean world, boolean inUse, boolean shownBefore) {
        if (!ClientFrameClock.due(now, paintedAt, everyMs)) return Step.REUSE;
        boolean unchanged = !moving && this.frame == frame; // ビューは何も描かないので、並ばせない
        return !world || inUse || unchanged || !painted() && shownBefore ? Step.PAINT : Step.TURN;
    }

    /** 絵が変わってからの時間（ms。まだ描いていなければ無限大）。 */
    public double age(double now) { return now - paintedAt; }

    /** 描かずに待つ間、音を進めるか。音は描くときに進むので、描き直しの間隔 {@code everyMs} が長くても途切れさせない。{@code soundAt} は前に音だけを進めた時刻。 */
    public boolean soundDue(double now, double soundAt, int everyMs) { return now - Math.max(paintedAt, soundAt) >= Math.min(everyMs, SOUND_MS); }

    /** フレーム {@code frame} をビューへ渡した後。{@code changed} は絵が変わったか。 */
    public Repaint after(double now, long frame, boolean changed) { return new Repaint(changed ? now : paintedAt, frame, changed); }
}
