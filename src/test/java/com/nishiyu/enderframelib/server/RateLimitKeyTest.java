package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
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

/** クライアントが決める値（UI の ID・チャンネル・購読の内容）を変えても、回数の制限を抜けられないこと（EF1-12）。 */
class RateLimitKeyTest {

    private static final long T0 = 1_000_000L;
    private static final String PAGE = "<input id='name' oninput='server:name'><button id='go' onclick='server:go'>Go</button>";

    private final EnderFrameAPI api = new EnderFrameAPIImpl(NoCommands.none());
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
        ServerPayloadHandler.uiAction(player, new UiActionC2SPacket(sessionId, action, element, event, value), now);
    }

    private void click(String sessionId, long now) {
        event(sessionId, "go", "onclick", "go", "", now);
    }

    private void page(String sessionId) {
        UIStateManager.getOrCreatePage(sessionId).loadHtml(PAGE).setPublic(true);
    }

    private void watch(double radius, long now) {
        ServerPayloadHandler.watchEntities(player, radius == 0 ? WatchEntitiesC2SPacket.NOTHING : new WatchEntitiesC2SPacket(List.of(),
                List.of(new EntitiesAround(TrackedKind.LIVING, radius, List.of("Health")))), now);
    }

    @Test
    @DisplayName("無い UI の ID を回しても、届く回数は ID が 1 つのときと同じ")
    void rotatingUnknownIdsDoesNotHelp() {
        for (int i = 0; i < 5000; i++) click("nowhere_" + i % 64, T0);
        assertEquals(34, got.size());
    }

    @Test
    @DisplayName("在る UI の ID を回しても、画面 3 枚ぶんの合計で止まる")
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
            ServerPayloadHandler.uiAction(player, new UiActionC2SPacket("inst:form", "send", "", "onclick", ""), T0);
        }
        assertEquals(60, got.size());
        assertEquals(30, state.size());
        assertEquals(0, PlayerRateLimiter.droppedCount());
    }

    @Test
    @DisplayName("制限を超えた値は、ID を知らない画面どうしでも混ざらず、それぞれの最後の値が届く")
    void waitingValuesOfDifferentUnknownScreensStayApart() {
        for (int i = 0; i < 100; i++) {
            event("client_a", "name", "oninput", "name", "a" + i, T0);
            event("client_b", "name", "oninput", "name", "b" + i, T0);
        }
        PlayerRateLimiter.runWaiting(T0 + 5_000);
        assertEquals(List.of("name=a99", "name=b99"), got.subList(got.size() - 2, got.size()));
    }

    @Test
    @DisplayName("画面の多いワールドに入った瞬間の同期は全て通り、その直後のクリックも捨てない。ID を回す連打は止まる")
    void syncsAreCappedButAWorldFullOfScreensLoads() {
        for (int i = 0; i < 64; i++) page("wall_" + i);
        for (int i = 0; i < 64; i++) sync("wall_" + i, T0);
        click("wall_0", T0);
        assertEquals(0, PlayerRateLimiter.droppedCount());
        assertEquals(1, got.size());
        assertEquals(64, UIStateManager.viewerCount());

        for (int i = 0; i < 5000; i++) sync("nowhere_" + i, T0 + i / 5); // 1 秒に 5,000 回
        assertTrue(5000 - PlayerRateLimiter.droppedCount() <= 1000 / 30 + 1, "受けた数 " + (5000 - PlayerRateLimiter.droppedCount()));
    }

    private void sync(String sessionId, long now) {
        ServerPayloadHandler.requestUi(player, new RequestUiC2SPacket(sessionId), now);
    }

    @Test
    @DisplayName("チャンネルの名前を回す購読は止まり、上限いっぱいの 64 チャンネルを使うページは全て購読できる")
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
    @DisplayName("エンティティの値の頼みは、内容を変え続けても 間隔ごとに 1 回で、最後の内容は必ず届く")
    void theLastWatchAlwaysArrives() {
        watch(20, T0);
        assertEquals(1, ServerTargetSyncHandler.watchCount());
        for (int i = 21; i <= 60; i++) watch(i, T0);
        watch(0, T0); // 最後は、HUD を閉じて頼みをやめる
        assertEquals(1, ServerTargetSyncHandler.watchCount(), "続けては受けない");
        PlayerRateLimiter.runWaiting(T0 + 100);
        assertEquals(0, ServerTargetSyncHandler.watchCount(), "最後の内容が届いていない");
    }

    @Test
    @DisplayName("形の違う ID とチャンネルは、覚えずに捨てる")
    void malformedKeysAreNotRemembered() {
        sync("x".repeat(5000), T0);
        ServerPayloadHandler.subscribe(player, new SubscribeC2SPacket("bad channel ".repeat(500)), T0);
        assertEquals(0, PlayerRateLimiter.trackedPlayerCount());
    }
}
