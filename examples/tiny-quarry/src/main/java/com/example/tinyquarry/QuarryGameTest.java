package com.example.tinyquarry;

import com.example.tinyquarry.Quarry.Upgrade;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Tests that run in a Minecraft server: {@code ./gradlew runGameTestServer}. */
@GameTestHolder(TinyQuarry.ID)
@PrefixGameTestTemplate(false)
public final class QuarryGameTest {
    private static final BlockPos POS = new BlockPos(1, 2, 1);

    private QuarryGameTest() {}

    @GameTest(template = "empty_floor")
    public static void theServerDecidesWhatIsBought(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        QuarryBlockEntity block = place(helper);
        Quarry quarry = block.quarry();
        UIState page = block.page();

        useOre(helper, player);
        helper.assertValueEqual(quarry.ore(), 1L, "ore after a hit in the world");
        for (int i = 0; i < 10; i++) click(page, player, "dig", "");
        helper.assertValueEqual(quarry.ore(), 11L, "ore after ten clicks on the page");
        helper.assertValueEqual(page.get("ore"), "11", "ore on the page");

        for (String wrong : new String[] {"miner", "PICKAXE", "", "x".repeat(5000)}) click(page, player, "buy", wrong); // too expensive, or not for sale
        helper.assertValueEqual(quarry.ore(), 11L, "ore after wrong values");
        click(page, player, "buy", "pickaxe");
        helper.assertValueEqual(quarry.ore(), 1L, "ore after buying");
        helper.assertValueEqual(quarry.perHit(), 2L, "ore per hit with a better pickaxe");
        helper.succeed();
    }

    @GameTest(template = "empty_floor", timeoutTicks = 60)
    public static void minersWorkAndTheVeinShowsInTheWorld(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        QuarryBlockEntity block = place(helper);
        for (int i = 0; i < 430; i++) block.dig();
        click(block.page(), player, "buy", "miner");
        click(block.page(), player, "buy", "vein");
        helper.assertValueEqual(helper.getBlockState(POS).getValue(QuarryBlock.VEIN), 1, "level of the vein in the block state");
        helper.assertValueEqual(block.quarry().ore(), 0L, "ore after buying");
        helper.succeedWhen(() -> helper.assertTrue(block.quarry().ore() == 3, "a miner has not worked for a second"));
    }

    @GameTest(template = "empty_floor")
    public static void theItemKeepsTheGame(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        QuarryBlockEntity block = place(helper);
        for (int i = 0; i < 25; i++) block.dig();
        click(block.page(), player, "buy", "pickaxe");

        List<ItemStack> drops = Block.getDrops(helper.getBlockState(POS), helper.getLevel(), helper.absolutePos(POS), block);
        helper.assertValueEqual(drops.size(), 1, "items dropped");
        ItemStack stack = drops.getFirst();
        helper.setBlock(POS, Blocks.AIR);

        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos floor = helper.absolutePos(POS.below());
        TinyQuarry.QUARRY_ITEM.get().place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
        Quarry restored = ((QuarryBlockEntity) helper.getBlockEntity(POS)).quarry();
        helper.assertValueEqual(restored.ore() + " " + restored.level(Upgrade.PICKAXE), "15 1", "ore and pickaxe after placing the item again");
        helper.succeed();
    }

    @GameTest(template = "empty_floor", timeoutTicks = 200)
    public static void theCommandIsBelowEf(GameTestHelper helper) {
        QuarryBlockEntity block = place(helper);
        for (int i = 0; i < 25; i++) block.dig();
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos pos = helper.absolutePos(POS);
        String at = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        run(server, "ef tinyquarry reset " + at);
        helper.assertValueEqual(block.quarry().ore(), 0L, "ore after /ef tinyquarry reset");

        // A reload builds all commands again
        server.reloadResources(server.getPackRepository().getSelectedIds()).thenRun(() -> {
            for (int i = 0; i < 7; i++) block.dig();
            run(server, "enderframe tinyquarry reset " + at);
            helper.assertValueEqual(block.quarry().ore(), 0L, "ore after a reload and /enderframe tinyquarry reset");
            var commands = server.getCommands().getDispatcher();
            var typed = commands.getCompletionSuggestions(commands.parse("ef tiny", server.createCommandSourceStack())).join();
            helper.assertValueEqual(typed.getList().toString().contains("tinyquarry"), true, "the command among the suggestions");
            var player = server.createCommandSourceStack().withPermission(0);
            helper.assertFalse(commands.parse("ef tinyquarry reset " + at, player).getExceptions().isEmpty() && !commands.parse("ef tinyquarry reset " + at, player).getReader().canRead(), "a player who is no operator can use it");
            helper.succeed();
        });
    }

    private static void run(MinecraftServer server, String command) { server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command); }

    @SuppressWarnings("removal") // Minecraft has no other way yet
    private static ServerPlayer player(GameTestHelper helper) { return helper.makeMockServerPlayerInLevel(); }

    private static QuarryBlockEntity place(GameTestHelper helper) {
        helper.setBlock(POS, TinyQuarry.QUARRY.get());
        return helper.getBlockEntity(POS);
    }

    private static void useOre(GameTestHelper helper, ServerPlayer player) {
        BlockPos pos = helper.absolutePos(POS);
        BlockState state = helper.getBlockState(POS);
        state.useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atLowerCornerWithOffset(pos, 0.5, 0.75, 0.25), Direction.NORTH, pos, false));
    }

    /** What the server does when a client sends {@code onclick="server:<action>:<value>"}. */
    private static void click(UIState page, ServerPlayer player, String action, String value) {
        CompoundTag data = new CompoundTag();
        data.putString("Value", value);
        page.dispatchAction(action, player, data);
    }
}
