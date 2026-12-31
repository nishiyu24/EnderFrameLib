package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

/** クライアントが見終わったと知らせると、その人だけが閲覧者から外れる（EF2-3）。 */
class StopViewingTest {
    private static final String ID = "stop_viewing:1";

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final ServerPlayer bob = TestServerPlayerHelper.createMockPlayer("Bob");
    private UIStateImpl state;
    private SentPackets sent;

    @BeforeEach
    void open() {
        EnderFrameServerState.clearAll();
        state = UIStateManager.getOrCreatePage(ID);
        state.loadHtml("<p>x</p>");
        sent = SentPackets.of(state);
    }

    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    /** {@code player} が最後に受け取った番号を添えて、見終わったと知らせる。 */
    private void stop(ServerPlayer player) {
        UIStateManager.stopViewing(player, ID, lastSync(player));
    }

    private int lastSync(ServerPlayer player) {
        return sent.pagesTo(player).isEmpty() ? 0 : sent.pagesTo(player).getLast().sync();
    }

    @Test
    @DisplayName("閉じた知らせが、開き直したページと行き違ったら外さない")
    void aNoticeSentBeforeThePageWasOpenedAgainIsIgnored() {
        state.setPersonal(alice);
        state.show(alice, UiPlacement.SCREEN);
        int before = lastSync(alice);
        state.show(alice, UiPlacement.SCREEN);
        UIStateManager.stopViewing(alice, ID, before);
        assertTrue(state.isViewer(alice));
        stop(alice);
        assertFalse(state.isViewer(alice));
    }

    @Test
    @DisplayName("本人専用のページは、本人が閉じたら捨てる")
    void aPersonalPageIsClosedWithItsOnlyViewer() {
        state.setPersonal(alice);
        state.show(alice, UiPlacement.SCREEN);
        UIStateManager.stopViewing(bob, ID, lastSync(alice));
        assertFalse(state.isClosed(), "ほかの人の知らせでは捨てない");
        stop(alice);
        assertTrue(state.isClosed());
        assertNull(UIStateManager.find(ID));
    }

    @Test
    @DisplayName("見せるのをやめた人は、閲覧者から外れて画面が閉じる。ほかの人はそのまま")
    void hidingAPageRemovesTheViewer() {
        for (ServerPlayer player : new ServerPlayer[] {alice, bob}) state.show(player, UiPlacement.SCREEN);
        sent.clear();
        state.hideFrom(alice);
        assertEquals(Set.of(bob), state.viewers());
        assertTrue(sent.deltasTo(alice).getFirst().closed());
        assertEquals(0, sent.to(bob).size());
    }

    @Test
    @DisplayName("知らせた人だけが外れ、以後の更新はその人へ届かない")
    void onlyTheSenderIsRemoved() {
        state.show(alice, UiPlacement.SCREEN);
        state.show(bob, UiPlacement.SCREEN);
        stop(alice);
        assertEquals(Set.of(bob), state.viewers());
        state.set("x", 1).flush();
        assertEquals(0, sent.deltasTo(alice).size());
        assertEquals(1, sent.deltasTo(bob).size());
        stop(bob);
        assertTrue(state.viewers().isEmpty());
        assertFalse(state.isClosed(), "共有のページは、見る人がいなくなっても残る");
    }

    @Test
    @DisplayName("知らない ID を送っても、提供元に作らせない")
    void unknownIdsAskNoProvider() {
        int[] asked = {0};
        UiProviders.add(new UiProvider() {
            @Override
            public boolean matches(String id) {
                asked[0]++;
                return true;
            }

            @Override
            public UIState provide(String id) {
                asked[0]++;
                return null;
            }
        }, RegistrationScope.SERVER);
        for (int i = 0; i < 100; i++) UIStateManager.stopViewing(alice, "unknown:" + i, 1);
        assertEquals(0, asked[0]);
    }
}
