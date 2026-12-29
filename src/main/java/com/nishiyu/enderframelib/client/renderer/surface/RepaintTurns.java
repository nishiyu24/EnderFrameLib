package com.nishiyu.enderframelib.client.renderer.surface;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 世界の面を描き直す順番（EF3-2。描画のスレッドだけが触る）: 1 フレームに描き直すのは {@link #PER_FRAME} 枚までにし、残りは急ぐ順に次の
 * フレームへ回す。遠くに小さい画面が並んでも、目の前の画面を待たせない（EF5-5）。描き直しの GPU の時間は大きさより枚数で決まる（開発機で
 * 1 枚 約 0.1〜0.2 ms。頁が小さくても減らない）。以前は、同時に置いた動く画面が毎回そろって描き直し、2 フレームに 1 度だけ重いフレームに
 * なっていた。
 *
 * @param <K> 面
 */
public final class RepaintTurns<K> {
    /** 60 FPS なら、約 30 回/秒で動く画面 4 枚が 1 度も待たずに回る数。 */
    public static final int PER_FRAME = 2;

    /** 描き直したいが断られた面（待った順）と、その急ぎ度。 */
    private final Map<K, Double> waiting = new LinkedHashMap<>();
    /** このフレームで聞いた面。聞かなくなった面（見えなくなった）は列から外す。 */
    private final Set<K> asked = new HashSet<>();
    /** このフレームが順番の面と、その急ぎ度。まだ聞いていない間は、その分の枠を空けておく。 */
    private final Map<K, Double> turn = new HashMap<>();
    private int painted;
    private boolean rebuilt;

    /**
     * {@code step} と決まった面 {@code surface} を、このフレームで描くか。描いて絵が変わったら {@link #painted} を呼ぶ。
     *
     * @param urgency 急ぎ度（{@link Repaint#age} × {@link SurfaceDetail#weight}）。大きい順に描き、同じなら待った順
     */
    public boolean grants(K surface, Repaint.Step step, double urgency) {
        return step == Repaint.Step.PAINT || step == Repaint.Step.TURN && take(surface, urgency);
    }

    /** 描き直したい面 {@code surface} が、このフレームで描いてよいか。だめなら列に並ぶ。 */
    boolean take(K surface, double urgency) {
        asked.add(surface);
        if (turn.remove(surface) == null && painted + turn.size() >= PER_FRAME && !overtakes(urgency)) {
            waiting.put(surface, urgency);
            return false;
        }
        waiting.remove(surface);
        return true;
    }

    /**
     * 順番の来ている面のうち、一番急がないものの枠を、その 2 倍より急ぐ面に譲らせる（譲った面は、また列に並ぶ）。順番の面の急ぎ度は前のフレームの
     * 値なので、同じくらいの面どうしでは譲らせない。
     */
    private boolean overtakes(double urgency) {
        Map.Entry<K, Double> least = turn.entrySet().stream().min(Map.Entry.comparingByValue()).orElse(null);
        return least != null && 2 * least.getValue() < urgency && turn.remove(least.getKey()) != null;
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
        waiting.keySet().retainAll(asked);
        asked.clear();
        turn.clear();
        waiting.entrySet().stream().sorted(Map.Entry.<K, Double>comparingByValue().reversed()).limit(PER_FRAME).forEach(e -> turn.put(e.getKey(), e.getValue()));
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
