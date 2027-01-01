package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーの状態とクライアントのページをつなぎ、見終わったページが、どちらの側にも残らないことを見る（EF2-3・EF2-9・EF2-15）。 */
class ViewersLeaveTest {
    private static final String ID = "viewers_leave:page", TEMPLATE = "mymod:viewers_leave";

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final HiddenScreens ticks = new HiddenScreens();
    private double now;

    @BeforeEach
    void connect() {
        EnderFrameServerState.clearAll();
        ServerLink.use(packet -> { if (packet instanceof StopViewingC2SPacket stop) UIStateManager.stopViewing(alice, stop.instanceId(), stop.sync()); });
        ClientTemplateManager.registerTemplate(TEMPLATE, "<p id=n>{{n}}</p>");
    }

    @AfterEach
    void disconnect() {
        ClientWebManager.clearSession(ID);
        PageRequests.clear();
        WebHudRenderer.leaveWorld();
        ServerLink.use(null);
        ClientTemplateManager.clearCache();
        EnderFrameServerState.clearAll();
    }

    /** サーバーが {@code state} を見せ、クライアントにページが届く。 */
    private void show(UIState state, UiPlacement placement) {
        UIStateImpl server = (UIStateImpl) state;
        server.setPacketSender((player, packet) -> FromServer.receive(packet));
        server.show(alice, placement);
        server.flush();
        assertNotNull(ClientWebManager.getSession(ID));
        assertEquals(1, state.viewers().size());
    }

    private static UIState page() {
        UIStateImpl page = UIStateManager.getOrCreatePage(ID);
        page.loadHtml("<p>x</p>");
        return page;
    }

    /** ページを使った時刻は本物の時計なので、いつもそれより後へ進める（読み込みに何秒掛かっても、同じ答えになる）。 */
    private void pass(double ms) {
        now = Math.max(now, ClientFrameClock.now());
        for (double end = now + ms; now < end; ) ticks.tick(null, now += 500);
    }

    private void gone(UIState state, String when) {
        assertNull(ClientWebManager.getSession(ID), when);
        assertEquals(0, state.viewers().size(), when);
    }

    @Test
    @DisplayName("テンプレートの画面を何度開け閉めしても、ページも見ている人も残らず、次も今の値で開く")
    void aTemplateScreenOpensAndClosesManyTimes() {
        UIState state = UIStateManager.getOrCreateState(TEMPLATE, ID);
        for (int i = 0; i < 20; i++) {
            state.set("n", i);
            show(state, UiPlacement.SCREEN);
            EnderScreenDelegate screen = new EnderScreenDelegate(ID);
            screen.bindScreen();
            SessionContext page = ClientWebManager.getSession(ID);
            SessionTesting.step(page);
            assertEquals(String.valueOf(i), SessionTesting.read(page, () -> page.element("n").getTextContent()));
            screen.closeScreen();
            pass(SessionUse.GRACE_MS + 1000);
            gone(state, i + 1 + " 回目");
        }
    }

    @Test
    @DisplayName("消した HUD は、見ている人から外れ、待っても戻らない")
    void aClearedHudLeavesNoViewer() {
        UIState state = page();
        show(state, UiPlacement.HUD);
        HudList.show(ID, HudOptions.DEFAULT);
        pass(SessionUse.SURFACE_IDLE_MS * 2);
        assertEquals(1, state.viewers().size(), "出ている間は、見えているかを問わない");
        HudList.clearFromServer(ID);
        pass(SessionUse.GRACE_MS + 1000);
        gone(state, "消した後");
        pass(60_000);
        gone(state, "ずっと後");
    }

    @Test
    @DisplayName("見えなくなって長く経ったワールドの面は、見ている人から外れ、また見えたら、同じページを頼み直す")
    void aSurfaceOutOfSightLeavesNoViewer() {
        UIState state = page();
        show(state, UiPlacement.CONTENT); // 面が頼んだページは、こう届く
        SurfaceRenderer.open(ID);
        pass(SessionUse.SURFACE_IDLE_MS / 2);
        assertEquals(1, state.viewers().size(), "目を離しただけ");
        pass(SessionUse.SURFACE_IDLE_MS / 2 + SessionUse.GRACE_MS + 1000);
        gone(state, "放置した後");
        SurfaceRenderer.open(ID);
        show(state, UiPlacement.CONTENT);
        assertEquals(ClientWebManager.getSession(ID), SurfaceRenderer.open(ID));
    }
}
