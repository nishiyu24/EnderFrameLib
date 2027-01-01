package com.nishiyu.enderframelib.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * 画面のブロックは、アイテムに書いてあるデータ（{@code block_entity_data}）を、OP が置いたときだけ受け入れる（EF1-16）。クリエイティブの人は、
 * 好きなデータを書いたアイテムを作れる。
 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ForgedScreenGameTest {
    private static final String TEMPLATE = "enderframelib:state_test", SECRET = "forged_secret";
    private static final BlockPos FROM = new BlockPos(2, 1, 1), TO = new BlockPos(2, 4, 1);

    /** ほかの人のページの ID を書いたブロックを置いても、そのページは見られず、操作もできず、壊しても閉じない。 */
    @GameTest(template = "empty_floor", batch = "forged_page", timeoutTicks = 100)
    public static void anItemDoesNotOpenThePageOfSomeoneElse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(TO);
        ServerPlayer owner = player(helper, at), stranger = player(helper, at);
        int[] taken = {0};
        EnderFrameAPI.get().open(owner, Ui.html("<button id='go' onclick='server:take'>Take</button>").session(SECRET)).onAction("take", (p, payload) -> taken[0]++);
        UIStateImpl page = UIStateManager.find(SECRET);
        String data = "ScreenFormat:3,W:1,H:1,Drawn:1b,CustomSession:\"" + SECRET + "\"";
        helper.startSequence()
                .thenExecute(() -> place(stranger, at, data))
                .thenIdle(2)
                .thenExecute(() -> {
                    UiRequests.request(stranger, SECRET);
                    ScreenReachGameTest.act(stranger, SECRET, "server:take");
                    helper.assertTrue(!page.isViewer(stranger) && taken[0] == 0, "a stranger got the page with an item: viewer " + page.isViewer(stranger) + ", actions " + taken[0]);
                    helper.assertTrue(!PlacedScreens.isPlaced(SECRET) && !at(level, at).isActive(), "the block took the data of the item");
                    level.removeBlock(at, false);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(UIStateManager.find(SECRET) == page && page.isViewer(owner), "breaking the block closed the page of its owner");
                    place(operator(level), at, data);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(SECRET.equals(CopiedScreenGameTest.screen(helper, at, at, 1, 1).getSessionId()), "an operator cannot place a screen with its data");
                    finish(helper, at, owner, stranger);
                });
    }

    /** 大きさと左下の場所を細工したデータは、OP が置いても 1×1 の画面になる。壊しても、ほかの画面と値は変わらない。 */
    @GameTest(template = "empty_floor", batch = "forged_size", timeoutTicks = 100)
    public static void aForgedSizeReachesNoOtherScreen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), at = helper.absolutePos(TO);
        EnderScreenBlockEntity other = TestScreens.place(level, from, Direction.NORTH, 2, 1);
        other.setCustomTemplateId(TEMPLATE);
        other.screenState().set("votes", 3);
        ServerPlayer stranger = player(helper, at);
        String data = "Facing:\"north\",Master:" + from.asLong() + "L,W:2147483647,H:2147483647,Drawn:1b";
        helper.startSequence()
                .thenExecute(() -> place(stranger, at, data))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(!at(level, at).isActive() && at(level, at).getScreenWidth() == 1, "the block took the data of the item");
                    level.removeBlock(at, false);
                    place(operator(level), at, data);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    CopiedScreenGameTest.screen(helper, at, at, 1, 1);
                    level.removeBlock(at, false);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    CopiedScreenGameTest.screen(helper, from, from, 2, 1);
                    CopiedScreenGameTest.screen(helper, from.west(), from, 2, 1);
                    helper.assertTrue(CopiedScreenGameTest.votes(other) == 3, "the other screen lost its values: " + CopiedScreenGameTest.votes(other));
                    for (BlockPos pos : List.of(from, from.west())) level.removeBlock(pos, false);
                    finish(helper, at, stranger);
                });
    }

    private static EnderScreenBlockEntity at(ServerLevel level, BlockPos pos) { return (EnderScreenBlockEntity) level.getBlockEntity(pos); }

    /** {@code data} を書いた画面のブロックのアイテムを手に持って、{@code at} に置く。 */
    private static void place(ServerPlayer player, BlockPos at, String data) {
        String id = "\"enderframelib_gametest:screen\"";
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.CODEC.parse(player.level().registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    TagParser.parseTag("{id:" + id + ",count:1,components:{\"minecraft:block_entity_data\":{id:" + id + "," + data + "}}}")).getOrThrow());
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(data, e);
        }
        player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
        if (!player.level().getBlockState(at).is(TestScreens.SCREEN)) throw new IllegalStateException("the block was not placed");
    }

    /** {@code at} の前に立つ、OP でないクリエイティブの人。 */
    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer player(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        player.setPos(Vec3.atCenterOf(at).add(0, 0, -3));
        if (player.canUseGameMasterBlocks()) throw new IllegalStateException("the player is an operator");
        return player;
    }

    /** OP。1.21.1 の試験のサーバーは、{@code op} した人にも権限を渡さない。 */
    private static ServerPlayer operator(ServerLevel level) {
        return new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "operator"), ClientInformation.createDefault()) {
            @Override public boolean canUseGameMasterBlocks() { return true; }
        };
    }

    private static void finish(GameTestHelper helper, BlockPos at, ServerPlayer... players) {
        helper.getLevel().removeBlock(at, false);
        for (ServerPlayer player : players) {
            EnderFrameServerState.onPlayerLogout(player);
            player.connection.disconnect(Component.literal("gametest done"));
        }
        helper.runAfterDelay(2, () -> {
            UIStateManager.close(SECRET);
            helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
            helper.succeed();
        });
    }
}
