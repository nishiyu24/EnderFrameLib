package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 1 パケットに入らない頁は、送って切断させるのではなく、送らずに知らせる（EF1-3）。 */
class OversizedPageTest {

    private final EnderFrameAPI api = new EnderFrameAPIImpl();
    private final WebSession session = new WebSession("oversized:1");

    @BeforeEach
    void register() {
        EnderFrameServerState.clearAll();
        api.registerProvider(new WebSessionProvider() {
            @Override
            public boolean matchesSession(String sessionId) {
                return sessionId.startsWith("oversized:");
            }

            @Override
            public WebSessionHandle getSessionForClient(String sessionId) {
                return session;
            }
        }, RegistrationScope.SERVER);
    }

    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    @Test
    @DisplayName("大きすぎる頁は送らず、同じ文書では 1 人に 1 度だけ伝え、文書が替われば忘れる")
    void anOversizedPageIsRefusedAndReportedOnce() {
        ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Alice");
        session.loadHtml("<p>" + "x".repeat(2_100_000));
        assertFalse(WebSessionManager.forceSyncToPlayer(player, "oversized:1"));
        assertFalse(WebSessionManager.forceSyncToPlayer(player, "oversized:1"));
        assertEquals(Set.of(player.getUUID()), session.toldTooLarge());

        session.loadHtml("<p>small");
        assertTrue(session.toldTooLarge().isEmpty());
        assertTrue(WebSessionManager.forceSyncToPlayer(player, "oversized:1"));
    }
}
