package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.RecipeSupport;
import com.nishiyu.enderframelib.api.RecipeText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Minecraft のレシピと材料を、ページへ渡す文字にする（EF14-1）。26.x ではレシピの型が違うので、{@code src/mc/26} に別の物がある。 */
public final class RecipeReader implements RecipeSupport {

    @Override
    public @Nullable RecipeText read(Level level, ResourceLocation id) {
        return level.getRecipeManager().byKey(id).map(recipe -> read(level, recipe)).orElse(null);
    }

    @Override
    public @Nullable RecipeText read(Level level, RecipeHolder<?> holder) {
        Recipe<?> recipe = holder.value();
        HolderLookup.Provider registries = level.registryAccess();
        ItemStack result = recipe.getResultItem(registries);
        if (result.isEmpty()) return null;
        boolean crafting = recipe.getType() == RecipeType.CRAFTING;
        List<String> inputs = recipe instanceof SmithingRecipe smithing ? smithing(smithing, registries)
                : recipe.getIngredients().stream().map(ingredient -> ItemText.of(ingredient, registries)).toList();
        if (inputs.stream().allMatch(String::isEmpty)) return null; // 花火のように、入れる物で結果が変わり、材料を教えないレシピ
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 0;
        RecipeGrid grid = crafting ? RecipeGrid.crafting(inputs, width) : RecipeGrid.row(inputs);
        AbstractCookingRecipe cooking = recipe instanceof AbstractCookingRecipe known ? known : null;
        return new RecipeText(holder.id(), String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType())), grid.width(), grid.height(), grid.places(),
                crafting && width == 0, ItemText.of(result, registries), ItemText.of(recipe.getToastSymbol(), registries),
                cooking != null ? cooking.getCookingTime() : 0, cooking != null ? cooking.getExperience() : 0);
    }

    /** 鍛冶台のレシピは材料を教えないので、全てのアイテムに、置けるかを聞く。 */
    private static List<String> smithing(SmithingRecipe recipe, HolderLookup.Provider registries) {
        List<Predicate<ItemStack>> places = List.of(recipe::isTemplateIngredient, recipe::isBaseIngredient, recipe::isAdditionIngredient);
        return places.stream().map(fits -> ItemText.anyOf(BuiltInRegistries.ITEM.stream().map(ItemStack::new).filter(fits).toList(), registries)).toList();
    }

    /** 材料 {@code ingredient} に使えるものの文字。タグは {@code #名前} のまま渡す（中身は、受け取る側も知っている）。 */
    @Override
    public Collection<String> choices(Ingredient ingredient, HolderLookup.Provider registries) {
        List<String> out = new ArrayList<>();
        if (ingredient.isCustom()) {
            for (ItemStack stack : ingredient.getItems()) out.add(ItemText.of(stack, registries));
        } else {
            for (Ingredient.Value value : ingredient.getValues()) {
                if (value instanceof Ingredient.TagValue tag) out.add("#" + tag.tag().location());
                else for (ItemStack stack : value.getItems()) out.add(ItemText.of(stack, registries));
            }
        }
        return out;
    }
}
