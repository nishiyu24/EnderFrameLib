package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.network.UiPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ディメンションの移動と復活で、どの UI が続き、どれが閉じるか（EF2-5）。本物の移動と復活は GameTest の TravelGameTest が見る。 */
class LeavingPlacesTest {

    private static final BlockPos AT = new BlockPos(1, 2, 3);

    private final Level overworld = TestBlockEntityHelper.createMockBlockEntity(Level.OVERWORLD, AT).getLevel();
    private final Level nether = TestBlockEntityHelper.createMockBlockEntity(Level.NETHER, AT).getLevel();
    private ServerPlayer player;
    /** ワールドの画面に映っているページ。1 つは近くにいるから見ているだけ、もう 1 つはサーバーが HUD にも出した。 */
    private UIStateImpl wall, board;
    /** ブロックの状態。 */
    private UIStateImpl machine;

    @BeforeEach
    void setUp() {
        UIStateManager.clearAll();
        PlacedScreens.clearAll();
        player = TestServerPlayerHelper.in(TestServerPlayerHelper.createMockPlayer("Alice"), overworld);
        wall = placed("wall", AT);
        wall.answer(player);
        board = placed("board", AT.above(5));
        assertTrue(board.show(player, UiPlacement.HUD));
        BlockEntity be = TestBlockEntityHelper.createMockBlockEntity(Level.OVERWORLD, AT.above(9));
        machine = (UIStateImpl) UIStateManager.getOrCreateBlockEntityState("test:machine", be);
        assertTrue(machine.show(player, UiPlacement.SURFACE));
    }

    @AfterEach
    void tearDown() {
        UIStateManager.clearAll();
        PlacedScreens.clearAll();
    }

    private static UIStateImpl placed(String id, BlockPos pos) {
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        state.loadHtml("<p>" + id + "</p>");
        PlacedScreens.refresh(TestBlockEntityHelper.createMockScreen(pos, id));
        assertTrue(PlacedScreens.isPlaced(id));
        return state;
    }

    @Test
    void aHudOnAPageThatIsAlsoInTheWorldGoesAlong() {
        UIStateManager.leavePlaces(player);
        assertTrue(board.isViewer(player));
        assertFalse(wall.isViewer(player));
        assertFalse(machine.isViewer(player));
    }

    @Test
    void comingBackInAnotherDimensionLeavesThePlaces() {
        ServerPlayer back = respawnIn(nether);
        assertSame(back, board.viewers().iterator().next(), "閲覧者が、もうワールドにいない前のプレイヤーのまま");
        assertFalse(wall.isViewer(back));
        assertFalse(machine.isViewer(back));
    }

    @Test
    void comingBackInTheSameDimensionKeepsThePages() {
        ServerPlayer back = respawnIn(overworld);
        for (UIStateImpl state : new UIStateImpl[] {wall, board, machine}) {
            assertEquals(1, state.viewers().size(), state.instanceId());
            assertSame(back, state.viewers().iterator().next(), state.instanceId());
        }
    }

    private ServerPlayer respawnIn(Level level) {
        ServerPlayer back = TestServerPlayerHelper.in(TestServerPlayerHelper.createMockPlayer("Alice", player.getUUID()), level);
        UIStateManager.respawned(back);
        return back;
    }
}
