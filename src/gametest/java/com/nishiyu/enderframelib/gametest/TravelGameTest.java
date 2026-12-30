package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.content.EnderFrameContent;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** ディメンションの移動・復活・エンドからの帰還の後も、HUD は続き、画面とホログラムは今いる所のものになること（EF2-5）。どれも本物の移動と復活を通す。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class TravelGameTest {

    private static final String PAGE = "<p>{{n}}</p>";

    @GameTest(template = "empty_floor", batch = "travel_portal", timeoutTicks = 100)
    public static void aHudGoesAlongAndTheScreensStay(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        ServerPlayer player = playerAt(helper, pos);
        // HUD と同じ頁を、世界の画面にも映している（点数の板など）
        screen(overworld, pos, "travel_board");
        screen(overworld, pos.above(2), "travel_wall");
        EnderFrameAPI api = EnderFrameAPI.get();
        UIStateImpl own = (UIStateImpl) api.hud(player, Ui.html(PAGE));
        UIStateImpl board = (UIStateImpl) api.hud(player, Ui.html(PAGE).session("travel_board"));
        UIState wall = api.stateOf(Ui.html(PAGE).session("travel_wall"));
        UiRequests.request(player, "travel_wall");
        helper.assertTrue(PlacedScreens.isPlaced("travel_board") && isViewer(wall, player), "the screens were not placed");

        travel(player, Level.NETHER);
        for (UIStateImpl hud : List.of(own, board)) {
            List<ServerPlayer> told = new ArrayList<>();
            hud.setPacketSender((to, packet) -> {
                if (packet instanceof StateDeltaS2CPacket) told.add(to);
            });
            hud.set("n", 1);
            hud.flush();
            helper.assertTrue(told.equals(List.of(player)), "the HUD " + hud.instanceId() + " stopped in the other dimension");
        }
        helper.assertTrue(!isViewer(wall, player), "a screen of the dimension the player left is still sent");
        finish(helper, player, pos, pos.above(2));
    }

    @GameTest(template = "empty_floor", batch = "travel_death", timeoutTicks = 100)
    public static void dyingInAnotherDimensionComesBackToTheOwnOne(GameTestHelper helper) {
        comesBack(helper, Level.NETHER, player -> player.setHealth(0));
    }

    @GameTest(template = "empty_floor", batch = "travel_end", timeoutTicks = 100)
    public static void theWayBackFromTheEndComesBackToTheOwnOne(GameTestHelper helper) {
        comesBack(helper, Level.END, ServerPlayer::showEndCredits);
    }

    private static void comesBack(GameTestHelper helper, ResourceKey<Level> away, Consumer<ServerPlayer> leave) {
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos home = helper.absolutePos(new BlockPos(1, 2, 1));
        ServerPlayer player = playerAt(helper, home);
        UIState hud = EnderFrameAPI.get().hud(player, Ui.html(PAGE));
        travel(player, away);
        BlockPos there = player.blockPosition();
        screen(player.serverLevel(), there, "travel_there");
        UIState wall = EnderFrameAPI.get().stateOf(Ui.html(PAGE).session("travel_there"));
        UiRequests.request(player, "travel_there");
        UIState hologram = EnderFrameAPI.get().stateOf(Ui.html(PAGE).session("travel_home"));
        ServerPlayer back;
        try {
            run(server, "ef hologram bind travel_home " + home.getX() + " " + home.getY() + " " + home.getZ() + " travel_home");
            helper.assertTrue(isViewer(wall, player) && !isViewer(hologram, player), "the player is not away");
            back = respawn(player, leave);
        } finally { // ワールドに保存されるので、落ちても次の回に残さない
            run(server, "ef hologram remove travel_home");
        }
        helper.assertTrue(back != player && back.level() == server.overworld(), "the player did not come back");
        helper.assertTrue(isViewer(hologram, back), "the holograms of the dimension the player came back to were not sent");
        helper.assertTrue(!isViewer(wall, back), "a screen of the dimension the player left is still sent");
        helper.assertTrue(isViewer(hud, back), "the HUD is gone, or its viewer is the player who is no longer in the world");

        server.getLevel(away).removeBlock(there, false);
        finish(helper, back);
    }

    /** 同じディメンションで復活したら、置いた画面の頁は閉じない（書きかけの文字とスクロールが残る）。 */
    @GameTest(template = "empty_floor", batch = "travel_same", timeoutTicks = 100)
    public static void dyingInTheSameDimensionKeepsTheScreens(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        ServerPlayer player = playerAt(helper, pos);
        screen(helper.getLevel(), pos, "travel_wall");
        UIStateImpl wall = (UIStateImpl) EnderFrameAPI.get().stateOf(Ui.html(PAGE).session("travel_wall"));
        UiRequests.request(player, "travel_wall");
        List<Object> sent = new ArrayList<>();
        wall.setPacketSender((to, packet) -> sent.add(packet));
        ServerPlayer back = respawn(player, p -> p.setHealth(0));
        helper.assertTrue(isViewer(wall, back) && sent.isEmpty(), "the page was closed or sent again: " + sent);
        finish(helper, back, pos);
    }

    // ------------------------------------------------------------------ 道具

    /** {@code player} 自身（同じ人の、前の {@link ServerPlayer} ではなく）が見ているか。 */
    private static boolean isViewer(UIState state, ServerPlayer player) {
        return state.viewers().stream().anyMatch(viewer -> viewer == player);
    }

    private static void travel(ServerPlayer player, ResourceKey<Level> to) {
        ServerLevel level = player.server.getLevel(to);
        player.changeDimension(new DimensionTransition(level, new Vec3(0.5, 100, 0.5), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
    }

    /** {@code leave} の後、クライアントが「復活」を押したのと同じにする。新しいプレイヤーを返す。 */
    private static ServerPlayer respawn(ServerPlayer player, Consumer<ServerPlayer> leave) {
        leave.accept(player);
        player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        return player.connection.player;
    }

    private static void screen(ServerLevel level, BlockPos pos, String sessionId) {
        level.setBlockAndUpdate(pos, EnderFrameContent.DISPLAY_BLOCK.defaultBlockState());
        EnderScreenBlockEntity screen = (EnderScreenBlockEntity) level.getBlockEntity(pos);
        screen.setFacing(Direction.SOUTH);
        EnderScreenBlockEntity.draw(level, pos);
        screen.setCustomSessionId(sessionId);
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer playerAt(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(Vec3.atCenterOf(at));
        return player;
    }

    private static void finish(GameTestHelper helper, ServerPlayer player, BlockPos... screens) {
        for (BlockPos pos : screens) helper.getLevel().removeBlock(pos, false);
        for (String id : List.of("travel_board", "travel_wall", "travel_there", "travel_home")) UIStateManager.close(id);
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }
}
