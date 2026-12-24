package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 提供元の {@code allowsPlayer} が、閲覧・値の書き込み・操作・取得の全てを止めること（EF1-11）。ブロックへの操作は GameTest の ScreenReachGameTest。 */
class SessionProviderAccessTest {

    private static final String ID = "guarded:1";

    private final EnderFrameAPI api = new EnderFrameAPIImpl();
    private final List<String> got = new ArrayList<>();
    private ServerPlayer alice;
    private ServerPlayer mallory;
    private WebSession session;

    /** {@code guarded:} のセッションの提供元。届いた操作と取得を {@code name} つきで {@link #got} に残す。 */
    private final class Guard implements WebSessionProvider {
        private final String name;
        private final BiPredicate<ServerPlayer, String> allows;

        private Guard(String name, BiPredicate<ServerPlayer, String> allows) {
            this.name = name;
            this.allows = allows;
        }

        @Override
        public boolean matchesSession(String sessionId) {
            return sessionId.startsWith("guarded:");
        }

        @Override
        public WebSessionHandle getSessionForClient(String sessionId) {
            return WebSessionManager.findStandaloneSession(sessionId);
        }

        @Override
        public boolean allowsPlayer(ServerPlayer player, String sessionId) {
            return allows.test(player, sessionId);
        }

        @Override
        public void onFetchRequest(ServerPlayer player, String sessionId, String requestId, String endpoint, String jsonPayload) {
            got.add(name + " fetch");
        }

        @Override
        public void onClientEvent(ServerPlayer player, String sessionId, String elementId, String eventName, String actionName, String payload) {
            got.add(name + " " + eventName);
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
            got.add("menu " + payload.getString("EventName"));
        }
    }

    @BeforeEach
    void open() {
        EnderFrameServerState.clearAll();
        alice = TestServerPlayerHelper.createMockPlayer("Alice");
        mallory = TestServerPlayerHelper.createMockPlayer("Mallory");
        alice.containerMenu = new Menu();
        mallory.containerMenu = new Menu();
        session = (WebSession) api.getOrCreateSession(ID, 100, 100);
        session.loadHtml("<input id='name' value='old' oninput='server:name'><button id='go' onclick='server:go'>Go</button>");
    }

    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    private void guard(String name, BiPredicate<ServerPlayer, String> allows) {
        api.registerProvider(new Guard(name, allows), RegistrationScope.SERVER);
    }

    private String value() {
        return session.getDocument().getElementById("name").getAttribute("value");
    }

    /** クライアントから届きうる 4 つの要求を全て送る。 */
    private void useEverything(ServerPlayer player) {
        WebSessionManager.handleSyncRequest(player, ID);
        WebSessionManager.handleClientEvent(player, ID, "name", "oninput", "server:name", "new");
        WebSessionManager.handleClientEvent(player, ID, "go", "onclick", "server:go", "");
        WebSessionManager.handleFetchRequest(player, ID, "r1", "/data", "{}");
    }

    private void assertUntouched() {
        assertFalse(session.hasViewers(), "閲覧者になった");
        assertEquals("old", value(), "サーバーの文書の値が書き換わった");
        assertEquals(List.of(), got, "メニューか提供元に届いた");
    }

    @Test
    @DisplayName("断られた人は、見ることも、値を書くことも、操作することもできない")
    void aRefusedPlayerNeitherViewsNorWrites() {
        guard("p", (player, id) -> player == alice);
        useEverything(mallory);
        assertUntouched();
    }

    @Test
    @DisplayName("許された人の要求は、今までどおり全て届く")
    void anAllowedPlayerIsNotAffected() {
        guard("p", (player, id) -> player == alice);
        useEverything(alice);
        assertEquals(java.util.Set.of(alice), session.viewers());
        assertEquals("new", value());
        assertEquals(List.of("menu oninput", "p oninput", "menu onclick", "p onclick", "p fetch"), got);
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
    @DisplayName("サーバーが見せると決めても、提供元が断れば見せず、招いたことにもしない")
    void theServerCannotShowWhatTheProviderRefuses() {
        guard("p", (player, id) -> player == alice);
        assertFalse(WebSessionManager.forceSyncToPlayer(mallory, ID), "false でないと、呼び手が空の画面を開く");
        assertFalse(session.hasViewers());
        assertFalse(session.isInvited(mallory));

        assertTrue(WebSessionManager.forceSyncToPlayer(alice, ID));
        assertTrue(session.isInvited(alice));
    }

    @Test
    @DisplayName("受け持たない ID については、断る提供元に聞かない")
    void otherSessionsAreNotAsked() {
        guard("p", (player, id) -> false);
        WebSession other = (WebSession) api.getOrCreateSession("free:1", 100, 100);
        other.loadHtml("<p>free");
        WebSessionManager.handleSyncRequest(mallory, "free:1");
        assertTrue(other.hasViewers());
    }
}
