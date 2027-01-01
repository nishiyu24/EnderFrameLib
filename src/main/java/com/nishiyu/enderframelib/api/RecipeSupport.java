package com.nishiyu.enderframelib.api;

import java.util.Collection;
import java.util.ServiceLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** How this package reads recipes, which differ between versions of Minecraft, without naming the implementation. Found on first use. */
@ApiStatus.Internal
public interface RecipeSupport {

    static RecipeSupport get() { return Holder.INSTANCE; }

    /** See {@link RecipeText#of(Level, ResourceLocation)}. */
    @Nullable RecipeText read(Level level, ResourceLocation id);

    /** See {@link RecipeText#of(Level, RecipeHolder)}. */
    @Nullable RecipeText read(Level level, RecipeHolder<?> recipe);

    /** The texts of what {@code ingredient} accepts. A tag stays {@code #name}: the one who reads the text knows its items too. */
    Collection<String> choices(Ingredient ingredient, HolderLookup.Provider registries);

    final class Holder {
        private static final RecipeSupport INSTANCE = ServiceLoader.load(RecipeSupport.class, RecipeSupport.class.getClassLoader())
                .findFirst().orElseThrow(() -> new IllegalStateException("EnderFrameLib has no recipe reader on its class path"));

        private Holder() {}
    }
}
