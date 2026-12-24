package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.server.state.TestBlockEntityHelper;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** ワールドの画面に映っているセッションを、誰に見せるか（EF2-7）。距離そのものは GameTest の ScreenReachGameTest。 */
class PlacedSessionAccessTest {

    private static final String ID = "screen_minecraft_overworld_1_2_3";

    private final ServerPlayer stranger = TestServerPlayerHelper.createMockPlayer("Stranger"); // どのワールドにもいない
    private final BlockEntity screen = TestBlockEntityHelper.createMockScreen(new BlockPos(1, 2, 3), ID);
    private WebSession session;

    @BeforeEach
    void load() {
        EnderFrameServerState.init();
        EnderFrameServerState.clearAll();
        session = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        session.loadHtml("<p>secret</p>");
        PlacedScreens.refresh(screen);
    }

    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    @Test
    @DisplayName("近くにいない人の同期の要求は断り、サーバーが見せた人には許す（ログアウトまで）")
    void onlyInvitedPlayersSeeAPlacedSessionFromAfar() {
        WebSessionManager.handleSyncRequest(stranger, ID);
        assertFalse(session.hasViewers(), "ID を知っているだけでは見られない");

        WebSessionManager.forceSyncToPlayer(stranger, ID);
        assertTrue(session.hasViewers());
        session.removeViewer(stranger);
        WebSessionManager.handleSyncRequest(stranger, ID);
        assertTrue(session.hasViewers(), "見せた人は、後から取り直せる");

        EnderFrameServerState.onPlayerLogout(stranger);
        WebSessionManager.handleSyncRequest(stranger, ID);
        assertFalse(session.hasViewers(), "ログアウトで取り消す");
    }

    @Test
    @DisplayName("画面が無くなれば、場所に縛られないセッションに戻る")
    void aRemovedScreenNoLongerRestrictsItsSession() {
        com.nishiyu.enderframelib.api.EnderFrameAPI.get().discardSurface(screen);
        assertFalse(PlacedScreens.isPlaced(ID));
        WebSessionManager.handleSyncRequest(stranger, ID);
        assertTrue(session.hasViewers());
    }
}
