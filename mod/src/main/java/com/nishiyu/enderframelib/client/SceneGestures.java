package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.MouseEvent;
import io.github.bulixengine.web.WheelEvent;

/**
 * {@code <mc-scene>}（Minecraft の場面）のカメラの操作（PUBLIC_API_DESIGN の M6f-7C。以前は画面のポインタの既定動作が内部の当たりを
 * 読んでいた）。文書の DOM のイベントで受ける: 左ドラッグで回す・右ドラッグで動かす・右クリックで戻す・ホイールで寄る。押した場面へ
 * ポインターを捕捉し（{@code setPointerCapture}）、ほかの要素へイベントを流さない。論理の側だけが使う。
 */
final class SceneGestures {
    private static final String TAG = "mc-scene";

    private final String sessionId;
    /** 操作中の場面（無ければ null）と押したボタン・前の位置。 */
    private Element active;
    private int button;
    private double lastX, lastY;

    SceneGestures(String sessionId) {
        this.sessionId = sessionId;
    }

    void attach(Document doc) {
        doc.addEventListener("pointerdown", this::down, true);
        doc.addEventListener("pointermove", this::move, true);
        doc.addEventListener("pointerup", this::up, true);
        doc.addEventListener("wheel", this::wheel, true);
        doc.addEventListener("contextmenu", e -> {
            if (sceneOf(e) != null) e.preventDefault();
        }, true);
    }

    private static Element sceneOf(Event e) {
        for (Object t = e.getTarget(); t instanceof Element el; t = el.getParentElement()) {
            if (TAG.equalsIgnoreCase(el.getLocalName())) return el;
        }
        return null;
    }

    private WebSceneContext context(Element scene) {
        repaint(scene);
        return WebSceneContext.getOrCreate(sessionId, scene.getId());
    }

    /** カメラを動かした場面を次のフレームで描き直させる（中身は MOD が描くテクスチャ。ビューは文書が変わらなければ描かない）。 */
    private void repaint(Element scene) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.view().invalidate().paint(session.view().elements().handle(scene));
    }

    private void down(Event e) {
        Element scene = sceneOf(e);
        if (scene == null || !(e instanceof MouseEvent m)) return;
        e.preventDefault();
        if (m.getButton() == 2) { // 右クリック（DOM の 2）でカメラを戻す
            context(scene).resetCamera();
            return;
        }
        active = scene;
        button = m.getButton();
        lastX = m.getClientX();
        lastY = m.getClientY();
    }

    private void move(Event e) {
        if (active == null || !(e instanceof MouseEvent m)) return;
        double dx = m.getClientX() - lastX, dy = m.getClientY() - lastY;
        lastX = m.getClientX();
        lastY = m.getClientY();
        if (button == 0) context(active).addRotation((float) (dy * 0.8), (float) (dx * 0.8));
        else if (button == 1) context(active).addPan((float) dx, (float) dy);
        e.preventDefault();
    }

    private void up(Event e) {
        active = null;
    }

    private void wheel(Event e) {
        Element scene = sceneOf(e);
        if (scene == null || !(e instanceof WheelEvent w)) return;
        context(scene).addZoom((float) (-w.getDeltaY() / 30.0 * 0.12)); // 1 目盛り（エンジンの既定 30 px）で以前の 0.12
        e.preventDefault();
    }
}
