package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** MOD の初期化（ゲームの起動で 1 回）で登録したアクセス検査と提供元が、2 つ目のワールドでも効くこと（EF1-5）。 */
class RegistrationLifetimeTest {

    private final EnderFrameAPI api = new EnderFrameAPIImpl();

    @BeforeEach
    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    /** {@code prefix} で始まるセッションを持つ提供元。 */
    private static WebSessionProvider provider(String prefix, WebSession session) {
        return new WebSessionProvider() {
            @Override
            public boolean matchesSession(String sessionId) {
                return sessionId.startsWith(prefix);
            }

            @Override
            public WebSessionHandle getSessionForClient(String sessionId) {
                return session;
            }
        };
    }

    @Test
    @DisplayName("サーバーが止まった後も、登録した購読の検査が断る")
    void subscriptionChecksSurviveTheServer() {
        ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Alice");
        EnderFrameAPI.SubscriptionCheck check = (p, channel) -> !channel.startsWith("lifetime_secret:");
        api.addSubscriptionCheck(check);
        ServerPubSubManager.subscribe(player, "lifetime_secret:a");
        assertEquals(0, ServerPubSubManager.subscriberMapSize(), "1 つ目のワールド");

        EnderFrameServerState.clearAll(); // ワールドを出て、2 つ目へ入る
        ServerPubSubManager.subscribe(player, "lifetime_secret:a");
        assertEquals(0, ServerPubSubManager.subscriberMapSize(), "2 つ目のワールドで検査が消えている");
        ServerPubSubManager.subscribe(player, "lifetime_open:a");
        assertEquals(1, ServerPubSubManager.subscriberMapSize());
    }

    @Test
    @DisplayName("サーバーごとの登録は、サーバーが止まると消える")
    void serverScopedRegistrationsEndWithTheServer() {
        ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Alice");
        EnderFrameAPI.SubscriptionCheck check = (p, channel) -> !channel.startsWith("lifetime_script:");
        api.addSubscriptionCheck(check, RegistrationScope.SERVER);
        api.registerProvider(provider("lifetime_s:", new WebSession("lifetime_s:1", s -> {})), RegistrationScope.SERVER);
        ServerPubSubManager.subscribe(player, "lifetime_script:a");
        assertEquals(0, ServerPubSubManager.subscriberMapSize());
        assertNotNull(WebSessionManager.findSession("lifetime_s:1"));

        EnderFrameServerState.clearAll();
        assertNull(WebSessionManager.findSession("lifetime_s:1"));
        ServerPubSubManager.subscribe(player, "lifetime_script:a");
        assertEquals(1, ServerPubSubManager.subscriberMapSize());

        api.addSubscriptionCheck(check);
        api.addSubscriptionCheck(check); // 2 度登録しても 1 度外せば消える
        api.removeSubscriptionCheck(check);
        ServerPubSubManager.subscribe(player, "lifetime_script:b");
        assertEquals(2, ServerPubSubManager.subscriberMapSize());
    }

    @Test
    @DisplayName("サーバーが止まった後も、登録したセッションの提供元が残り、状態は空と数える")
    void providersSurviveTheServer() {
        WebSession session = new WebSession("lifetime_p:1", s -> {});
        WebSessionProvider provider = provider("lifetime_p:", session);
        api.registerProvider(provider);
        try {
            EnderFrameServerState.clearAll();
            assertNotNull(WebSessionManager.findSession("lifetime_p:1"), "2 つ目のワールドで提供元が消えている");
            assertTrue(EnderFrameServerState.isEmpty(), "MOD の登録は後片付けの対象に数えない: " + EnderFrameServerState.describeState());
        } finally {
            api.unregisterProvider(provider);
        }
        assertNull(WebSessionManager.findSession("lifetime_p:1"));
    }
}
