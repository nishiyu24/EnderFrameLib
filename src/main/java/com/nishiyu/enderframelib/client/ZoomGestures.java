package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.EventListener;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.WheelEvent;
import io.github.bulixengine.web.Window;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * ページを拡大・縮小する操作（EF14-4）: Ctrl とホイールで 1 目盛りずつ、Ctrl+0 で元へ。ブラウザと同じく、ページが先に受け、ページが使わなかった
 * （{@code preventDefault} しない・{@code onwheel} が無い）ときだけ働き、そのときは下のボックスをスクロールしない。論理の側だけが使う。
 */
final class ZoomGestures {
    /** エンジンが 1 目盛りを動かす量（CSS px。公開の値は無い。替わると {@code ScreenZoomTest} が落ちる）。 */
    private static final double NOTCH = 40;

    /** 拡大・縮小する相手（Minecraft のスレッドで呼ぶ。1 なら大きく、-1 なら小さく、0 なら元へ）。作り手が許していないか、プレイヤーが設定で切っていれば null。 */
    private final Supplier<@Nullable IntConsumer> page;
    /** 1 目盛りに満たない分（細かく送るタッチパッド）。 */
    private double turned;

    private ZoomGestures(Supplier<@Nullable IntConsumer> page) { this.page = page; }

    static void attach(Document doc, Supplier<@Nullable IntConsumer> page) {
        ZoomGestures gestures = new ZoomGestures(page);
        afterThePage(doc, "wheel", gestures::wheel);
        afterThePage(doc, "keydown", gestures::key);
    }

    /** ページのどのリスナーよりも後に聞く: イベントが来るたびに、窓のリスナーの最後へ移る。 */
    private static void afterThePage(Document doc, String type, Consumer<Event> then) {
        EventListener last = e -> { if (!e.isDefaultPrevented()) then.accept(e); };
        Window window = doc.getDefaultView();
        doc.addEventListener(type, e -> {
            window.removeEventListener(type, last); // 同じものを足し直しても、順は変わらない
            window.addEventListener(type, last);
        }, true);
    }

    private void wheel(Event e) {
        IntConsumer zoom = page.get();
        if (zoom == null || !(e instanceof WheelEvent w) || !(w.isCtrlKey() || w.isMetaKey()) || w.getDeltaY() == 0) return;
        if (e.getTarget() instanceof Node at && (at instanceof Element el ? el : at.getParentElement()) instanceof Element el && el.closest("[onwheel]") != null) return;
        e.preventDefault();
        double by = -w.getDeltaY() / (NOTCH * EnderFrameBuiltInConfig.CURRENT.scrollSensitivity / 30); // 1 目盛りの量は利用者の設定（SessionInput#wheel）
        turned = Math.signum(by) == Math.signum(turned) ? turned + by : by;
        int steps = (int) (turned + Math.signum(turned) * 1e-3);
        if (steps == 0) return;
        turned -= steps;
        ClientLogicThreads.toGame(() -> zoom.accept(steps));
    }

    private void key(Event e) {
        IntConsumer zoom = page.get();
        if (zoom == null || !(e instanceof KeyboardEvent k) || !(k.isCtrlKey() || k.isMetaKey()) || k.isAltKey()) return;
        if (!"Digit0".equals(k.getCode()) && !"Numpad0".equals(k.getCode())) return;
        e.preventDefault();
        turned = 0;
        ClientLogicThreads.toGame(() -> zoom.accept(0));
    }
}
