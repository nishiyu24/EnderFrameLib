package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

/** {@link Ui} の宣言から状態を用意して見せる（EF2-4・EF8-2）。 */
class UiOpenerTest {

    private final EnderFrameAPI api = new EnderFrameAPIImpl(NoCommands.none());
    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final ServerPlayer bob = TestServerPlayerHelper.createMockPlayer("Bob");

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    @Test
    @DisplayName("ID を書かずに開いた HTML は、開いた人だけのもの。値も操作もほかの人と混ざらない")
    void anUnnamedPageIsPersonal() {
        UIState mine = api.open(alice, Ui.html("<p>{{name}}</p>")), theirs = api.open(bob, Ui.html("<p>{{name}}</p>"));
        assertNotSame(mine, theirs);
        mine.set("name", "Alice");
        assertNull(theirs.get("name"));
        assertEquals(Set.of(alice), mine.viewers());

        UIStateManager.removePlayer(alice);
        assertTrue(mine.isClosed(), "ログアウトで捨てる");
        assertFalse(theirs.isClosed());
    }

    @Test
    @DisplayName("その人だけの画面を別のページで開き直すと、前のページの値と操作を引き継がない")
    void openingAnotherPersonalPageStartsOver() {
        UIState first = api.open(alice, Ui.html("<p>one"));
        first.set("secret", 1).onAction("pay", (player, payload) -> {});
        UIState second = api.open(alice, Ui.html("<p>two"));
        assertSame(first, second, "同じ画面を差し替える");
        assertNull(second.get("secret"));
        assertFalse(((UIStateImpl) second).handles("pay"));
    }

    @Test
    @DisplayName("ID を書いて開いた HTML は、同じ ID の全員で 1 つ")
    void aNamedPageIsShared() {
        UIState board = api.open(alice, Ui.html("<p>{{count}}").session("board"));
        assertSame(board, api.open(bob, Ui.html("<p>{{count}}").session("board")));
        assertSame(board, api.findState("board"));
        assertEquals(Set.of(alice, bob), board.viewers());
    }

    /** 大きさを書かずに開き直すと既定の大きさに替わり、置いた画面のページの縦横の比が崩れていた（7H-7D の E-1・E-2）。 */
    @Test
    @DisplayName("共有のページを大きさを書かずに開いても、読み直しても、大きさは変わらない")
    void aSharedPageKeepsItsSize() {
        api.stateOf(Ui.html("<p>x").size(768, 512).session("board"));
        UIStateImpl state = UIStateManager.find("board");
        api.open(alice, Ui.html("<p>y").session("board"));
        assertEquals("768x512", state.describeSize());
        api.open(alice, Ui.html("<p>y").size(320, 200).session("board"));
        assertEquals("320x200", state.describeSize());
    }

    @Test
    @DisplayName("見せずに用意した状態は、見せるまで送らない。HTML には ID が要る")
    void stateOfPreparesWithoutShowing() {
        UIStateImpl state = (UIStateImpl) api.stateOf(Ui.html("<p>x").session("prepared"));
        SentPackets sent = SentPackets.of(state);
        state.set("a", 1).flush();
        assertEquals(0, sent.count());
        api.open(alice, Ui.html("<p>x").session("prepared"));
        assertEquals(1, sent.pagesTo(alice).getFirst().initialState().getInt("a"));
        assertThrows(IllegalArgumentException.class, () -> api.stateOf(Ui.html("<p>x")));
        assertThrows(IllegalArgumentException.class, () -> api.open(alice, Ui.html("<p>x").session("no such id")));
    }

    @Test
    @DisplayName("HUD と画面は、ID を書かなくても別の状態になる")
    void theHudAndTheScreenAreSeparate() {
        UIState screen = api.open(alice, Ui.html("<p>screen")), hud = api.hud(alice, Ui.html("<p>hud"));
        assertNotSame(screen, hud);
        api.clearHud(alice);
        assertNotNull(screen);
        assertFalse(screen.isClosed(), "HUD を消しても、開いている画面はそのまま");
    }
}
