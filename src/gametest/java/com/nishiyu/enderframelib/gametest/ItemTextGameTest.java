package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.resource.ItemReader;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** ページへ渡すアイテムの文字（EF11-2）: 部品ごと渡り、同じアイテムは同じ文字になり、大きさに上限がある。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ItemTextGameTest {

    private static ItemStack sword(HolderLookup.Provider world) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        var enchantments = world.lookupOrThrow(Registries.ENCHANTMENT);
        sword.enchant(enchantments.getOrThrow(Enchantments.SHARPNESS), 5);
        sword.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING), 3);
        sword.setDamageValue(12);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("\"Tom's\" [blade] {{gold}} *3 \\ 剣"));
        return sword;
    }

    /** 文字にして読み戻しても、同じアイテムになる。 */
    @GameTest(template = "empty_floor", batch = "item_text", timeoutTicks = 100)
    public static void everyComponentSurvives(GameTestHelper helper) {
        HolderLookup.Provider world = helper.getLevel().registryAccess();
        ItemStack bread = new ItemStack(Items.BREAD, 3), box = new ItemStack(Items.SHULKER_BOX);
        bread.remove(DataComponents.FOOD);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(sword(world), new ItemStack(Items.BREAD, 5))));
        helper.assertTrue(ItemText.of(bread, world).contains("!minecraft:food"), "removed component: " + ItemText.of(bread, world));
        for (ItemStack stack : List.of(sword(world), bread, box, new ItemStack(Items.BREAD, 42))) {
            reads(helper, ItemText.of(stack, world), stack);
        }
        same(helper, "minecraft:bread*42", ItemText.of(new ItemStack(Items.BREAD, 42), world));
        same(helper, "minecraft:bread", ItemText.of(new ItemStack(Items.BREAD), world));
        same(helper, "", ItemText.of(ItemStack.EMPTY, world));
        helper.succeed();
    }

    /** 部品を付けた順が違っても、同じアイテムは同じ文字（絵を 1 度しか描かないための鍵）。 */
    @GameTest(template = "empty_floor", batch = "item_text", timeoutTicks = 100)
    public static void theSameItemHasTheSameText(GameTestHelper helper) {
        HolderLookup.Provider world = helper.getLevel().registryAccess();
        ItemStack a = new ItemStack(Items.DIAMOND_SWORD), b = new ItemStack(Items.DIAMOND_SWORD);
        CompoundTag one = new CompoundTag(), two = new CompoundTag();
        for (String key : List.of("a", "bb", "ccc")) one.putInt(key, 1);
        for (String key : List.of("ccc", "bb", "a")) two.putInt(key, 1);
        a.set(DataComponents.DAMAGE, 3);
        a.set(DataComponents.CUSTOM_DATA, CustomData.of(one));
        b.set(DataComponents.CUSTOM_DATA, CustomData.of(two));
        b.set(DataComponents.DAMAGE, 3);
        same(helper, ItemText.of(a, world), ItemText.of(b, world));
        helper.succeed();
    }

    /** 大きすぎるアイテムは、長い部品から落として上限に収める。上限を超える文字は読まない。 */
    @GameTest(template = "empty_floor", batch = "item_text", timeoutTicks = 100)
    public static void theSizeHasALimit(GameTestHelper helper) {
        HolderLookup.Provider world = helper.getLevel().registryAccess();
        ItemStack stack = sword(world);
        CompoundTag big = new CompoundTag();
        big.putString("text", "x".repeat(ItemText.MAX_LENGTH));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(big));
        String text = ItemText.of(stack, world);
        helper.assertTrue(text.length() <= ItemText.MAX_LENGTH && !text.contains("custom_data"), "length " + text.length());
        reads(helper, text, sword(world));
        reads(helper, "minecraft:stone[" + " ".repeat(ItemText.MAX_LENGTH) + "]", ItemStack.EMPTY);
        helper.succeed();
    }

    /** 手で書いた名前は今までどおり読める。この側に無い部品・壊れた文字・深い入れ子は、部品の無いアイテムになる。 */
    @GameTest(template = "empty_floor", batch = "item_text", timeoutTicks = 100)
    public static void brokenTextIsThePlainItem(GameTestHelper helper) {
        ItemStack stone = new ItemStack(Items.STONE);
        for (String text : List.of("minecraft:stone", "stone", " minecraft:stone*x ", "minecraft:stone*-2", "minecraft:stone[]", "minecraft:stone[othermod:part=1]",
                "minecraft:stone[damage=", "minecraft:stone[]]", "minecraft:stone[minecraft:custom_data={a:" + "[".repeat(3000) + "}]",
                "minecraft:stone[minecraft:custom_name='" + "{\"extra\":[".repeat(700) + "']")) {
            reads(helper, text, stone);
        }
        reads(helper, "minecraft:stone[othermod:part=1]*4", new ItemStack(Items.STONE, 4));
        reads(helper, "stone * 3", new ItemStack(Items.STONE, 3));
        for (String text : List.of("unknown:thing", "Not A Name", "", "[]", "*3")) reads(helper, text, ItemStack.EMPTY);
        helper.succeed();
    }

    /** 値に入れたアイテムは、その時の文字になる（一覧と表の中も）。 */
    @GameTest(template = "empty_floor", batch = "item_text", timeoutTicks = 100)
    public static void valuesHoldTheText(GameTestHelper helper) {
        UIState page = UIStateManager.getOrCreatePage("enderframelib:item_text");
        ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.setDamageValue(4);
        page.set("tool", stack).set("rows", List.of(Map.of("icon", stack)));
        String text = "minecraft:diamond_sword[minecraft:damage=4]";
        same(helper, text, page.get("tool"));
        same(helper, List.of(Map.of("icon", text)), page.get("rows"));
        page.flush();
        page.set("tool", stack);
        helper.assertTrue(!page.hasChanges(), "the same item was a change");
        stack.setDamageValue(5);
        helper.assertTrue(!page.hasChanges() && text.equals(page.get("tool")), "the value followed the item");
        page.set("tool", stack);
        helper.assertTrue(page.hasChanges(), "a damaged item was not a change");
        page.close();
        helper.succeed();
    }

    private static void reads(GameTestHelper helper, String text, ItemStack wanted) {
        ItemStack read = ItemReader.read(text, helper.getLevel().registryAccess());
        helper.assertTrue(ItemStack.matches(wanted, read), text.substring(0, Math.min(200, text.length())) + " -> " + read + " " + read.getComponentsPatch());
    }

    private static void same(GameTestHelper helper, Object wanted, Object got) { helper.assertTrue(wanted.equals(got), "wanted " + wanted + " but got " + got); }
}
