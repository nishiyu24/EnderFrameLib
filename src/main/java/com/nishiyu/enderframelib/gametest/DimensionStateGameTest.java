package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.WebSession;
import com.nishiyu.enderframelib.server.WebSessionManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** オーバーワールドとネザーの同じ座標のブロックが、状態も操作の届け先も分け合わないこと（EF2-6）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class DimensionStateGameTest {

    private static final String TEMPLATE_ID = "enderframelib:dimension_test";

    /** 届いた操作を数えるブロックエンティティ。 */
    private static final class Machine extends BarrelBlockEntity implements WebActionReceiver {
        private int actions;

        private Machine(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        public void onWebServerAction(ServerPlayer player, String action, String value, CompoundTag payload) {
            actions++;
        }
    }

    @GameTest(template = "empty_floor", batch = "dimension_state", timeoutTicks = 100)
    public static void sameCoordinatesInAnotherDimensionAreAnotherMachine(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel nether = overworld.getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "the test server has no nether");
        BlockPos pos = helper.absolutePos(BlockPos.ZERO).atY(100); // ネザーは y=0 から。両方で置ける高さにする
        Machine here = place(overworld, pos);
        Machine there = place(nether, pos);

        EnderFrameAPI api = EnderFrameAPI.get();
        UIState stateHere = api.stateOf(here, TEMPLATE_ID);
        stateHere.set("progress", 0.9);
        UIState stateThere = api.stateOf(there, TEMPLATE_ID);
        helper.assertTrue(stateHere != stateThere, "two dimensions share the state " + stateHere.instanceId());
        helper.assertTrue(stateThere.get("progress") == null, "the nether machine shows the overworld value");
        String idHere = stateHere.instanceId();
        String idThere = stateThere.instanceId();

        // 閲覧（48 ブロック）と操作（12 ブロック）は、その座標でなく、そのディメンションのその座標の近くにいる人だけ
        WebSession sessionHere = session(idHere);
        WebSession sessionThere = session(idThere);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 near = Vec3.atCenterOf(pos);
        player.setPos(near);
        WebSessionManager.forceSyncToPlayer(player, idThere);
        helper.assertFalse(sessionThere.hasViewers(), "a player in the overworld views the nether machine");
        WebSessionManager.forceSyncToPlayer(player, idHere);
        helper.assertTrue(sessionHere.hasViewers(), "a player next to the machine cannot view it");
        click(player, idThere);
        helper.assertTrue(here.actions == 0 && there.actions == 0, "an action crossed the dimensions");
        click(player, idHere);
        helper.assertTrue(here.actions == 1 && there.actions == 0, "the action did not reach the overworld machine only");

        player.setServerLevel(nether);
        click(player, idHere);
        helper.assertTrue(here.actions == 1 && there.actions == 0, "an action from the nether reached the overworld id");
        click(player, idThere);
        helper.assertTrue(here.actions == 1 && there.actions == 1, "the action did not reach the nether machine only");
        player.setServerLevel(overworld);

        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        WebSessionManager.removeStandaloneSession(idHere);
        WebSessionManager.removeStandaloneSession(idThere);
        stateHere.close();
        stateThere.close();
        overworld.removeBlock(pos, false);
        nether.removeBlock(pos, false);
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }

    private static Machine place(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        Machine machine = new Machine(pos, level.getBlockState(pos));
        level.setBlockEntity(machine);
        return machine;
    }

    private static WebSession session(String id) {
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(id, 100, 100);
        session.loadHtml("<button id='go' onclick='server:go'>go</button>");
        return session;
    }

    private static void click(ServerPlayer player, String sessionId) {
        WebSessionManager.handleClientEvent(player, sessionId, "go", "click", "server:go", "");
    }
}
