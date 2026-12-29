package com.nishiyu.enderframelib.client.jei;

import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * コンテナ画面で、ポインターの下の頁の品物と液体（{@code data-item}・{@code data-fluid}・{@code item:} の画像）を JEI に答える（R・U でレシピ）。
 *
 * <p>どの画面にも効く口で答えるのは、JEI がこの口を、画面ごとの登録（MOD の作者のもの）の後に聞くから。JEI 19.24 より前の版には
 * この口が無く、コンテナ画面の頁の品物からは引けない（ほかの連携は効く）。</p>
 */
final class PageIngredients implements IGlobalGuiHandler {
    /** ポインターの下の品物を JEI が強調する四角の一辺（GUI の座標）。 */
    static final int AREA = 16;

    @Override
    public @NotNull Optional<IClickableIngredient<?>> getClickableIngredientUnderMouse(@NotNull IClickableIngredientFactory factory, double mouseX, double mouseY) {
        return under(Minecraft.getInstance().screen, factory, mouseX, mouseY);
    }

    static Optional<IClickableIngredient<?>> under(@Nullable Screen screen, IClickableIngredientFactory factory, double mouseX, double mouseY) {
        if (!(screen instanceof AbstractEnderContainerScreen<?> container)) return Optional.empty();
        int x = (int) Math.round(mouseX) - AREA / 2, y = (int) Math.round(mouseY) - AREA / 2;
        Object found = container.getHoveredWebIngredient(mouseX, mouseY);
        if (found instanceof ItemStack stack && !stack.isEmpty()) return factory.createBuilder(stack).buildWithArea(x, y, AREA, AREA).map(c -> c);
        if (found instanceof FluidStack fluid && !fluid.isEmpty()) {
            return factory.createBuilder(NeoForgeTypes.FLUID_STACK, fluid).buildWithArea(x, y, AREA, AREA).map(c -> c);
        }
        return Optional.empty();
    }
}
