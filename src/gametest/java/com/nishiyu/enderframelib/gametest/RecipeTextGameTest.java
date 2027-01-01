package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.RecipeText;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.resource.ItemChoices;
import com.nishiyu.enderframelib.resource.ItemReader;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** レシピと、候補が 2 つ以上ある材料の文字（EF14-1）。本物のレシピとタグは、サーバーの中にしか無い。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class RecipeTextGameTest {

    private static RecipeText recipe(GameTestHelper helper, String name) {
        RecipeText recipe = RecipeText.of(helper.getLevel(), ResourceLocation.withDefaultNamespace(name));
        helper.assertTrue(recipe != null, "no recipe " + name);
        return recipe;
    }

    /** 材料 {@code text} に使えるアイテム（版によって、タグか、並べた文字か違う）。 */
    private static Set<String> opened(String text) { return new HashSet<>(ItemChoices.of(text)); }

    /** 作業台: 形のあるレシピは升目の場所、形の無いレシピは左上から。 */
    @GameTest(template = "empty_floor", batch = "recipe_text", timeoutTicks = 100)
    public static void craftingTable(GameTestHelper helper) {
        RecipeText table = recipe(helper, "crafting_table");
        String planks = "#minecraft:planks";
        same(helper, List.of(planks, planks, "", planks, planks, "", "", "", ""), table.inputs());
        same(helper, List.of("minecraft:crafting_table", "minecraft:crafting", 3, 3, false, "minecraft:crafting_table", "minecraft:crafting_table", 0),
                List.of(table.id().toString(), table.type(), table.width(), table.height(), table.shapeless(), table.result(), table.station(), table.time()));
        same(helper, Map.of("item", planks), table.grid().getFirst());
        helper.assertTrue(opened(planks).containsAll(Set.of("minecraft:oak_planks", "minecraft:crimson_planks")), "planks: " + opened(planks));
        RecipeText torch = recipe(helper, "torch");
        same(helper, Set.of("minecraft:coal", "minecraft:charcoal"), opened(torch.inputs().getFirst()));
        same(helper, List.of(Set.of("minecraft:stick"), "minecraft:torch*4"), List.of(opened(torch.inputs().get(3)), torch.result())); // NeoForge は棒をタグに替えている
        RecipeText book = recipe(helper, "book");
        same(helper, List.of(true, Set.of("minecraft:paper"), Set.of("minecraft:leather"), ""), List.of(book.shapeless(), opened(book.inputs().get(0)), opened(book.inputs().get(3)), book.inputs().get(4)));
        helper.succeed();
    }

    /** かまど・石切台・鍛冶台は、材料を 1 列に並べる。 */
    @GameTest(template = "empty_floor", batch = "recipe_text", timeoutTicks = 100)
    public static void otherStations(GameTestHelper helper) {
        RecipeText charcoal = recipe(helper, "charcoal");
        same(helper, List.of("minecraft:smelting", 1, 1, "minecraft:charcoal", "minecraft:furnace", 200, 0.15f, false),
                List.of(charcoal.type(), charcoal.width(), charcoal.height(), charcoal.result(), charcoal.station(), charcoal.time(), charcoal.experience(), charcoal.shapeless()));
        helper.assertTrue(opened(charcoal.inputs().getFirst()).contains("minecraft:oak_log"), "charcoal from " + charcoal.inputs());
        RecipeText slab = recipe(helper, "stone_slab_from_stone_stonecutting");
        same(helper, List.of("minecraft:stonecutting", List.of("minecraft:stone"), "minecraft:stone_slab*2", "minecraft:stonecutter", 0),
                List.of(slab.type(), slab.inputs(), slab.result(), slab.station(), slab.time()));
        RecipeText sword = recipe(helper, "netherite_sword_smithing");
        same(helper, List.of("minecraft:smithing", 3, 1, "minecraft:netherite_sword", "minecraft:smithing_table"),
                List.of(sword.type(), sword.width(), sword.height(), sword.result(), sword.station()));
        same(helper, List.of(Set.of("minecraft:netherite_upgrade_smithing_template"), Set.of("minecraft:diamond_sword"), Set.of("minecraft:netherite_ingot")),
                sword.inputs().stream().map(RecipeTextGameTest::opened).toList());
        helper.succeed();
    }

    /** 全てのレシピが読めて、どの材料と結果も、本物のアイテムになる。決まった結果の無いレシピと、無いレシピは null。 */
    @GameTest(template = "empty_floor", batch = "recipe_text", timeoutTicks = 200)
    public static void everyRecipeCanBeShown(GameTestHelper helper) {
        HolderLookup.Provider world = helper.getLevel().registryAccess();
        List<String> wrong = new ArrayList<>();
        int shown = 0;
        for (RecipeHolder<?> holder : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
            RecipeText recipe = RecipeText.of(helper.getLevel(), holder);
            if (recipe == null) continue;
            shown++;
            List<String> texts = new ArrayList<>(recipe.inputs().stream().filter(text -> !text.isEmpty()).toList());
            if (texts.isEmpty() || recipe.inputs().size() != recipe.width() * recipe.height()) wrong.add(recipe.toString());
            texts.add(recipe.result());
            texts.add(recipe.station());
            for (String text : texts) {
                List<String> items = ItemChoices.of(text);
                if (items.isEmpty() || items.stream().anyMatch(item -> ItemReader.read(item, world).isEmpty())) wrong.add(recipe.id() + ": " + text);
            }
        }
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " recipes cannot be shown: " + wrong.subList(0, Math.min(5, wrong.size())));
        helper.assertTrue(shown > 1000, "only " + shown + " recipes");
        helper.assertTrue(RecipeText.of(helper.getLevel(), ResourceLocation.withDefaultNamespace("firework_rocket")) == null, "a recipe without a fixed result");
        helper.assertTrue(RecipeText.of(helper.getLevel(), ResourceLocation.withDefaultNamespace("no_such_recipe")) == null, "a recipe that does not exist");
        helper.succeed();
    }

    /** 材料は、値に入れても文字になる。アイテムの並びは、名前の中の | で分かれない。 */
    @GameTest(template = "empty_floor", batch = "recipe_text", timeoutTicks = 100)
    public static void ingredientsAreValues(GameTestHelper helper) {
        HolderLookup.Provider world = helper.getLevel().registryAccess();
        Ingredient fuel = Ingredient.of(Items.COAL, Items.CHARCOAL);
        UIState page = UIStateManager.getOrCreatePage("enderframelib:recipe_text");
        page.set("fuel", fuel).set("rows", List.of(Map.of("item", Ingredient.of(ItemTags.PLANKS))));
        same(helper, "minecraft:coal|minecraft:charcoal", page.get("fuel"));
        same(helper, List.of(Map.of("item", "#minecraft:planks")), page.get("rows"));
        page.flush();
        page.set("fuel", fuel);
        helper.assertTrue(!page.hasChanges(), "the same ingredient was a change");
        page.close();
        ItemStack sign = new ItemStack(Items.OAK_SIGN), stone = new ItemStack(Items.STONE, 3);
        sign.set(DataComponents.CUSTOM_NAME, Component.literal("a|b ]\" ' \\ | {"));
        same(helper, List.of(ItemText.of(sign, world), "minecraft:stone*3"), ItemChoices.of(ItemText.anyOf(List.of(sign, stone, sign), world)));
        helper.assertTrue(ItemStack.matches(sign, ItemReader.read(ItemChoices.at(ItemText.anyOf(List.of(sign, stone), world), 0), world)), "the named sign");
        helper.succeed();
    }

    private static void same(GameTestHelper helper, Object wanted, Object got) { helper.assertTrue(wanted.equals(got), "wanted " + wanted + " but got " + got); }
}
