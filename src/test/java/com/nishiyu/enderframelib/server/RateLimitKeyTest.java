package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** クライアントが決める値（セッション ID・チャンネル・購読の内容）を変えても、回数の制限を抜けられないこと（EF1-12）。 */
class RateLimitKeyTest {

    private static final long T0 = 1_000_000L;
    private static final String PAGE = "<input id='name' oninput='server:name'><button id='go' onclick='server:go'>Go</button>";

    private final EnderFrameAPI api = new EnderFrameAPIImpl();
    /** メニューに届いた操作（{@code 名前=値}）。 */
    private final List<String> got = new ArrayList<>();
    private ServerPlayer player;

    private final class Menu extends AbstractContainerMenu implements WebActionReceiver {
        private Menu() {
            super(null, 0);
        }

        @Override
        public ItemStack quickMoveStack(Player p, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player p) {
            return true;
        }

        @Override
        public void onWebServerAction(ServerPlayer p, String action, String value, CompoundTag payload) {
            got.add(action + "=" + value);
        }
    }

    @BeforeEach
    void open() {
        EnderFrameServerState.clearAll();
        player = TestServerPlayerHelper.createMockPlayer("Alice");
        player.containerMenu = new Menu();
    }

    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    private void event(String sessionId, String element, String event, String action, String value, long now) {
        CompoundTag tag = new CompoundTag();
        tag.putString("ElementId", element);
        tag.putString("EventName", event);
        tag.putString("ActionName", action);
        tag.putString("Value", value);
        ServerPayloadHandler.webAction(player, new WebActionC2SPacket(sessionId, "ui_event", tag), now);
    }

    private void click(String sessionId, long now) {
        event(sessionId, "go", "onclick", "server:go", "", now);
    }

    private void page(String sessionId) {
        api.getOrCreateSession(sessionId, 100, 100).loadHtml(PAGE);
    }

    private void subscribeAr(boolean wanted, double radius, long now) {
        ServerPayloadHandler.subscribe(player, new SubscribeC2SPacket("", false, wanted, wanted, radius, "living", List.of(), List.of()), now);
    }

    @Test
    @DisplayName("無いセッションの ID を回しても、届く回数は ID が 1 つのときと同じ")
    void rotatingUnknownIdsDoesNotHelp() {
        for (int i = 0; i < 5000; i++) click("nowhere_" + i % 64, T0);
        assertEquals(34, got.size());
    }

    @Test
    @DisplayName("在るセッションの ID を回しても、画面 3 枚ぶんの合計で止まる")
    void rotatingKnownIdsIsCappedInTotal() {
        for (int i = 0; i < 100; i++) page("known_" + i);
        for (int i = 0; i < 5000; i++) click("known_" + i % 100, T0);
        assertEquals(3 * 34, got.size());
        got.clear();
        for (int i = 0; i < 5000; i++) click("known_" + i % 100, T0 + 1 + i / 5); // 1 秒に 5,000 回
        assertTrue(got.size() <= 3 * 1000 / 30 + 1, "長い平均 " + got.size());
    }

    @Test
    @DisplayName("画面を 2 枚とテンプレートの画面を同時に使っても、1 つも捨てない")
    void ordinaryScreensUsedTogetherLoseNothing() {
        page("left");
        page("right");
        List<String> state = new ArrayList<>();
        var ui = UIStateManager.createState("mymod:form", "inst:form");
        ui.addViewer(player);
        ui.onAction("send", (p, payload) -> state.add("send"));
        for (int i = 0; i < 30; i++) {
            click("left", T0);
            click("right", T0);
            ServerPayloadHandler.uiAction(player, new UiActionC2SPacket("inst:form", "send", new CompoundTag()), T0);
        }
        assertEquals(60, got.size());
        assertEquals(30, state.size());
        assertEquals(0, PlayerRateLimiter.droppedCount());
    }

    @Test
    @DisplayName("制限を超えた値は、ID を知らない画面どうしでも混ざらず、それぞれの最後の値が届く")
    void waitingValuesOfDifferentUnknownScreensStayApart() {
        for (int i = 0; i < 100; i++) {
            event("client_a", "name", "oninput", "server:name", "a" + i, T0);
            event("client_b", "name", "oninput", "server:name", "b" + i, T0);
        }
        PlayerRateLimiter.runWaiting(T0 + 5_000);
        assertEquals(List.of("name=a99", "name=b99"), got.subList(got.size() - 2, got.size()));
    }

