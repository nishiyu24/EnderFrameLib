package com.nishiyu.enderframelib.devtools.time;

import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.inspect.StageTime;

/** エンジンの段の、これまでの合計（ミリ秒。{@link Inspector#stages}）。仕事の前と後の差が、その仕事の分。GPU の時間は {@link GpuClock}（公開 API では測り始められない）。 */
record EngineStages(double boxes, double layout, double picture) {
    static final EngineStages NONE = new EngineStages(0, 0, 0);

    /** 今の合計。計測していなければ、始める。 */
    static EngineStages of(View view) {
        double boxes = 0, layout = 0, picture = 0;
        Inspector inspector = Inspector.of(view);
        inspector.profile(true);
        for (StageTime each : inspector.stages()) {
            switch (each.stage()) {
                case "box-tree" -> boxes = each.totalMs();
                case "layout" -> layout = each.totalMs();
                case "paint-tree" -> picture = each.totalMs();
                default -> { }
            }
        }
        return new EngineStages(boxes, layout, picture);
    }

    /** {@code before} の後の分（間に集計が消されていれば、消した後の分）。 */
    EngineStages since(EngineStages before) {
        return new EngineStages(after(boxes, before.boxes), after(layout, before.layout), after(picture, before.picture));
    }

    private static double after(double now, double before) { return now < before ? now : now - before; }
}
