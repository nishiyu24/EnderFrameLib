package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestBlockEntityHelper;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * クライアントの頼みと操作を、だれに許すか（EF1-11・EF2-7・EF8-2）。距離とブロックへの操作は、本物のワールドで GameTest の
 * ScreenReachGameTest が見る。
 */
class UiAccessTest {

    private static final String ID = "guarded:1";
    private static final String PAGE = "<input id='name' oninput='server:name'><button id='go' onclick='server:go'>Go</button>";
    private static final String PLACED = "screen_minecraft_overworld_1_2_3";

    private final EnderFrameAPI api = new EnderFrameAPIImpl(NoCommands.none());
    private final List<String> got = new ArrayList<>();
    private ServerPlayer alice;
    private ServerPlayer mallory;
    private UIStateImpl page;

    /** {@code guarded:} の UI の提供元。届いた操作を {@code name} つきで {@link #got} に残す。 */
    private final class Guard implements UiProvider {
        private final String name;
        private final BiPredicate<ServerPlayer, String> allows;

        private Guard(String name, BiPredicate<ServerPlayer, String> allows) {
            this.name = name;
            this.allows = allows;
        }

        @Override
        public boolean matches(String id) {
            return id.startsWith("guarded:");
        }

        @Override
        public boolean allowsPlayer(ServerPlayer player, String id) {
            return allows.test(player, id);
        }

        @Override
        public void onAction(ServerPlayer player, String id, String action, String value, CompoundTag payload) {
            got.add(name + " " + action + "=" + value);
        }
    }

    /** 開いているメニュー。届いた操作を {@link #got} に残す。 */
    private final class Menu extends AbstractContainerMenu implements WebActionReceiver {
        private Menu() {
            super(null, 0);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void onWebServerAction(ServerPlayer player, String action, String value, CompoundTag payload) {
            got.add("menu " + action + "=" + value);
        }
    }

    @BeforeEach
    void open() {
        EnderFrameServerState.init(new com.nishiyu.enderframelib.loader.ServerEvents(), NoCommands.none());
        EnderFrameServerState.clearAll();
        alice = TestServerPlayerHelper.createMockPlayer("Alice");
        mallory = TestServerPlayerHelper.createMockPlayer("Mallory");
        alice.containerMenu = new Menu();
        mallory.containerMenu = new Menu();
        page = page(ID);
    }

    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    private static UIStateImpl page(String id) {
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        state.loadHtml(PAGE);
        return state;
    }

    private void guard(String name, BiPredicate<ServerPlayer, String> allows) {
        api.registerProvider(new Guard(name, allows), RegistrationScope.SERVER);
    }

    private static boolean act(ServerPlayer player, String id, String action, String value) {
        return UiRequests.act(player, new UiActionC2SPacket(id, action, "go", "onclick", value));
    }

    /** クライアントから届きうる要求を全て送る。 */
    private void useEverything(ServerPlayer player) {
        UiRequests.request(player, ID);
        act(player, ID, "name", "new");
        act(player, ID, "go", "");
    }

    private void assertUntouched() {
        assertTrue(page.viewers().isEmpty(), "閲覧者になった");
        assertEquals(List.of(), got, "メニューか提供元に届いた");
    }

    // ------------------------------------------------------------------ 提供元の許可（EF1-11）

    @Test
    @DisplayName("断られた人は、見ることも操作することもできない")
    void aRefusedPlayerNeitherViewsNorActs() {
        guard("p", (player, id) -> player == alice);
        useEverything(mallory);
        assertUntouched();
    }

    @Test
    @DisplayName("許された人の要求は、全て届く")
    void anAllowedPlayerIsNotAffected() {
        guard("p", (player, id) -> player == alice);
        useEverything(alice);
        assertEquals(Set.of(alice), page.viewers());
        assertEquals(List.of("menu name=new", "p name=new", "menu go=", "p go="), got);
    }

    @Test
    @DisplayName("同じ ID を受け持つ提供元が複数あれば、登録の順に依らず、1 つでも断れば通さない")
    void everyResponsibleProviderMustAllow() {
        guard("open", (player, id) -> true);
        guard("strict", (player, id) -> player == alice);
        useEverything(mallory);
        assertUntouched();
    }

    @Test
    @DisplayName("提供元が例外を投げたら断る")
    void aThrowingProviderRefuses() {
        guard("broken", (player, id) -> {
            throw new IllegalStateException("broken on purpose");
        });
        useEverything(mallory);
        assertUntouched();
    }

    @Test
    @DisplayName("サーバーが見せると決めても、提供元が断れば見せない。その人が開こうとしても、ほかの人のページは替わらない")
    void theServerCannotShowWhatTheProviderRefuses() {
        guard("p", (player, id) -> player == alice);
        SentPackets sent = SentPackets.of(page);
        assertTrue(page.show(alice, UiPlacement.SCREEN));
        sent.clear();

        assertFalse(page.show(mallory, UiPlacement.SCREEN), "false でないと、呼び手が空の画面を開く");
        assertNull(api.open(mallory, Ui.html("<p>mine now</p>").session(ID)));
        UIStateManager.tickAll();
        assertEquals(0, sent.count());
        assertEquals(Set.of(alice), page.viewers());
    }

