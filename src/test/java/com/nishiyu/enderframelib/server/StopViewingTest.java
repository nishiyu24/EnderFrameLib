package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** クライアントが頁を閉じたと知らせると、その人だけが閲覧者から外れる（EF2-3）。 */
class StopViewingTest {
    private static final String ID = "stop_viewing:1";

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final ServerPlayer bob = TestServerPlayerHelper.createMockPlayer("Bob");

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    private static void stop(ServerPlayer player, String sessionId) {
        stop(player, sessionId, Long.MAX_VALUE / 2);
    }

    private static void stop(ServerPlayer player, String sessionId, long sync) {
        ServerPayloadHandler.webAction(player, WebActionC2SPacket.stopViewing(sessionId, sync), 0);
    }

    @Test
    @DisplayName("閉じた知らせが、開き直した頁と行き違ったら外さない")
    void aNoticeSentBeforeThePageWasOpenedAgainIsIgnored() {
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        session.loadHtml("<p>x</p>");
        session.setOwner(alice.getUUID());
        session.addViewer(alice);
        session.sent(alice, 10);
        session.sent(alice, 20);
        stop(alice, ID, 10);
        assertTrue(session.viewers().contains(alice));
        stop(alice, ID, 20);
        assertFalse(session.hasViewers());
    }

    @Test
    @DisplayName("本人専用の頁は、本人が閉じたら捨てる")
    void aPrivatePageIsClosedWithItsOnlyViewer() {
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        session.loadHtml("<p>x</p>");
        session.setOwner(alice.getUUID());
        session.addViewer(alice);
        stop(bob, ID);
        assertFalse(session.isClosed(), "ほかの人の知らせでは捨てない");
        stop(alice, ID);
        assertTrue(session.isClosed());
        assertNull(WebSessionManager.findStandaloneSession(ID));
    }

    @Test
    @DisplayName("見せるのをやめた人は、閲覧者と招いた人から外れる")
    void hidingAPageRemovesTheViewerAndTheInvitation() {
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        session.loadHtml("<p>x</p>");
        for (ServerPlayer player : List.of(alice, bob)) {
            session.invite(player);
            session.addViewer(player);
        }
        session.hideFrom(alice);
        assertFalse(session.viewers().contains(alice) || session.isInvited(alice));
        assertTrue(session.viewers().contains(bob) && session.isInvited(bob));
    }

    @Test
    void onlyTheSenderIsRemoved() {
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        session.loadHtml("<p>x</p>");
        session.addViewer(alice);
        session.addViewer(bob);
        stop(alice, ID);
        assertFalse(session.viewers().contains(alice));
        assertTrue(session.viewers().contains(bob));
        stop(bob, ID);
        assertFalse(session.hasViewers());
    }

    @Test
    @DisplayName("知らない ID を送っても、提供元に作らせない")
    void unknownIdsAskNoProvider() {
        int[] asked = {0};
        WebSessionManager.registerProvider(new WebSessionProvider() {
            @Override
            public boolean matchesSession(String sessionId) {
                asked[0]++;
                return true;
            }

            @Override
            public WebSessionHandle getSessionForClient(String sessionId) {
                asked[0]++;
                return null;
            }
        }, RegistrationScope.SERVER);
        for (int i = 0; i < 100; i++) stop(alice, "unknown:" + i);
        assertEquals(0, asked[0]);
    }
}
