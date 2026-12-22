package com.nishiyu.enderframelib.common;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD のセッション経路で疑似要素上のホバーが持ち主と祖先へ伝わることの確認。
 * 純エンジンの状態・カスケード・遷移の試験は M6f-7T で :core の {@code StateStyleTest} へ移設した。
 */
public class StateStyleTest {

    @Test
    public void testHoveringGeneratedContentHoversItsOwner() {
        String sessionId = "hover-generated-content";
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.loadLocalHtml("<style>body{margin:0;font-size:20px}#b::before{content:'WWWWWWWW'}</style>"
                + "<div id=\"p\"><div id=\"b\"></div></div>", 320, 200);
        try {
            SessionTesting.step(session);
            session.input().move(10, 10);
            SessionTesting.step(session);
            assertTrue(SessionTesting.read(session, () -> session.element("b").matches(":hover")));
            assertTrue(SessionTesting.read(session, () -> session.element("p").matches(":hover")));
        } finally {
            ClientWebManager.clearSession(sessionId);
        }
    }
}