    @Test
    @DisplayName("取得の要求も、ID を回して増やせない")
    void rotatingIdsDoesNotHelpFetches() {
        List<String> fetched = new ArrayList<>();
        api.registerProvider(new WebSessionProvider() {
            @Override
            public boolean matchesSession(String sessionId) {
                return true;
            }

            @Override
            public WebSessionHandle getSessionForClient(String sessionId) {
                return null;
            }

            @Override
            public void onFetchRequest(ServerPlayer p, String sessionId, String requestId, String endpoint, String json) {
                fetched.add(sessionId);
            }
        }, RegistrationScope.SERVER);
        for (int i = 0; i < 50; i++) page("known_" + i);
        for (int i = 0; i < 2000; i++) {
            ServerPayloadHandler.webAction(player, new WebActionC2SPacket("nowhere_" + i % 50, "fetch", new CompoundTag()), T0);
        }
        assertEquals(25, fetched.size());
        for (int i = 0; i < 2000; i++) {
            ServerPayloadHandler.webAction(player, new WebActionC2SPacket("known_" + i % 50, "fetch", new CompoundTag()), T0);
        }
        assertEquals(3 * 25, fetched.size());
    }

    @Test
    @DisplayName("画面の多いワールドに入った瞬間の同期は全て通り、その直後のクリックも捨てない。ID を回す連打は止まる")
    void syncsAreCappedButAWorldFullOfScreensLoads() {
        for (int i = 0; i < 64; i++) page("wall_" + i);
        for (int i = 0; i < 64; i++) sync("wall_" + i, T0);
        click("wall_0", T0);
        assertEquals(0, PlayerRateLimiter.droppedCount());
        assertEquals(1, got.size());
        assertEquals(64, WebSessionManager.viewerMapSize());

        for (int i = 0; i < 5000; i++) sync("nowhere_" + i, T0 + i / 5); // 1 秒に 5,000 回
        assertTrue(5000 - PlayerRateLimiter.droppedCount() <= 1000 / 30 + 1, "受けた数 " + (5000 - PlayerRateLimiter.droppedCount()));
    }

    private void sync(String sessionId, long now) {
        ServerPayloadHandler.webAction(player, new WebActionC2SPacket(sessionId, "request_sync", new CompoundTag()), now);
    }

    @Test
    @DisplayName("チャンネルの名前を回す購読は止まり、上限いっぱいの 64 チャンネルを使う頁は全て購読できる")
    void subscriptionsAreCappedButAFullPageSubscribes() {
        for (int i = 0; i < 64; i++) ServerPayloadHandler.subscribe(player, new SubscribeC2SPacket("page:" + i), T0);
        assertEquals(64, ServerPubSubManager.subscriberMapSize());
        assertEquals(0, PlayerRateLimiter.droppedCount());

        int[] asked = {0};
        api.addSubscriptionCheck((p, channel) -> {
            asked[0]++;
            return false;
        }, RegistrationScope.SERVER);
        for (int i = 0; i < 5000; i++) ServerPayloadHandler.subscribe(player, new SubscribeC2SPacket("spam:" + i), T0);
        assertEquals(64, asked[0]);
    }

    @Test
    @DisplayName("追跡表示の購読は、内容を変え続けても 1 拍に 1 回で、最後の内容は必ず届く")
    void theLastArSubscriptionAlwaysArrives() {
        subscribeAr(true, 20, T0);
        assertEquals(1, ServerTargetSyncHandler.subscriptionCount());
        for (int i = 21; i <= 60; i++) subscribeAr(true, i, T0);
        subscribeAr(false, 0, T0); // 最後は、HUD を閉じて購読をやめる
        assertEquals(1, ServerTargetSyncHandler.subscriptionCount(), "続けては受けない");
        PlayerRateLimiter.runWaiting(T0 + 100);
        assertEquals(0, ServerTargetSyncHandler.subscriptionCount(), "最後の内容が届いていない");
    }

    @Test
    @DisplayName("形の違う ID とチャンネルは、覚えずに捨てる")
    void malformedKeysAreNotRemembered() {
        sync("x".repeat(5000), T0);
        ServerPayloadHandler.subscribe(player, new SubscribeC2SPacket("bad channel ".repeat(500)), T0);
        assertEquals(0, PlayerRateLimiter.trackedPlayerCount());
    }
}
