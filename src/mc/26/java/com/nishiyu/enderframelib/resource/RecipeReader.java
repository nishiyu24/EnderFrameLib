package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.RecipeSupport;
import com.nishiyu.enderframelib.api.RecipeText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.item.crafting.display.StonecutterRecipeDisplay;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 26.x の {@code RecipeReader}。レシピは「見せる形」（{@link RecipeDisplay}）を持ち、サーバーだけが知っている。 */
public final class RecipeReader implements RecipeSupport {

    @Override
    public @Nullable RecipeText read(Level level, Identifier id) {
        return level.recipeAccess() instanceof RecipeManager recipes
                ? recipes.byKey(ResourceKey.create(Registries.RECIPE, id)).map(recipe -> read(level, recipe)).orElse(null) : null;
    }

    @Override
    public @Nullable RecipeText read(Level level, RecipeHolder<?> holder) {
        Recipe<?> recipe = holder.value();
        List<? extends RecipeDisplay> shown = recipe.display();
        if (shown.isEmpty()) return null;
        RecipeDisplay display = shown.getFirst();
        ContextMap context = SlotDisplayContext.fromLevel(level);
        HolderLookup.Provider registries = level.registryAccess();
        String result = text(display.result(), context, registries);
        if (result.isEmpty()) return null;
        boolean crafting = recipe.getType() == RecipeType.CRAFTING;
        List<String> inputs = inputs(recipe, display).stream().map(slot -> text(slot, context, registries)).toList();
        if (inputs.stream().allMatch(String::isEmpty)) return null; // 花火のように、入れる物で結果が変わり、材料を教えないレシピ
        int width = display instanceof ShapedCraftingRecipeDisplay shaped ? shaped.width() : 0;
        RecipeGrid grid = crafting ? RecipeGrid.crafting(inputs, width) : RecipeGrid.row(inputs);
        FurnaceRecipeDisplay cooking = display instanceof FurnaceRecipeDisplay known ? known : null;
        return new RecipeText(holder.id().identifier(), String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType())), grid.width(), grid.height(), grid.places(),
                crafting && width == 0, result, text(display.craftingStation(), context, registries),
                cooking != null ? cooking.duration() : 0, cooking != null ? cooking.experience() : 0);
    }

    private static List<SlotDisplay> inputs(Recipe<?> recipe, RecipeDisplay display) {
        return switch (display) {
            case ShapedCraftingRecipeDisplay shaped -> shaped.ingredients();
            case ShapelessCraftingRecipeDisplay shapeless -> shapeless.ingredients();
            case FurnaceRecipeDisplay furnace -> List.of(furnace.ingredient());
            case StonecutterRecipeDisplay cutter -> List.of(cutter.input());
            case SmithingRecipeDisplay smithing -> List.of(smithing.template(), smithing.base(), smithing.addition());
            default -> recipe.placementInfo().ingredients().stream().map(Ingredient::display).toList();
        };
    }

    private static String text(SlotDisplay slot, ContextMap context, HolderLookup.Provider registries) {
        List<String> out = new ArrayList<>();
        add(slot, context, registries, out);
        return ItemText.join(out);
    }

    /** タグは {@code #名前} のまま渡す（中身は、受け取る側も知っている）。 */
    private static void add(SlotDisplay slot, ContextMap context, HolderLookup.Provider registries, List<String> out) {
        switch (slot) {
            case SlotDisplay.TagSlotDisplay tag -> out.add("#" + tag.tag().location());
            case SlotDisplay.Composite any -> any.contents().forEach(each -> add(each, context, registries, out));
            case SlotDisplay.WithRemainder used -> add(used.input(), context, registries, out);
            default -> slot.resolveForStacks(context).forEach(stack -> out.add(ItemText.of(stack, registries)));
        }
    }

    /** 材料 {@code ingredient} に使えるものの文字。 */
    @Override
    public Collection<String> choices(Ingredient ingredient, HolderLookup.Provider registries) {
        List<String> out = new ArrayList<>();
        if (ingredient.isCustom()) {
            add(ingredient.display(), new ContextMap.Builder().withParameter(SlotDisplayContext.REGISTRIES, registries).create(SlotDisplayContext.CONTEXT), registries, out);
            return out;
        }
        addAll(ingredient.getValues(), registries, out);
        return out;
    }

    /** タグ（名前のまま）か、並んだアイテム。 */
    private static void addAll(HolderSet<Item> items, HolderLookup.Provider registries, List<String> out) {
        if (items.unwrapKey().isPresent()) out.add("#" + items.unwrapKey().get().location());
        else for (var item : items) out.add(ItemText.of(new ItemStack(item), registries));
    }
}
