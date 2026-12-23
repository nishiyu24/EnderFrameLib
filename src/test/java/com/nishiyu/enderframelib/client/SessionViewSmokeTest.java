package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.KeyMods;
import io.github.bulixengine.web.DOMRect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M6f-7C: MOD のセッションが公開の View で動く（読み込み・確定・押下からインラインの動作名・文字の欄の編集）。
 */
public class SessionViewSmokeTest {
    private static final String ID = "smoke_view";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    private static DOMRect boundsOf(SessionContext s, String id) {
        ElementHandle h = s.answer(() -> s.view().elements().handle(s.element(id)), () -> null);
        assertNotNull(h, id);
        return s.frame().committed().bounds(h).orElseThrow();
    }

    @Test
    void loadsCommitsAndRoutesInlineActionsAndText() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><button id=b onclick='hello' style='width:80px;height:30px'>Hi</button>"
                + "<input id=t style='display:block;width:100px;height:20px'></body>", 200, 100);
        s.requestTick(16, null);
        assertTrue(s.frame().hasScene(), "確定したフレームがある");
        assertEquals(200, s.frame().width());

        List<String> actions = new ArrayList<>();
        ClientScreenInteractionManager.IClientEventCallback cb = (sid, el, ev, act, val) -> {
            if (!ID.equals(sid)) return false;
            actions.add(el + ":" + ev + ":" + act);
            return true;
        };
        ClientScreenInteractionManager.setClientEventCallback(cb);
        try {
            DOMRect b = boundsOf(s, "b");
            double x = b.getX() + b.getWidth() / 2, y = b.getY() + b.getHeight() / 2;
            assertTrue(s.input().press(x, y, 0), "ボタンの押下は面が使う");
            s.input().release(x, y, 0);
            s.requestTick(32, null);
            assertEquals(List.of("b:onclick:hello"), actions);

            DOMRect t = boundsOf(s, "t");
            s.input().press(t.getX() + 5, t.getY() + 5, 0);
            s.input().release(t.getX() + 5, t.getY() + 5, 0);
            s.requestTick(48, null);
            assertTrue(s.frame().editing(), "文字の欄にフォーカスが移った");
            s.input().text("a");
            s.input().text("b");
            s.requestTick(64, null);
            assertEquals("ab", s.answer(() -> ((io.github.bulixengine.web.HTMLInputElement) s.element("t")).getValue(), () -> "?"));
        } finally {
            ClientScreenInteractionManager.removeClientEventCallback(cb);
        }
    }

    /** Minecraft が押していると知っている修飾キーが、クリックとホイールのイベントに載る（M6f-9。以前はいつも押していないことになった）。 */
    @Test
    void theHeldModifierKeysReachClicksAndTheWheel() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><div id=b style='width:80px;height:30px'></div></body>", 200, 100);
        s.requestTick(16, null);
        List<String> log = new ArrayList<>();
        SessionTesting.read(s, () -> {
            for (String type : List.of("mousedown", "click", "wheel")) {
                s.element("b").addEventListener(type, e -> {
                    var m = (io.github.bulixengine.web.MouseEvent) e;
                    log.add(type + (m.isCtrlKey() ? " ctrl" : "") + (m.isShiftKey() ? " shift" : ""));
                });
            }
            return null;
        });
        s.input().modifiers = () -> KeyMods.CONTROL;
        s.input().press(10, 10, 0);
        s.input().release(10, 10, 0);
        s.input().modifiers = () -> KeyMods.CONTROL | KeyMods.SHIFT;
        s.input().wheel(10, 10, 0, 1);
        s.input().modifiers = () -> 0;
        s.input().press(10, 10, 0);
        assertEquals(List.of("mousedown ctrl", "click ctrl", "wheel ctrl shift", "mousedown"), log);
    }
}
