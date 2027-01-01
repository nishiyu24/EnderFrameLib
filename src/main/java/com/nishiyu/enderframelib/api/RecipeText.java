package com.nishiyu.enderframelib.api;

import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * A recipe as text for a page: what goes in, what comes out and how long it takes.
 *
 * <pre>{@code RecipeText recipe = RecipeText.of(player.level(), ResourceLocation.withDefaultNamespace("crafting_table"));
 * page.set("grid", recipe.grid()).set("result", recipe.result());}</pre>
 *
 * <pre>{@code <div data-for="cell in grid"><img src="item:{{cell.item}}" width="32" height="32"></div>
 * <img src="item:{{result}}" width="32" height="32">}</pre>
 *
 * <p>The texts of the items are those of {@link ItemText}. An ingredient that can be several items, such as any planks, is one text
 * too: its picture shows one item after the other. All pictures in the game change at the same moment.</p>
 *
 * @param id         the name of the recipe, such as {@code minecraft:crafting_table}
 * @param type       the kind of recipe, such as {@code minecraft:crafting}, {@code minecraft:smelting} or {@code minecraft:stonecutting}
 * @param width      how many places are next to each other: 3 on a crafting table, as many as there are ingredients elsewhere
 * @param height     how many rows of places there are: 3 on a crafting table, 1 elsewhere
 * @param inputs     the ingredients, place by place and row by row; {@code ""} for a place that stays empty
 * @param shapeless  whether the places do not matter (crafting only)
 * @param result     what it makes, with the count
 * @param station    the block where it is made, such as {@code minecraft:furnace}
 * @param time       how many ticks it takes, {@code 0} when it is done at once. 20 ticks are one second
 * @param experience the experience for one result of a furnace, otherwise {@code 0}
 */
@ApiStatus.AvailableSince("2.0")
public record RecipeText(ResourceLocation id, String type, int width, int height, List<String> inputs, boolean shapeless, String result, String station,
                         int time, float experience) {

    public RecipeText {
        inputs = List.copyOf(inputs);
    }

    /**
     * The recipe with this name, or {@code null} when there is none, or when it makes something else each time (such as dyeing
     * armor). On the client this works in Minecraft 1.21.1 only: in newer versions, servers keep the recipes to themselves.
     */
    public static @Nullable RecipeText of(Level level, ResourceLocation id) { return RecipeSupport.get().read(level, id); }

    /** The same for a recipe that Minecraft's {@code RecipeManager} has found. */
    public static @Nullable RecipeText of(Level level, RecipeHolder<?> recipe) { return RecipeSupport.get().read(level, recipe); }

    /** The {@link #inputs} as rows for {@code data-for}: {@code {{cell.item}}} is the text of the place. */
    public List<Map<String, String>> grid() { return inputs.stream().map(item -> Map.of("item", item)).toList(); }
}