    @Test
    @DisplayName("受け持たない ID については、断る提供元に聞かない")
    void otherPagesAreNotAsked() {
        guard("p", (player, id) -> false);
        UIStateImpl other = page("free:1");
        UiRequests.request(mallory, "free:1");
        assertEquals(Set.of(mallory), other.viewers());
    }

    // ------------------------------------------------------------------ 本人専用・テンプレート

    @Test
    @DisplayName("本人専用のページは、ID を知っていてもほかの人は見られず、操作もできない")
    void aPersonalPageBelongsToItsOwner() {
        page.setPersonal(alice);
        useEverything(mallory);
        assertUntouched();
        useEverything(alice);
        assertEquals(Set.of(alice), page.viewers());
    }

    /** テンプレートの状態は、以前はそもそも要求できなかった。1 つの受け口にまとめても、ID を言い当てて機械の中身を見られない。 */
    @Test
    @DisplayName("テンプレートの状態は、サーバーが見せた人だけが取り直せる")
    void aTemplateStateIsOnlyForItsViewers() {
        UIStateImpl machine = (UIStateImpl) UIStateManager.createState("mymod:crusher", "block:minecraft:overworld/1,2,3");
        SentPackets sent = SentPackets.of(machine);
        machine.set("owner", "alice").onAction("eject", (player, payload) -> got.add("eject"));
        UiRequests.request(mallory, machine.instanceId());
        assertFalse(act(mallory, machine.instanceId(), "eject", ""));
        assertTrue(machine.viewers().isEmpty());
        assertEquals(0, sent.count());

        machine.addViewer(alice);
        UiRequests.request(alice, machine.instanceId());
        assertEquals(2, sent.pagesTo(alice).size(), "開いた分と、取り直した分");
        assertTrue(act(alice, machine.instanceId(), "eject", ""));
        assertEquals(List.of("eject"), got, "handler が受けた動作は、メニューへ重ねて渡さない");
    }

    // ------------------------------------------------------------------ ワールドの画面に映っているページ（EF2-7）

    @Test
    @DisplayName("近くにいない人の要求は断り、サーバーが見せた人には許す（ログアウトまで）")
    void onlyInvitedPlayersSeeAPlacedPageFromAfar() {
        BlockEntity screen = TestBlockEntityHelper.createMockScreen(new BlockPos(1, 2, 3), PLACED);
        UIStateImpl placed = page(PLACED);
        PlacedScreens.refresh(screen);
        UiRequests.request(mallory, PLACED); // どのワールドにもいない
        assertFalse(act(mallory, PLACED, "go", ""));
        assertTrue(placed.viewers().isEmpty(), "ID を知っているだけでは見られない");

        placed.show(mallory, UiPlacement.SCREEN);
        placed.removeViewer(mallory);
        UiRequests.request(mallory, PLACED);
        assertEquals(Set.of(mallory), placed.viewers(), "見せた人は、後から取り直せる");

        EnderFrameServerState.onPlayerLogout(mallory);
        UiRequests.request(mallory, PLACED);
        assertTrue(placed.viewers().isEmpty(), "ログアウトで取り消す");
    }

    @Test
    @DisplayName("画面が無くなれば、場所に縛られないページに戻る")
    void aRemovedScreenNoLongerRestrictsItsPage() {
        BlockEntity screen = TestBlockEntityHelper.createMockScreen(new BlockPos(1, 2, 3), PLACED);
        page(PLACED);
        PlacedScreens.refresh(screen);
        api.discardSurface(screen);
        assertFalse(PlacedScreens.isPlaced(PLACED));
        UIStateImpl again = page(PLACED);
        UiRequests.request(mallory, PLACED);
        assertEquals(Set.of(mallory), again.viewers());
    }

    // ------------------------------------------------------------------ 届く値

    @Test
    @DisplayName("ページに無い動作・形の違う動作の名前・長すぎる値は、だれにも渡さない")
    void malformedActionsReachNobody() {
        guard("p", (player, id) -> true);
        assertFalse(act(alice, ID, "drop_database", ""), "ページに無い");
        assertFalse(act(alice, ID, "go:1", ""), "分けていない字句");
        assertFalse(act(alice, ID, "", ""));
        assertFalse(act(alice, ID, "go", "x".repeat(5000)));
        assertFalse(UiRequests.act(alice, new UiActionC2SPacket(ID, "go", "e".repeat(100), "onclick", "")));
        assertEquals(List.of(), got);
    }

    @Test
    @DisplayName("受け手の 1 つが失敗しても、残りの受け手には届く")
    void oneFailingReceiverDoesNotStopTheOthers() {
        guard("p", (player, id) -> true);
        alice.containerMenu = new FailingMenu();
        assertTrue(act(alice, ID, "go", "1"));
        assertEquals(List.of("p go=1"), got);
    }

    private static final class FailingMenu extends AbstractContainerMenu implements WebActionReceiver {
        private FailingMenu() {
            super(null, 0);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void onWebServerAction(ServerPlayer player, String action, String value, CompoundTag payload) {
            throw new IllegalStateException("broken on purpose");
        }
    }
}
