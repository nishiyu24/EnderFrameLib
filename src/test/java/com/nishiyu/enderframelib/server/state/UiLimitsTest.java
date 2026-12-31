package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.config.TestServerSettings;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 運営が決める、サーバーに置いておく UI の数と時間（EF6-3）。 */
class UiLimitsTest {
    private static final String TEMPLATE = "mymod:panel";

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final ServerPlayer bob = TestServerPlayerHelper.createMockPlayer("Bob");

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
        TestServerSettings.defaults();
    }

    private static UIStateImpl page(String id) {
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        state.loadHtml("<p>x");
        return state;
    }

    private static UIStateImpl template(String id) {
        return (UIStateImpl) UIStateManager.getOrCreateState(TEMPLATE, id);
    }

    private static void waitForTheNextMillisecond() {
        long before = System.currentTimeMillis();
        while (System.currentTimeMillis() == before) Thread.onSpinWait();
    }

    @Test
    @DisplayName("共有のページの数と、片付けるまでの時間は、設定で変わる")
    void pagesFollowTheFile() {
        TestServerSettings.write("[pages]\nmaxPages = 16\nidleMinutes = 2");
        for (int i = 0; i < 40; i++) page("many:" + i);
        assertEquals(16, UIStateManager.stateCount());

        long now = System.currentTimeMillis();
        UIStateManager.evictIdlePages(now + 60_000);
        assertEquals(16, UIStateManager.stateCount());
        TestServerSettings.write("[pages]\nidleMinutes = 30"); // 動いている間に替えても、次の片付けから効く
        UIStateManager.evictIdlePages(now + 11 * 60_000);
        assertEquals(16, UIStateManager.stateCount());
        UIStateManager.evictIdlePages(now + 31 * 60_000);
        assertEquals(0, UIStateManager.stateCount());
    }

    @Test
    @DisplayName("その人だけの UI は、多すぎれば古いものから閉じる。今開いたものと、ほかの人のものは残る")
    void personalUisAreBoundedPerPlayer() {
        TestServerSettings.write("[pages]\nmaxPagesPerPlayer = 8");
        UIStateImpl bobs = page(UiIds.personal("own", bob));
        bobs.setPersonal(bob);
        for (int i = 0; i < 20; i++) {
            UIStateImpl own = i % 2 == 0 ? page(UiIds.personal("own" + i, alice)) : template(UiIds.personal("own" + i, alice));
            own.setPersonal(alice);
            assertTrue(own.show(alice, UiPlacement.HUD));
            assertFalse(own.isClosed());
        }
        assertEquals(8 + 1, UIStateManager.stateCount());
        assertNull(UIStateManager.find(UiIds.personal("own11", alice)));
        assertNotNull(UIStateManager.find(UiIds.personal("own12", alice)));
        assertFalse(bobs.isClosed());

        UIStateManager.find(UiIds.personal("own12", alice)).setPersonal(alice); // 開き直しは数を増やさない
        assertEquals(8 + 1, UIStateManager.stateCount());
    }

    @Test
    @DisplayName("ブロックの無いテンプレートの状態は、多すぎれば使っていないものから閉じる。見ている人がいるもの・ブロックのもの・その人だけのものは残る")
    void statesWithoutABlockAreBounded() {
        TestServerSettings.write("[pages]\nmaxTemplateStates = 256");
        UIStateImpl watched = template("keep:watched"), updated = template("keep:updated"), placed = template("keep:placed"), personal = template("keep:own");
        assertTrue(watched.show(alice, UiPlacement.SURFACE));
        personal.setPersonal(bob);
        PlacedScreens.refresh(TestBlockEntityHelper.createMockScreen(new BlockPos(1, 2, 3), "keep:placed"));
        UIStateImpl block = (UIStateImpl) UIStateManager.getOrCreateBlockEntityState(TEMPLATE, TestBlockEntityHelper.createMockBlockEntity(new BlockPos(4, 5, 6)));

        for (int i = 0; i < 250; i++) template("many:" + i);
        assertEquals(255, UIStateManager.stateCount());
        waitForTheNextMillisecond();
        updated.set("count", 1);
        UIStateManager.tickAll();
        for (int i = 250; i < 400; i++) template("many:" + i);

        assertTrue(UIStateManager.stateCount() <= 256 + 2, "残った数 " + UIStateManager.stateCount());
        assertTrue(UIStateManager.stateCount() >= 256 - 16, "要る分より多く閉じた: " + UIStateManager.stateCount());
        assertNull(UIStateManager.find("many:0"));
        assertNotNull(UIStateManager.find("many:399"));
        assertFalse(watched.isClosed() || updated.isClosed() || placed.isClosed() || personal.isClosed() || block.isClosed());
    }

    @Test
    @DisplayName("作り直しでも上限は同じ。既定では、普通の数の状態を閉じない")
    void theDefaultKeepsOrdinaryNumbers() {
        for (int i = 0; i < 1000; i++) UIStateManager.createState(TEMPLATE, "many:" + i);
        assertEquals(1000, UIStateManager.stateCount());
        TestServerSettings.write("[pages]\nmaxTemplateStates = 256");
        UIStateManager.createState(TEMPLATE, "one:more"); // 動いている間に下げた
        assertTrue(UIStateManager.stateCount() <= 256, "残った数 " + UIStateManager.stateCount());
        assertNotNull(UIStateManager.find("one:more"));
    }
}
