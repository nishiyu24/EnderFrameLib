package com.nishiyu.enderframelib.client.renderer.surface;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 世界の面を描き直す順番（EF3-2。描画のスレッドだけが触る）: 1 フレームに描き直すのは {@link #PER_FRAME} 枚までにし、残りは待った順に次の
 * フレームへ回す。描き直しの GPU の時間は大きさより枚数で決まる（開発機で 1 枚 約 0.1〜0.2 ms。頁が小さくても減らない）。以前は、同時に置いた
 * 動く画面が毎回そろって描き直し、2 フレームに 1 度だけ重いフレームになっていた。
 *
 * @param <K> 面
 */
public final class RepaintTurns<K> {
    /** 60 FPS なら、約 30 回/秒で動く画面 4 枚が 1 度も待たずに回る数。 */
    public static final int PER_FRAME = 2;

    /** 描き直したいが断られた面（待った順）。 */
    private final Set<K> waiting = new LinkedHashSet<>();
    /** このフレームで聞いた面。聞かなくなった面（見えなくなった）は列から外す。 */
    private final Set<K> asked = new HashSet<>();
    /** このフレームが順番の面。まだ聞いていない間は、その分の枠を空けておく。 */
    private final Set<K> turn = new HashSet<>();
    private int painted;
    private boolean rebuilt;

    /** {@code step} と決まった面 {@code surface} を、このフレームで描くか。描いて絵が変わったら {@link #painted} を呼ぶ。 */
    public boolean grants(K surface, Repaint.Step step) { return step == Repaint.Step.PAINT || step == Repaint.Step.TURN && take(surface); }

    /** 描き直したい面 {@code surface} が、このフレームで描いてよいか。だめなら列に並ぶ。 */
    boolean take(K surface) {
        asked.add(surface);
        if (turn.remove(surface) || painted + turn.size() < PER_FRAME) {
            waiting.remove(surface);
            return true;
        }
        waiting.add(surface);
        return false;
    }

    /** 面を 1 枚描き直した（待たせない面も数える）。 */
    public void painted() { painted++; }

    /** 描画器をこのフレームで作り直してよいか（1 枚 約 20 ms かかるので、1 フレームに 1 枚。聞いたら使う）。 */
    public boolean rebuild() {
        boolean may = !rebuilt;
        rebuilt = true;
        return may;
    }

    /** フレームの終わり: 次のフレームの順番を決める。 */
    public void endFrame() {
        painted = 0;
        rebuilt = false;
        waiting.retainAll(asked);
        asked.clear();
        turn.clear();
        for (Iterator<K> it = waiting.iterator(); it.hasNext() && turn.size() < PER_FRAME; ) turn.add(it.next());
    }

    /** 閉じた面を忘れる。 */
    public void forget(K surface) {
        waiting.remove(surface);
        asked.remove(surface);
        turn.remove(surface);
    }

    public void clear() {
        waiting.clear();
        asked.clear();
        turn.clear();
    }
}
