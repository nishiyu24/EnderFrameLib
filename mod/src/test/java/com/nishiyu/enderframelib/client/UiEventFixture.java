package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 入力経路のテスト用の足場（公開 DOM / SessionContext のみを使用。M6f-7T）。文書を読み込んでセッションに載せ、
 * 実際のヒットテストを通る押下・解放・ホバーを駆動し、DOM のリスナーとアクション名の呼び出しを
 * 同じ順序つきのログに積む。{@link #close()} でグローバルな設定とセッションを元に戻す。
 */
public final class UiEventFixture implements AutoCloseable {

    public static final int MC_LEFT = 0;
    public static final int MC_RIGHT = 1;
    public static final int MC_MIDDLE = 2;

    private static final int WIDTH = 400;
    private static final int HEIGHT = 300;

    private final String sessionId;
    private final List<String> log = new ArrayList<>();
    private final ClientScreenInteractionManager.IClientEventCallback actionRecorder =
            (session, elementId, eventName, actionName, value) -> {
                log.add("action:" + eventName + "=" + actionName + "@" + elementId + "[" + value + "]");
                return true;
            };
    private Document document;

    public UiEventFixture(String sessionId) {
        this.sessionId = sessionId;
        attachActionRecorder();
        ClientScreenInteractionManager.setEnableDefaultUiSounds(false);
    }

    public String sessionId() {
        return sessionId;
    }

    public List<String> log() {
        return log;
    }

    /** 別のホスト（GUI など）がコールバックを差し替えた後に、この足場の記録役を戻す。 */
    public void attachActionRecorder() {
        ClientScreenInteractionManager.setClientEventCallback(actionRecorder);
    }

    /** 読み込んだ文書（公開の {@link Document}）。 */
    public Document document() {
        return document;
    }

    public void load(String bodyHtml) {
        String html = "<html><body style=\"margin:0\">" + bodyHtml + "</body></html>";
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.loadLocalHtml(html, WIDTH, HEIGHT);
        SessionTesting.step(session);
        document = session.dom();
    }

    public Element node(String id) {
        Element found = document.getElementById(id);
        assertNotNull(found, "要素 #" + id + " が文書にあること");
        return found;
    }

    /** {@code id} の描画された矩形（公開の {@code getBoundingClientRect()}）。 */
    public DOMRect rect(String id) {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        return SessionTesting.read(session, () -> node(id).getBoundingClientRect());
    }

    /** {@code id} の描画要素の中心。 */
    public double[] center(String id) {
        DOMRect r = rect(id);
        return new double[]{r.getX() + r.getWidth() / 2.0, r.getY() + r.getHeight() / 2.0};
    }

    /** {@code id} の左上から内側へ {@code inset} だけ入った点。子要素に覆われない余白の位置を指す。 */
    public double[] insetCorner(String id, double inset) {
        DOMRect r = rect(id);
        return new double[]{r.getX() + inset, r.getY() + inset};
    }

    /** 各イベント種別のリスナーを付け、発火のたびに {@code name:type} をログへ積む。 */
    public void record(Element target, String name, String... types) {
        for (String type : types) {
            target.addEventListener(type, (Event event) -> log.add(name + ":" + type));
        }
    }

    /** フォーカスのある要素の id（無ければ空。公開の DOM の activeElement。本文は数えない）。 */
    public String focusedId() {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        return SessionTesting.read(session, () -> session.dom().getActiveElement() instanceof Element e
                && !"body".equals(e.getLocalName()) ? e.getId() : "");
    }

    /** 論理の 1 フレームを進める（入力の当たりは確定したフレームで引く）。 */
    public void step() {
        SessionTesting.step(ClientWebManager.getOrCreateSession(sessionId));
    }

    public void hover(String id) {
        hoverAt(center(id));
    }

    public void hoverAt(double[] point) {
        ClientScreenInteractionManager.handleHover(sessionId, point[0], point[1]);
    }

    /** どの要素の上にもない位置（文書の外）へポインタを動かす。 */
    public void hoverOutside() {
        ClientScreenInteractionManager.handleHover(sessionId, -1, -1);
    }

    public void press(String id, int button) {
        double[] point = center(id);
        hoverAt(point);
        ClientScreenInteractionManager.handleClick(sessionId, point[0], point[1], button);
    }

    public void release(String id, int button) {
        double[] point = center(id);
        hoverAt(point);
        ClientScreenInteractionManager.handleRelease(sessionId, point[0], point[1], button);
    }

    public void click(String id, int button) {
        press(id, button);
        release(id, button);
    }

    @Override
    public void close() {
        ClientScreenInteractionManager.removeClientEventCallback(actionRecorder);
        ClientScreenInteractionManager.setEnableDefaultUiSounds(true);
        ClientWebManager.clearSession(sessionId);
    }
}
