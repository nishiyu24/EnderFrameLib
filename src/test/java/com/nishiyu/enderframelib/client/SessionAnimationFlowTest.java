package com.nishiyu.enderframelib.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * セッションの描画キュー（{@code requestTick}）を通した、トランジションの注入時刻での進み方。
 * 動いている間はフレームごとに値が変わり、次のフレームが予約され続け、終わると目標値で止まる。
 * （M6f-7T で公開の {@code getBoundingClientRect()} と {@code untilNextFrameMs()} に書き換え）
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
        return SessionTesting.read(session, () -> (float) session.element(id).getBoundingClientRect().getWidth());
    }

    private static void stepAndRender(SessionContext session, long now) {
        SessionTesting.step(session, now);
        session.view().render(session.frame().committed(), now);
    }

    @Test
    public void transitionRunsFrameByFrameAndSettles() {
        String html = "<style>#box{width:100px;height:20px;background-color:#345;transition:width 400ms linear}"
                + " #box.wide{width:300px}</style><div id=\"box\">x</div>";
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION_ID);
        session.loadLocalHtml(html, 640, 480);
        long now = 1000;
        stepAndRender(session, now);
        assertEquals(100f, widthOf(session, "box"));

        session.onLogic(() -> session.element("box").setAttribute("class", "wide"));
        stepAndRender(session, now += 16);
        float started = widthOf(session, "box");
        assertTrue(started >= 100f && started < 300f, "始まった直後は途中の値: " + started);

        float previous = started;
        boolean grew = false;
        long deadline = now + 2000;
        while (now < deadline && widthOf(session, "box") < 300f) {
            assertEquals(0, session.view().untilNextFrameMs(), "動いている間は次のフレームが要る");
            stepAndRender(session, now += 25);
            float w = widthOf(session, "box");
            assertTrue(w >= previous, "幅が戻った: " + previous + " → " + w);
            grew |= w > previous;
            previous = w;
        }
        assertTrue(grew, "フレームごとに値が進んでいない");
        assertEquals(300f, widthOf(session, "box"), "終わると目標値");

        stepAndRender(session, now += 16);
        assertEquals(300f, widthOf(session, "box"));
        // transition: 400ms の合成尾窓（SceneAnimations.until）を越えてフレーム要求が消えることを確認
        stepAndRender(session, now += 500);
        stepAndRender(session, now += 16);
        assertEquals(300f, widthOf(session, "box"));
        assertEquals(Double.POSITIVE_INFINITY, session.view().untilNextFrameMs(), "終了後は次のフレーム要求が残らない");
    }
}
