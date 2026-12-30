package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** MOD の初期化（ゲームの起動で 1 回）で登録したアクセス検査と提供元が、2 つ目のワールドでも効くこと（EF1-5）。 */
class RegistrationLifetimeTest {

    private final EnderFrameAPI api = new EnderFrameAPIImpl(NoCommands.none());

    @BeforeEach
    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    /** {@code prefix} で始まる UI を、頼まれたら作る提供元。 */
    private UiProvider provider(String prefix) {
        return new UiProvider() {
            @Override
            public boolean matches(String id) {
                return id.startsWith(prefix);
            }

            @Override
            public UIState provide(String id) {
                return api.stateOf(Ui.html("<p>x").session(id));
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
        api.registerProvider(provider("lifetime_s:"), RegistrationScope.SERVER);
        ServerPubSubManager.subscribe(player, "lifetime_script:a");
        assertEquals(0, ServerPubSubManager.subscriberMapSize());
        assertNotNull(UiProviders.provide("lifetime_s:1"));

        EnderFrameServerState.clearAll();
        assertNull(UiProviders.provide("lifetime_s:1"));
        ServerPubSubManager.subscribe(player, "lifetime_script:a");
        assertEquals(1, ServerPubSubManager.subscriberMapSize());

        api.addSubscriptionCheck(check);
        api.addSubscriptionCheck(check); // 2 度登録しても 1 度外せば消える
        api.removeSubscriptionCheck(check);
        ServerPubSubManager.subscribe(player, "lifetime_script:b");
        assertEquals(2, ServerPubSubManager.subscriberMapSize());
    }

    @Test
    @DisplayName("サーバーが止まった後も、登録した UI の提供元が残り、状態は空と数える")
    void providersSurviveTheServer() {
        UiProvider provider = provider("lifetime_p:");
        api.registerProvider(provider);
        try {
            EnderFrameServerState.clearAll();
            assertNotNull(UiProviders.provide("lifetime_p:1"), "2 つ目のワールドで提供元が消えている");
            UIStateManager.close("lifetime_p:1");
            assertTrue(EnderFrameServerState.isEmpty(), "MOD の登録は後片付けの対象に数えない: " + EnderFrameServerState.describeState());
        } finally {
            api.unregisterProvider(provider);
        }
        assertNull(UiProviders.provide("lifetime_p:1"));
    }
}
