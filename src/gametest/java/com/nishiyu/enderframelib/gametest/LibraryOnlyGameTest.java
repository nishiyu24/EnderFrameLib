package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.TreeSet;

/** 本体は純粋なライブラリ（EF13-11）: 入れただけでは、ゲームに何も増えない。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class LibraryOnlyGameTest {

    @GameTest(template = "empty_floor", batch = "library_only")
    public static void theModAddsNoBlocksOrItems(GameTestHelper helper) {
        Set<String> added = new TreeSet<>();
        BuiltInRegistries.REGISTRY.stream().filter(registry -> !registry.key().location().getPath().startsWith("test_")) // 26 は、この試験自身も登録簿に載る
                .forEach(registry -> registry.keySet().stream()
                .filter(id -> id.getNamespace().equals(EnderFrameLib.MODID) && !id.getPath().startsWith("devtest_")) // devtest_: 開発の起動だけの、実機のスクリプトの物
                .forEach(id -> added.add(registry.key().location() + " " + id)));
        helper.assertTrue(added.equals(Set.of("minecraft:menu enderframelib:page", "minecraft:command_argument_type enderframelib:id")), "the library registers " + added);
        helper.succeed();
    }

    /** アイテムを替えると、持っていた物が消える。どのアイテムに面があるかは、クライアントの MOD だけが知っている。 */
    @GameTest(template = "empty_floor", batch = "item_bind")
    public static void bindingAPageKeepsTheHeldItem(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 3));
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "ef item session bound_page " + player.getGameProfile().getName());
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        helper.assertTrue(held.is(Items.DIAMOND) && held.getCount() == 3, "the held diamonds became " + held);
        CompoundTag tag = held.get(DataComponents.CUSTOM_DATA).copyTag();
        helper.assertTrue("bound_page".equals(tag.getString("SessionId")), "the page of the held item: " + tag);
        player.connection.disconnect(Component.literal("gametest done"));
        helper.succeed();
    }
}
