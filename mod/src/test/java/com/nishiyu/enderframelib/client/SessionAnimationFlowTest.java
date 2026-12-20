package com.nishiyu.enderframelib.client;

import io.github.bulixengine.common.TestBoxes;

import io.github.bulixengine.core.dom.node.HtmlNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * セッションの描画キュー（{@code flushInvalidation}）を通した、トランジションの実時間での進み方。
 * 動いている間はフレームごとに値が変わり、次のフレームが予約され続け、終わると目標値で止まる。
 */
public class SessionAnimationFlowTest {

    private static final String SESSION_ID = "session_animation_flow";

    @BeforeEach
    public void setup() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    @AfterEach
    public void teardown() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    private static float widthOf(SessionContext session, String id) {
        HtmlNode node = com.nishiyu.enderframelib.client.SessionTesting.root(session).getNodeById(id);
        assertNotNull(node);
        TestBoxes.Box box = find(TestBoxes.root(io.github.bulixengine.common.ViewInternals.engine(session.view())), node);
        assertNotNull(box);
        return box.w();
    }

    private static TestBoxes.Box find(TestBoxes.Box b, HtmlNode node) {
        if (b == null || b.node == node) return b;
        for (TestBoxes.Box c : b.paintChildren()) {
            TestBoxes.Box r = find(c, node);
            if (r != null) return r;
        }
        return null;
    }

    @Test
    public void transitionRunsFrameByFrameAndSettles() {
        String html = "<style>#box{width:100px;height:20px;background-color:#345;transition:width 400ms linear}"
                + " #box.wide{width:300px}</style><div id=\"box\">x</div>";
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION_ID);
        session.loadLocalHtml(html, 640, 480);
        long now = 1000; // 時計はビューに注入した時刻（実時間を待たない）
        SessionTesting.step(session, now);
        assertEquals(100f, widthOf(session, "box"));

        com.nishiyu.enderframelib.client.SessionTesting.root(session).getNodeById("box").setAttribute("class", "wide");
        io.github.bulixengine.common.ViewInternals.engine(session.view()).requestRestyle();
        SessionTesting.step(session, now += 16);
        float started = widthOf(session, "box");
        assertTrue(started >= 100f && started < 300f, "始まった直後は途中の値: " + started);

        float previous = started;
        boolean grew = false;
        long deadline = now + 2000;
        while (now < deadline && widthOf(session, "box") < 300f) {
            assertEquals(0, session.view().untilNextFrameMs(), "動いている間は次のフレームが要る");
            SessionTesting.step(session, now += 25);
            float w = widthOf(session, "box");
            assertTrue(w >= previous, "幅が戻った: " + previous + " → " + w);
            grew |= w > previous;
            previous = w;
        }
        assertTrue(grew, "フレームごとに値が進んでいない");
        assertEquals(300f, widthOf(session, "box"), "終わると目標値");

        SessionTesting.step(session, now += 16);
        assertEquals(300f, widthOf(session, "box"));
        assertFalse(io.github.bulixengine.common.ViewInternals.engine(session.view()).interactionState().animator().isRunning(now));
    }
}
